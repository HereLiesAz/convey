package compose.conveyance.tokens

import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The packaged Azrienoch font is the release `fonts/azrienoch.pin.json` names, byte for byte
 * (`scripts/vendor-azrienoch.mjs` downloads and checks it into `vendor/azrienoch`), not a
 * hand-copied build. Moving the pin without moving the font, or the reverse, fails here.
 *
 * Reads by path from the module directory, which is the working directory of Gradle's test task;
 * the pin sits one level up at the repository root.
 */
class ConveyFontPinTest {

    private val pin = File("../fonts/azrienoch.pin.json").also {
        assertTrue(it.isFile, "missing pin ${it.path} (cwd ${File(".").absolutePath})")
    }.readText()

    private fun pinned(asset: String): Pair<String, Long> {
        val entry = Regex("\"" + Regex.escape(asset) + "\"\\s*:\\s*\\{([^}]*)\\}").find(pin)
            ?: error("$asset is not in the pin")
        val sha = Regex("\"sha256\"\\s*:\\s*\"([0-9a-f]{64})\"").find(entry.groupValues[1])?.groupValues?.get(1)
            ?: error("$asset has no SHA-256 in the pin")
        val size = Regex("\"size\"\\s*:\\s*(\\d+)").find(entry.groupValues[1])?.groupValues?.get(1)?.toLong()
            ?: error("$asset has no size in the pin")
        return sha to size
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun assertPinned(path: String, asset: String) {
        val file = File(path)
        assertTrue(file.isFile, "missing ${file.path} (cwd ${File(".").absolutePath})")
        val (sha, size) = pinned(asset)
        val bytes = file.readBytes()
        assertEquals(size, bytes.size.toLong(), "$path size differs from the pinned $asset")
        assertEquals(sha, sha256(bytes), "$path is not the pinned $asset")
    }

    @Test
    fun theComposeResourceIsThePinnedRelease() =
        assertPinned("src/commonMain/composeResources/font/azrienoch_vf.ttf", "Azrienoch-VF.ttf")

    @Test
    fun theVendoredFilesAreThePinnedRelease() {
        assertPinned("../vendor/azrienoch/Azrienoch-VF.ttf", "Azrienoch-VF.ttf")
        assertPinned("../vendor/azrienoch/Azrienoch-VF.woff2", "Azrienoch-VF.woff2")
    }

    @Test
    fun theVendorManifestRepeatsThePinnedTag() {
        val tag = Regex("\"tag\"\\s*:\\s*\"([^\"]+)\"")
        val manifest = File("../vendor/azrienoch/manifest.json").readText()
        assertEquals(tag.find(pin)?.groupValues?.get(1), tag.find(manifest)?.groupValues?.get(1))
    }
}
