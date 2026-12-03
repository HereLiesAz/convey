package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs against the real compiled WordNet/VerbNet data; every expectation here was checked against it. */
class ConveyVerbLexiconTest {

    // ── lemmatize ────────────────────────────────────────────────────────────

    @Test
    fun lemmatizesRegularInflections() {
        assertEquals("run", ConveyVerbLexicon.lemmatize("runs"))
        assertEquals("walk", ConveyVerbLexicon.lemmatize("walked"))
        assertEquals("hunt", ConveyVerbLexicon.lemmatize("hunts"))
    }

    @Test
    fun lemmatizesIrregularFormsThroughTheExceptionTable() {
        assertEquals("run", ConveyVerbLexicon.lemmatize("ran"))
        assertEquals("tell", ConveyVerbLexicon.lemmatize("told"))
        assertEquals("sit", ConveyVerbLexicon.lemmatize("sat"))
    }

    @Test
    fun aBaseFormVerbBeatsAnIrregularReinterpretation() {
        // Documented limitation: "saw" is itself a verb (to cut), so it never resolves to "see".
        assertEquals("saw", ConveyVerbLexicon.lemmatize("saw"))
    }

    @Test
    fun edgePunctuationDoesNotStopAWordResolving() {
        assertEquals("run", ConveyVerbLexicon.lemmatize("ran."))
        assertEquals("say", ConveyVerbLexicon.lemmatize("\"said,\""))
        assertEquals("hunt", ConveyVerbLexicon.lemmatize("(hunts)"))
    }

    @Test
    fun wordsWithNoVerbEntryHaveNoLemma() {
        assertNull(ConveyVerbLexicon.lemmatize("zzqxblorp"))
        assertNull(ConveyVerbLexicon.lemmatize(""))
        assertNull(ConveyVerbLexicon.lemmatize("..."))
    }

    @Test
    fun irregularFormsAreRecognisedButBaseAndRegularFormsAreNot() {
        assertTrue(ConveyVerbLexicon.isIrregularForm("ran"))
        assertTrue(ConveyVerbLexicon.isIrregularForm("told"))
        assertTrue(ConveyVerbLexicon.isIrregularForm("ran."))
        assertFalse(ConveyVerbLexicon.isIrregularForm("run"))
        assertFalse(ConveyVerbLexicon.isIrregularForm("runs"))
        assertFalse(ConveyVerbLexicon.isIrregularForm("zzqxblorp"))
        assertFalse(ConveyVerbLexicon.isIrregularForm(""))
    }

    // ── classify ─────────────────────────────────────────────────────────────

    @Test
    fun classifiesEachWordNetDomainFromAPrototypicalVerb() {
        assertEquals(ConveyVerbClass.Possession, ConveyVerbLexicon.classify("give"))
        assertEquals(ConveyVerbClass.Consumption, ConveyVerbLexicon.classify("eat"))
        assertEquals(ConveyVerbClass.Weather, ConveyVerbLexicon.classify("rain"))
        assertEquals(ConveyVerbClass.Emotion, ConveyVerbLexicon.classify("love"))
        assertEquals(ConveyVerbClass.Communication, ConveyVerbLexicon.classify("told"))
    }

    @Test
    fun verbNetRefinementsOverrideTheWordNetDomain() {
        assertEquals(ConveyVerbClass.SubtleBody, ConveyVerbLexicon.classify("breathe"))
        assertEquals(ConveyVerbClass.MannerAgent, ConveyVerbLexicon.classify("run"))
        assertEquals(ConveyVerbClass.MannerAgent, ConveyVerbLexicon.classify("walks"))
        assertEquals(ConveyVerbClass.Contact, ConveyVerbLexicon.classify("hit"))
    }

