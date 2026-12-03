package compose.conveyance.hotswap

import java.io.File

/**
 * `./gradlew :hotswap:run --args="<package> <binary.class.Name> <path/to/Name.class> [--pid <pid>]"`
 * redefines one already-loaded class on the given package's running debuggable process and
 * broadcasts `compose.conveyance.devapp.RELOAD` (`RELOAD_ACTION` in `android-dev-app`) so its
 * `MainActivity` recomposes with the new code. See this module's README for the full explanation
 * and for what here is unverified (it needs a real device).
 *
 * This redefines *one class at a time* and is meant to be driven by a file watcher of your
 * choice (e.g. `entr`, `fswatch`) piping changed `.class` paths in, rather than this tool
 * reinventing file watching -- see the README's suggested `entr` one-liner.
 */
fun main(args: Array<String>) {
    val parsed = HotswapArgs.parse(args)
    require(parsed.classFile.exists()) { "No such class file: ${parsed.classFile}" }

    val sdkRoot = File(
        System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
            ?: error("Set ANDROID_HOME or ANDROID_SDK_ROOT")
    )
    val d8 = ClassRedefiner.findD8(sdkRoot)
    val androidJar = ClassRedefiner.findAndroidJar(sdkRoot)

    val pid = PidSelection.choose(
        parsed.packageName,
        PidSelection.parse(adbAllowingFailure("shell", "pidof", parsed.packageName)),
        parsed.pid,
    )
    val minApi = Adb.parseApiLevel(adb("shell", "getprop", "ro.build.version.sdk"))

    println("Redexing ${parsed.binaryClassName} via d8 (min-api $minApi)...")
    val dexBytes = ClassRedefiner.redex(parsed.classFile, d8, androidJar, minApi)

    // Let adb pick the local port: a port derived from the pid can collide with another
    // forward, or with whatever already listens there.
    val localPort = Adb.parseForwardPort(adb("forward", "tcp:0", "jdwp:$pid"))
    try {
        println("Connecting to JDWP on 127.0.0.1:$localPort (pid $pid)...")
        JdwpClient.connect("127.0.0.1", localPort).use { client ->
            val signature = ClassRedefiner.jniSignature(parsed.binaryClassName)
            val refType = client.classBySignature(signature)
                ?: error("Class not found on device (is it loaded yet?): $signature")
            println("Sending RedefineClasses for $signature...")
            client.redefineClass(refType, dexBytes)
        }
    } finally {
        adbAllowingFailure("forward", "--remove", "tcp:$localPort")
    }

    println("Broadcasting reload to ${parsed.packageName}...")
    adb("shell", "am", "broadcast", "-a", "compose.conveyance.devapp.RELOAD", "-p", parsed.packageName)
    println("Done.")
}

/** The command line: three positional arguments and an optional `--pid`. */
data class HotswapArgs(
    val packageName: String,
    val binaryClassName: String,
    val classFile: File,
    val pid: Int?,
) {
    companion object {
        private const val USAGE = "Usage: <package> <binary.class.Name> <path/to/Name.class> [--pid <pid>]"

        fun parse(args: Array<String>): HotswapArgs {
            val positional = mutableListOf<String>()
            var pid: Int? = null
            var i = 0
            while (i < args.size) {
                if (args[i] == "--pid") {
                    val value = args.getOrNull(i + 1)
                    pid = value?.toIntOrNull() ?: throw IllegalArgumentException("--pid needs a number. $USAGE")
                    i += 2
                } else {
                    positional += args[i]
                    i++
                }
            }
            require(positional.size == 3) { USAGE }
            return HotswapArgs(positional[0], positional[1], File(positional[2]), pid)
        }
    }
}

/** Choosing the process to attach to from what `pidof` reported. */
object PidSelection {
    /** Pids in `pidof`'s whitespace-separated output; blank output is no process. */
    fun parse(output: String): List<Int> =
        output.split(Regex("\\s+")).filter { it.isNotEmpty() }.map {
            it.toIntOrNull() ?: error("Unexpected `pidof` output: ${output.trim()}")
        }

    /**
     * `pidof` reports every process with that exact name, so more than one is possible after a
     * crash-restart or with a multi-process app; guessing among them would redefine a class in
     * the wrong process, so the caller must name one with `--pid`.
     */
    fun choose(packageName: String, running: List<Int>, requested: Int?): Int = when {
        requested != null -> {
            check(requested in running) {
                "--pid $requested is not a running process named $packageName (running: $running)"
            }
            requested
        }
        running.isEmpty() -> error("No running process for $packageName (is it installed and launched?)")
        running.size == 1 -> running.single()
        else -> error("Several processes are named $packageName: ${running.joinToString()}. Pass --pid <pid>.")
    }
}

/** Parsing of adb's output; kept apart from the process plumbing so it is testable. */
object Adb {
    /** `adb forward tcp:0 ...` prints the port it allocated; earlier lines may be daemon chatter. */
    fun parseForwardPort(output: String): Int =
        output.lines().map { it.trim() }.lastOrNull { it.matches(Regex("\\d+")) }?.toInt()
            ?: error("adb forward did not report a local port:\n$output")

    fun parseApiLevel(output: String): Int =
        output.lines().map { it.trim() }.lastOrNull { it.matches(Regex("\\d+")) }?.toInt()
            ?: error("Could not read the device's API level (ro.build.version.sdk):\n$output")
}

private class AdbResult(val exit: Int, val output: String)

private fun runAdb(vararg args: String): AdbResult {
    val process = ProcessBuilder("adb", *args).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().readText()
    return AdbResult(process.waitFor(), output)
}

private fun adb(vararg args: String): String {
    val result = runAdb(*args)
    check(result.exit == 0) { "adb ${args.joinToString(" ")} failed (exit ${result.exit}):\n${result.output}" }
    return result.output
}

/** For commands whose non-zero exit is an answer, not an error: `pidof` exits 1 when nothing matches. */
private fun adbAllowingFailure(vararg args: String): String = runAdb(*args).output
