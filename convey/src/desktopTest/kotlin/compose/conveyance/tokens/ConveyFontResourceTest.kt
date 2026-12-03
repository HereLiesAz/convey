package compose.conveyance.tokens

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

/**
 * Guards the packaged Azrienoch font against being committed as a Git LFS pointer.
 *
 * `.gitattributes` exempts `azrienoch_vf.ttf` from the blanket LFS filter because JitPack
 * and plain checkouts never run `git lfs pull`; if the exemption is lost, those files come back as
 * ~130-byte text stubs that compile and package without complaint and then fail at font load.
 *
 * The expected values here are a format constant (the sfnt magic number) and a size floor
 * well under the real file (about 2.0 MB), deliberately not derived from the files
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

    /**
     * Compose Resources keys a font by file stem, so a second file with the same stem (say a
     * `.woff2` next to the `.ttf`) makes `Res.font.azrienoch_vf` ambiguous and every
     * `conveyTypeFontFamily` call throws "has more than one file" at runtime, on every target.
     */
    @Test
    fun everyFontResourceStemIsUnique() {
        val dir = File("src/commonMain/composeResources/font")
        assertTrue(dir.isDirectory, "missing ${dir.path} (cwd ${File(".").absolutePath})")
        val byStem = dir.listFiles().orEmpty().filter { it.isFile }.groupBy { it.nameWithoutExtension }
        val clashes = byStem.filterValues { it.size > 1 }
        assertTrue(clashes.isEmpty(), "font resource IDs backed by several files: " + clashes.mapValues { (_, v) -> v.map { it.name } })
    }
}
