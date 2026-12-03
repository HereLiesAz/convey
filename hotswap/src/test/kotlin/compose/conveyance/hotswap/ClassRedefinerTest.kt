package compose.conveyance.hotswap

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ClassRedefinerTest {
    private fun sdk(vararg paths: String): File {
        val root = Files.createTempDirectory("convey-sdk").toFile()
        root.deleteOnExit()
        for (path in paths) {
            val file = File(root, path)
            file.parentFile.mkdirs()
            file.writeText("")
        }
        return root
    }

    /** A dex header with the given class_defs_size at its real offset (0x60, little-endian). */
    private fun dexWithClassDefs(count: Int): ByteArray =
        ByteBuffer.allocate(0x70).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("dex\n035\u0000".toByteArray(Charsets.US_ASCII))
            putInt(0x60, count)
        }.array()

    @Test
    fun `build-tools versions order by number, so 36 beats 9 and a release beats its release candidate`() {
        val parsed = listOf("9.0.0", "36.0.0", "35.0.1", "37.0.0-rc1").map { checkNotNull(BuildToolsVersion.parse(it)) }

        // Compared as strings "9.0.0" is the greatest of these.
        assertEquals(BuildToolsVersion.parse("37.0.0-rc1"), parsed.max())
        assertTrue(checkNotNull(BuildToolsVersion.parse("37.0.0")) > checkNotNull(BuildToolsVersion.parse("37.0.0-rc1")))
        assertTrue(checkNotNull(BuildToolsVersion.parse("36.0.0")) > checkNotNull(BuildToolsVersion.parse("35.0.1")))
        assertNull(BuildToolsVersion.parse("latest"))
    }

    @Test
    fun `findD8 picks the numerically newest build-tools that has a d8`() {
        val root = sdk(
            "build-tools/9.0.0/d8",
            "build-tools/36.0.0/d8",
            "build-tools/35.0.1/d8",
            "build-tools/37.0.0-rc1/lib/placeholder", // newest by number, but no d8 inside
        )

        assertEquals(File(root, "build-tools/36.0.0/d8"), ClassRedefiner.findD8(root))
    }

    @Test
    fun `findAndroidJar picks the highest API level, by number not by name`() {
        val root = sdk(
            "platforms/android-9/android.jar",
            "platforms/android-37.0/android.jar",
            "platforms/android-36/android.jar",
            "platforms/android-35-ext14/android.jar",
            "platforms/android-CANARY/android.jar",
            "platforms/android-38.0/readme.txt", // highest, but no jar
        )

        assertEquals(File(root, "platforms/android-37.0/android.jar"), ClassRedefiner.findAndroidJar(root))
    }

    @Test
    fun `d8 is given the device API level and the platform jar, not its default of API 1`() {
        val command = ClassRedefiner.d8Command(
            d8 = File("/sdk/build-tools/36.0.0/d8"),
            classFile = File("/work/MainActivity.class"),
            outDir = File("/tmp/out"),
            minApi = 34,
            androidJar = File("/sdk/platforms/android-37.0/android.jar"),
        )

        assertEquals("34", command[command.indexOf("--min-api") + 1])
        assertEquals("/sdk/platforms/android-37.0/android.jar", command[command.indexOf("--lib") + 1])
        assertEquals("/work/MainActivity.class", command.last())
    }

    @Test
    fun `class_defs_size is read little-endian from offset 0x60`() {
        assertEquals(3, ClassRedefiner.classDefCount(dexWithClassDefs(3)))
        assertEquals(1, ClassRedefiner.classDefCount(dexWithClassDefs(1)))
    }

    @Test
    fun `a dex with extra classes is refused with the reason and the way out`() {
        val error = assertFailsWith<IllegalStateException> {
            ClassRedefiner.requireRedefinable(dexWithClassDefs(3), "MainActivity.class")
        }

        val message = error.message.orEmpty()
        assertTrue("3 class definitions" in message, message)
        assertTrue("reinstall" in message, message)
    }

    @Test
    fun `a single-class dex is accepted and a non-dex is rejected`() {
        ClassRedefiner.requireRedefinable(dexWithClassDefs(1), "MainActivity.class")

        assertFailsWith<IllegalArgumentException> { ClassRedefiner.classDefCount(ByteArray(0x70)) }
    }

    @Test
    fun `jni signatures accept dotted and slashed names`() {
        assertEquals("Lfoo/bar/Baz;", ClassRedefiner.jniSignature("foo.bar.Baz"))
        assertEquals("Lfoo/bar/Baz;", ClassRedefiner.jniSignature("foo/bar/Baz"))
    }

    @Test
    fun `arguments take three positionals and an optional pid in any position`() {
        val parsed = HotswapArgs.parse(arrayOf("--pid", "4321", "com.example", "com.example.Main", "build/Main.class"))

        assertEquals("com.example", parsed.packageName)
        assertEquals("com.example.Main", parsed.binaryClassName)
        assertEquals(File("build/Main.class"), parsed.classFile)
        assertEquals(4321, parsed.pid)
        assertNull(HotswapArgs.parse(arrayOf("a", "b", "c")).pid)
    }

    @Test
    fun `arguments reject a missing positional and a pid that is not a number`() {
        assertFailsWith<IllegalArgumentException> { HotswapArgs.parse(arrayOf("a", "b")) }
        assertFailsWith<IllegalArgumentException> { HotswapArgs.parse(arrayOf("a", "b", "c", "--pid", "x")) }
        assertFailsWith<IllegalArgumentException> { HotswapArgs.parse(arrayOf("a", "b", "c", "--pid")) }
    }

    @Test
    fun `pidof output with several pids is parsed whole, not treated as no process`() {
        assertEquals(listOf(1234, 5678), PidSelection.parse("1234 5678\n"))
        assertEquals(emptyList(), PidSelection.parse(""))
        assertFailsWith<IllegalStateException> { PidSelection.parse("error: no devices/emulators found") }
    }

    @Test
    fun `one pid is used, none and several are refused unless the caller names one`() {
        assertEquals(1234, PidSelection.choose("com.example", listOf(1234), null))

        val none = assertFailsWith<IllegalStateException> { PidSelection.choose("com.example", emptyList(), null) }
        assertTrue("No running process" in none.message.orEmpty())

        val several = assertFailsWith<IllegalStateException> { PidSelection.choose("com.example", listOf(1, 2), null) }
        assertTrue("1, 2" in several.message.orEmpty() && "--pid" in several.message.orEmpty(), several.message)

        assertEquals(2, PidSelection.choose("com.example", listOf(1, 2), 2))
        assertFailsWith<IllegalStateException> { PidSelection.choose("com.example", listOf(1, 2), 3) }
    }

    @Test
    fun `adb forward port is the last number printed, ignoring daemon chatter`() {
        assertEquals(34567, Adb.parseForwardPort("* daemon not running; starting now at tcp:5037\n* daemon started successfully\n34567\n"))
        assertFailsWith<IllegalStateException> { Adb.parseForwardPort("error: closed") }
    }

    @Test
    fun `device API level is read from getprop output`() {
        assertEquals(35, Adb.parseApiLevel("35\n"))
        assertFailsWith<IllegalStateException> { Adb.parseApiLevel("") }
    }
}
