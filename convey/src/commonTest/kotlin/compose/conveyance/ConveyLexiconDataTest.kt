package compose.conveyance

import compose.conveyance.internal.ConveyNounData
import compose.conveyance.internal.ConveyVerbData
import compose.conveyance.internal.forEachBlobLine
import compose.conveyance.internal.normalizeLexiconToken
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Format guards on the generated data blobs. The generated files are not hand-editable, so these
 * catch a regeneration that mangled them: a chunk over the JVM's per-constant limit, the stray
 * backslash-dollar sequence an earlier generator emitted into glosses, a missing section, or an
 * index outside the table the loaders decode it against.
 */
class ConveyLexiconDataTest {

    private fun lines(chunks: Array<String>): List<String> {
        val out = ArrayList<String>()
        forEachBlobLine(chunks) { out.add(it) }
        return out
    }

    private fun sections(all: List<String>): Map<String, List<String>> {
        val result = LinkedHashMap<String, MutableList<String>>()
        var current: MutableList<String>? = null
        for (line in all) {
            if (line.startsWith("##")) {
                current = ArrayList<String>().also { result[line] = it }
            } else if (line.isNotEmpty()) {
                current!!.add(line)
            }
        }
        return result
    }

    @Test
    fun everyChunkFitsTheJvmConstantLimit() {
        for ((name, chunks) in listOf("verb" to ConveyVerbData.chunks, "noun" to ConveyNounData.chunks)) {
            chunks.forEachIndexed { i, chunk ->
                val bytes = chunk.encodeToByteArray().size
                assertTrue(bytes <= 65535, "$name chunk $i is $bytes bytes")
            }
        }
    }

    @Test
    fun noGlossCarriesAStrayBackslashDollar() {
        for ((name, chunks) in listOf("verb" to ConveyVerbData.chunks, "noun" to ConveyNounData.chunks)) {
            for (line in lines(chunks)) assertFalse(line.contains("\\$"), "$name line has a stray escape: $line")
        }
    }

    @Test
    fun verbBlobHasItsFourSectionsInOrder() {
        val s = sections(lines(ConveyVerbData.chunks))
        assertEquals(listOf("##SYN", "##LEM", "##EXC", "##REF"), s.keys.toList())
    }

    @Test
    fun nounBlobHasItsThreeSectionsInOrder() {
        val s = sections(lines(ConveyNounData.chunks))
        assertEquals(listOf("##SYN", "##LEM", "##EXC"), s.keys.toList())
    }

    @Test
    fun verbRecordsDecodeAgainstTheTablesTheLoaderUses() {
        val s = sections(lines(ConveyVerbData.chunks))
        val offsets = HashSet<Int>()
        for (line in s.getValue("##SYN")) {
            val f = line.split('\t', limit = 3)
            assertEquals(3, f.size, line)
            assertTrue(f[1].toInt() in 0..14, "domain code out of range: $line")
            offsets.add(f[0].toInt())
        }
        for (line in s.getValue("##LEM")) {
            val f = line.split('\t')
            assertEquals(2, f.size, line)
            for (o in f[1].split(',')) assertTrue(o.toInt() in offsets, "lemma ${f[0]} points at unknown synset $o")
        }
        for (line in s.getValue("##REF")) {
            val f = line.split('\t')
            assertEquals(2, f.size, line)
            assertTrue(f[0].toInt() in offsets, "refinement for unknown synset: $line")
            assertTrue(f[1].toInt() in 0..8, "refinement code out of range: $line")
        }
    }

    @Test
    fun nounRecordsDecodeAgainstTheTablesTheLoaderUses() {
        val s = sections(lines(ConveyNounData.chunks))
        val offsets = HashSet<Int>()
        for (line in s.getValue("##SYN")) {
            val f = line.split('\t', limit = 5)
            assertEquals(5, f.size, line)
            assertTrue(f[2] == "0" || f[2] == "1", "animate flag: $line")
            assertTrue(f[3] == "0" || f[3] == "1", "mass flag: $line")
            offsets.add(f[0].toInt())
        }
        for (line in s.getValue("##LEM")) {
            val f = line.split('\t')
            assertEquals(2, f.size, line)
            for (o in f[1].split(',')) assertTrue(o.toInt() in offsets, "lemma ${f[0]} points at unknown synset $o")
        }
        for (line in s.getValue("##EXC")) assertEquals(2, line.split('\t').size, line)
    }

    @Test
    fun theShippedDataHasTheDocumentedScale() {
        val verbs = sections(lines(ConveyVerbData.chunks))
        assertEquals(13767, verbs.getValue("##SYN").size)
        assertEquals(1502, verbs.getValue("##REF").size)
        val nouns = sections(lines(ConveyNounData.chunks))
        assertEquals(82115, nouns.getValue("##SYN").size)
    }

    // ── forEachBlobLine / token normalisation ────────────────────────────────

    @Test
    fun aRecordSplitAcrossChunksIsStillOneLine() {
        val got = ArrayList<String>()
        forEachBlobLine(arrayOf("alpha\nbe", "ta\ngam", "ma")) { got.add(it) }
        assertEquals(listOf("alpha", "beta", "gamma"), got)
    }

    @Test
    fun noEmptyChunkOrTrailingNewlineChangesTheRecords() {
        val got = ArrayList<String>()
        forEachBlobLine(arrayOf("a\n", "", "b\n")) { got.add(it) }
        assertEquals(listOf("a", "b"), got)
    }

    @Test
    fun tokenNormalisationTrimsEdgesLowercasesAndDropsPossessives() {
        assertEquals("ran", normalizeLexiconToken("ran."))
        assertEquals("said", normalizeLexiconToken("\"Said,\""))
        assertEquals("dog", normalizeLexiconToken("Dog's"))
        assertEquals("dog", normalizeLexiconToken("dog’s"))
        assertEquals("vice-chairman", normalizeLexiconToken("(Vice-Chairman)"))
        assertEquals("", normalizeLexiconToken("..."))
        assertEquals("", normalizeLexiconToken(""))
    }
}
