package compose.conveyance.hotswap

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files

/**
 * Converts a single compiled `.class` file into a DEX container via the Android SDK's `d8` tool.
 * ART's class redefinition takes DEX, not JVM classfile bytes, and it checks the container: the
 * AOSP implementation (`art/openjdkjvmti/ti_redefine.cc`) opens it as a dex file with verification
 * and refuses anything that does not hold exactly one class definition, or that adds or removes
 * methods or fields. [requireRedefinable] enforces the one-class rule up front so a failure is a
 * readable message here rather than an opaque JDWP error code on the device.
 */
object ClassRedefiner {
    /**
     * d8's own default is `--min-api 1`, which rewrites every invoke-dynamic lambda into extra
     * synthetic classes, and those extra classes are exactly what ART refuses. The device's real
     * API level (native lambdas from 26) and the platform's `android.jar` are what d8 needs to make
     * the right desugaring decision, so both are required.
     */
    fun d8Command(d8: File, classFile: File, outDir: File, minApi: Int, androidJar: File): List<String> =
        listOf(
            d8.absolutePath,
            "--release",
            "--min-api", minApi.toString(),
            "--lib", androidJar.absolutePath,
            "--output", outDir.absolutePath,
            classFile.absolutePath,
        )

    fun redex(classFile: File, d8: File, androidJar: File, minApi: Int): ByteArray {
        val tmpDir = Files.createTempDirectory("convey-hotswap").toFile()
        try {
            val process = ProcessBuilder(d8Command(d8, classFile, tmpDir, minApi, androidJar))
                .redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            val exit = process.waitFor()
            check(exit == 0) { "d8 failed (exit $exit):\n$output" }
            val extra = tmpDir.listFiles { f -> f.name.endsWith(".dex") && f.name != "classes.dex" }.orEmpty()
            check(extra.isEmpty()) {
                "d8 split ${classFile.name} across ${extra.size + 1} dex files; ART takes exactly one."
            }
            val dex = File(tmpDir, "classes.dex")
            check(dex.exists()) { "d8 didn't produce classes.dex:\n$output" }
            return dex.readBytes().also { requireRedefinable(it, classFile.name) }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    private const val DEX_CLASS_DEFS_SIZE_OFFSET = 0x60
    private const val DEX_HEADER_SIZE = 0x70

    /** `class_defs_size` from a dex header (a little-endian u4 at offset 0x60). */
    fun classDefCount(dex: ByteArray): Int {
        require(dex.size >= DEX_HEADER_SIZE && String(dex, 0, 4, Charsets.US_ASCII) == "dex\n") {
            "Not a dex container (${dex.size} bytes)"
        }
        return ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN).getInt(DEX_CLASS_DEFS_SIZE_OFFSET)
    }

    /** Refuses a container ART cannot redefine from, naming the usual cause and what to do. */
    fun requireRedefinable(dex: ByteArray, className: String) {
        val classes = classDefCount(dex)
        check(classes == 1) {
            "d8 produced $classes class definitions for $className; ART's redefinition accepts " +
                "exactly one. The extra classes are usually desugaring output (lambdas, " +
                "default-method shims) added because the device API is below 26; the change " +
                "needs a reinstall instead of a hot swap."
        }
    }

    /** Locates `d8` under the highest installed build-tools version that actually has one. */
    fun findD8(sdkRoot: File): File {
        val buildTools = File(sdkRoot, "build-tools").listFiles { f -> f.isDirectory }
            ?: error("No build-tools found under $sdkRoot")
        val candidates = buildTools
            .mapNotNull { dir -> BuildToolsVersion.parse(dir.name)?.let { it to dir } }
            .filter { (_, dir) -> File(dir, "d8").exists() }
        val newest = candidates.maxByOrNull { it.first }
            ?: error("No build-tools version under $sdkRoot contains a d8 binary")
        return File(newest.second, "d8")
    }

    /** The newest installed platform's `android.jar`, by numeric API level (`android-37.0` > `android-9`). */
    fun findAndroidJar(sdkRoot: File): File {
        val platforms = File(sdkRoot, "platforms").listFiles { f -> f.isDirectory }
            ?: error("No platforms found under $sdkRoot")
        val newest = platforms
            .mapNotNull { dir -> PlatformVersion.parse(dir.name)?.let { it to dir } }
            .filter { (_, dir) -> File(dir, "android.jar").exists() }
            .maxByOrNull { it.first }
            ?: error("No platform under $sdkRoot contains an android.jar")
        return File(newest.second, "android.jar")
    }

    /** `Lfoo/bar/Baz;` style JNI signature from a class file's binary name (`foo/bar/Baz` or `foo.bar.Baz`). */
    fun jniSignature(binaryName: String): String = "L${binaryName.replace('.', '/')};"
}

/**
 * A build-tools directory name such as `36.0.0` or `37.0.0-rc1`, ordered by its numeric
 * components (so `9.0.0` < `36.0.0`, which comparing the names as strings gets backwards) with a
 * pre-release ordered below the release it precedes.
 */
data class BuildToolsVersion(val numbers: List<Int>, val preRelease: String?) : Comparable<BuildToolsVersion> {
    override fun compareTo(other: BuildToolsVersion): Int {
        val size = maxOf(numbers.size, other.numbers.size)
        for (i in 0 until size) {
            val c = numbers.getOrElse(i) { 0 }.compareTo(other.numbers.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return when {
            preRelease == other.preRelease -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> preRelease.compareTo(other.preRelease)
        }
    }

    companion object {
        fun parse(name: String): BuildToolsVersion? {
            val match = Regex("""(\d+(?:\.\d+)*)(?:[-_ ](.+))?""").matchEntire(name) ?: return null
            return BuildToolsVersion(match.groupValues[1].split('.').map(String::toInt), match.groups[2]?.value)
        }
    }
}

/** A platform directory name such as `android-37.0` or `android-35-ext14`, ordered by API level. */
data class PlatformVersion(val major: Int, val minor: Int) : Comparable<PlatformVersion> {
    override fun compareTo(other: PlatformVersion): Int =
        compareValuesBy(this, other, PlatformVersion::major, PlatformVersion::minor)

    companion object {
        fun parse(name: String): PlatformVersion? {
            val match = Regex("""android-(\d+)(?:\.(\d+))?(?:-.+)?""").matchEntire(name) ?: return null
            return PlatformVersion(match.groupValues[1].toInt(), match.groups[2]?.value?.toInt() ?: 0)
        }
    }
}
