package compose.conveyance.tokens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

/**
 * Guards the packaged Azrienoch font against being committed as a Git LFS pointer.
 *
 * `.gitattributes` exempts `azrienoch_vf.ttf`/`.woff2` from the blanket LFS filter because JitPack
 * and plain checkouts never run `git lfs pull`; if the exemption is lost, those files come back as
 * ~130-byte text stubs that compile and package without complaint and then fail at font load.
 *
 * The expected values here are format constants (the sfnt and WOFF2 magic numbers) and size floors
 * well under the real files (about 2.0 MB and 0.6 MB), deliberately not derived from the files
 * themselves. Runs on `desktop` because it reads the resource by source path, which is the
 * module directory under Gradle's test task.
 */
class ConveyFontResourceTest {

    private fun font(name: String): ByteArray =
        File("src/commonMain/composeResources/font/$name").also {
            assertTrue(it.isFile, "missing font resource ${it.path} (cwd ${File(".").absolutePath})")
        }.readBytes()

    @Test
    fun ttfIsARealTrueTypeFontNotAnLfsPointer() {
        val bytes = font("azrienoch_vf.ttf")

        assertTrue(bytes.size > 1_000_000, "azrienoch_vf.ttf is ${bytes.size} bytes: looks like an LFS pointer")
        assertContentEquals(byteArrayOf(0x00, 0x01, 0x00, 0x00), bytes.copyOfRange(0, 4), "not a TrueType sfnt")
    }

    @Test
    fun woff2IsARealWoff2NotAnLfsPointer() {
        val bytes = font("azrienoch_vf.woff2")

        assertTrue(bytes.size > 100_000, "azrienoch_vf.woff2 is ${bytes.size} bytes: looks like an LFS pointer")
        assertContentEquals("wOF2".encodeToByteArray(), bytes.copyOfRange(0, 4), "not a WOFF2 file")
    }
}