    @Test
    fun verbNetOverridesCanFlipADomainAndTheDocsSayExactlyWhich() {
        // "think" is verb.cognition in WordNet but its primary sense is VerbNet-linked to an
        // emotional-state class, so it classifies as Emotion. ConveyVerbClass documents this;
        // if the data is regenerated and this changes, update that doc comment with it.
        assertEquals(ConveyVerbClass.Emotion, ConveyVerbLexicon.classify("think"))
        assertEquals(ConveyVerbClass.Emotion, ConveyVerbLexicon.classify("thinks"))
        // A Lesk-resolved sense that VerbNet did not link keeps its WordNet domain.
        assertEquals(
            ConveyVerbClass.Cognition,
            ConveyVerbLexicon.classify("thinks", "She thinks about the problem"),
        )
    }

    @Test
    fun classificationIsTheSameWithOrWithoutEdgePunctuation() {
        for (word in listOf("hunts", "ran", "said", "walked", "breathe")) {
            val plain = ConveyVerbLexicon.classify(word)
            assertEquals(plain, ConveyVerbLexicon.classify("$word."), "$word.")
            assertEquals(plain, ConveyVerbLexicon.classify("\"$word,\""), "\"$word,\"")
            assertEquals(plain, ConveyVerbLexicon.classify("($word)"), "($word)")
        }
        assertNotEquals(ConveyVerbClass.Unclassified, ConveyVerbLexicon.classify("ran."))
    }

    @Test
    fun unknownOrEmptyWordsAreUnclassifiedNotAnError() {
        assertEquals(ConveyVerbClass.Unclassified, ConveyVerbLexicon.classify("zzqxblorp"))
        assertEquals(ConveyVerbClass.Unclassified, ConveyVerbLexicon.classify(""))
        assertEquals(ConveyVerbClass.Unclassified, ConveyVerbLexicon.classify("..."))
    }

    @Test
    fun contextSelectsASenseWithoutChangingAnUnambiguousVerb() {
        assertEquals(ConveyVerbClass.Competition, ConveyVerbLexicon.classify("hunts", "The cheetah hunts the gazelle"))
        assertEquals(
            ConveyVerbLexicon.classify("hunts"),
            ConveyVerbLexicon.classify("hunts", "The cheetah hunts the gazelle"),
        )
    }

    @Test
    fun classifyIsDeterministic() {
        val first = ConveyVerbLexicon.classify("runs", "The cheetah runs across the field")
        repeat(5) { assertEquals(first, ConveyVerbLexicon.classify("runs", "The cheetah runs across the field")) }
    }

    @Test
    fun theLexiconReportsItselfLoadedOnceUsed() {
        ConveyVerbLexicon.classify("run")
        assertTrue(ConveyVerbLexicon.isLoaded)
    }

    // ── topographical category ───────────────────────────────────────────────

    @Test
    fun topographicalCategoriesComeFromTheResolvedSensesGloss() {
        assertEquals(ConveyTopographicalCategory.Descent, ConveyVerbLexicon.topographicalCategory("fell", "The leaves fell to the ground"))
        assertEquals(ConveyTopographicalCategory.Ascent, ConveyVerbLexicon.topographicalCategory("rose", "The balloon rose into the sky"))
        assertEquals(ConveyTopographicalCategory.Encircle, ConveyVerbLexicon.topographicalCategory("surrounded", "The wolves surrounded the camp"))
        assertEquals(ConveyTopographicalCategory.Scatter, ConveyVerbLexicon.topographicalCategory("scattered", "The seeds scattered"))
    }

    @Test
    fun aVerbWithNoSpatialShapeHasNoTopographicalCategory() {
        assertNull(ConveyVerbLexicon.topographicalCategory("walk"))
        assertNull(ConveyVerbLexicon.topographicalCategory("zzqxblorp"))
        assertNull(ConveyVerbLexicon.topographicalCategory(""))
    }

    @Test
    fun isDescentIsTheDescentCategory() {
        assertTrue(ConveyVerbLexicon.isDescent("fell", "The leaves fell to the ground"))
        assertFalse(ConveyVerbLexicon.isDescent("rose", "The balloon rose into the sky"))
    }
}
