package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveySvoSceneTest {

    @Test
    fun everyVectorParsesToItsExpectedTriple() {
        for (v in SVO_VECTORS) {
            val parts = parseSvoHeuristic(v.sentence)
            val expected = if (v.subject == null) null else ConveySvoParts(v.subject, v.verb!!, v.obj!!)
            assertEquals(expected, parts, "\"${v.sentence}\"")
        }
    }

    @Test
    fun mainVerbWinsOverANounThatIsAlsoAVerb() {
        // WordNet has a verb "dog" and a verb "cat"; the determiners mark them as nouns here.
        assertEquals(ConveySvoParts("dog", "chased", "cat"), parseSvoHeuristic("The dog chased the cat"))
        assertEquals(ConveySvoParts("cat", "sat", "mat"), parseSvoHeuristic("The cat sat on the mat."))
    }

    @Test
    fun aModifierIsNeverTakenForTheVerb() {
        assertEquals(
            ConveySvoParts("fox", "jumps", "dog"),
            parseSvoHeuristic("The quick brown fox jumps over the lazy dog."),
        )
    }

    @Test
    fun threeNounsWithoutAVerbAreDeclinedRatherThanGuessed() {
        assertNull(parseSvoHeuristic("The cheetah gazelle"))
        assertNull(parseSvoHeuristic("cheetah hunts"))
        assertNull(parseSvoHeuristic("cheetah"))
        assertNull(parseSvoHeuristic(""))
    }

    @Test
    fun anAdverbBeforeTheVerbIsNotTheSubject() {
        assertEquals("She", parseSvoHeuristic("She quickly ran home")?.subject)
    }

    @Test
    fun theThingGivenIsTheObjectOfADitransitiveVerb() {
        assertEquals("book", parseSvoHeuristic("Maria gave John a book")?.obj)
    }

    @Test
    fun aLaterClauseNeverOutranksTheMainClause() {
        val parts = parseSvoHeuristic("The scientist calmly considered the data, weighing each possibility before she decided.")
        assertEquals(ConveySvoParts("scientist", "considered", "data"), parts)
    }

    @Test
    fun positionsPointAtTheOriginalTokensSoNoWordIsDropped() {
        val sentence = "The quick brown fox jumps over the lazy dog."
        val parse = assertNotNull(parseSvo(sentence))
        assertEquals(sentence.split(" "), parse.tokens)
        assertEquals("fox", parse.tokens[parse.subjectIndex])
        assertEquals("jumps", parse.tokens[parse.verbIndex])
        assertEquals("dog.", parse.tokens[parse.objectIndex])
    }

    @Test
    fun confidenceIsAtLeastTheDocumentedMinimum() {
        for (v in SVO_VECTORS.filter { it.subject != null }) {
            val parse = assertNotNull(parseSvo(v.sentence), v.sentence)
            assertTrue(parse.confidence >= ConveySvoChunker.MIN_CONFIDENCE, v.sentence)
        }
    }

    @Test
    fun aPrepositionIsNeverTheObject() {
        assertNull(parseSvo("The dog looked at"))
        assertNull(parseSvo("The dog looked there"))
        val chased = assertNotNull(parseSvo("The dog chased him"))
        assertEquals("him", chased.tokens[chased.objectIndex])
    }
}
