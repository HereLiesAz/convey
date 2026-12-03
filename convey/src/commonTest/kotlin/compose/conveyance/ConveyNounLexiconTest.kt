package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConveyNounLexiconTest {

    @Test
    fun classifiesPrototypicalAnimalsAsAnimate() {
        assertEquals(ConveyNounAnimacy.Animate, ConveyNounLexicon.classify("cheetah")?.animacy)
        assertEquals(ConveyNounAnimacy.Animate, ConveyNounLexicon.classify("gazelle")?.animacy)
        assertEquals(ConveyNounAnimacy.Animate, ConveyNounLexicon.classify("dog")?.animacy)
        assertEquals(ConveyNounAnimacy.Animate, ConveyNounLexicon.classify("person")?.animacy)
    }

    @Test
    fun classifiesPrototypicalArtifactsAsInanimate() {
        assertEquals(ConveyNounAnimacy.Inanimate, ConveyNounLexicon.classify("rock")?.animacy)
        assertEquals(ConveyNounAnimacy.Inanimate, ConveyNounLexicon.classify("table")?.animacy)
        assertEquals(ConveyNounAnimacy.Inanimate, ConveyNounLexicon.classify("chair")?.animacy)
    }

    @Test
    fun classifiesSubstancesAsMass() {
        assertEquals(ConveyNounCountability.Mass, ConveyNounLexicon.classify("water")?.countability)
        assertEquals(ConveyNounCountability.Mass, ConveyNounLexicon.classify("sand")?.countability)
    }

    @Test
    fun disambiguatesPolysemousNounsViaContext() {
        // "jelly"'s primary (most frequent) WordNet sense is the edible dessert (noun.food,
        // Count); only its third sense ("any substance having the consistency of jelly or
        // gelatin") is noun.substance. Without context the primary sense wins, honestly -- with
        // disambiguating context whose vocabulary overlaps that third sense's own gloss
        // ("consistency"), Simplified Lesk resolves to it instead.
        assertEquals(ConveyNounCountability.Count, ConveyNounLexicon.classify("jelly")?.countability)
        assertEquals(
            ConveyNounCountability.Mass,
            ConveyNounLexicon.classify("jelly", context = "a soft wobbling consistency")?.countability,
        )
    }

    @Test
    fun classifiesOrdinaryObjectsAsCount() {
        assertEquals(ConveyNounCountability.Count, ConveyNounLexicon.classify("cheetah")?.countability)
        assertEquals(ConveyNounCountability.Count, ConveyNounLexicon.classify("gazelle")?.countability)
        assertEquals(ConveyNounCountability.Count, ConveyNounLexicon.classify("table")?.countability)
    }

    @Test
    fun handlesIrregularPluralsViaNounExc() {
        assertEquals(ConveyNounAnimacy.Animate, ConveyNounLexicon.classify("mice")?.animacy)
        assertEquals(ConveyNounAnimacy.Animate, ConveyNounLexicon.classify("children")?.animacy)
    }

    @Test
    fun returnsNullForWordsWithNoWordNetNounEntry() {
        assertNull(ConveyNounLexicon.classify("zzqxblorp"))
    }

    @Test
    fun lemmatizesRegularPlurals() {
        assertEquals("cheetah", ConveyNounLexicon.lemmatize("cheetahs"))
        assertEquals("gazelle", ConveyNounLexicon.lemmatize("gazelles"))
        assertEquals("fox", ConveyNounLexicon.lemmatize("foxes"))
        assertEquals("city", ConveyNounLexicon.lemmatize("cities"))
    }

    @Test
    fun colloquiallyAnimateNounsFollowWordNetsHierarchyNotIntuition() {
        // Pinned against the shipped data, as ConveyNounLexicon documents: a zombie's primary
        // WordNet sense is a person, while robot, vampire and ghost sit outside person/animal.
        assertEquals(ConveyNounAnimacy.Animate, ConveyNounLexicon.classify("zombie")?.animacy)
        assertEquals(ConveyNounAnimacy.Inanimate, ConveyNounLexicon.classify("robot")?.animacy)
        assertEquals(ConveyNounAnimacy.Inanimate, ConveyNounLexicon.classify("vampire")?.animacy)
        assertEquals(ConveyNounAnimacy.Inanimate, ConveyNounLexicon.classify("ghost")?.animacy)
    }

    @Test
    fun animacyAndCountabilityAreIndependentAxes() {
        // A swap of the animate/inanimate flags, or of mass/count, would flip one of these.
        val dog = ConveyNounLexicon.classify("dog")
        val water = ConveyNounLexicon.classify("water")
        assertEquals(ConveyNounProperties(ConveyNounAnimacy.Animate, ConveyNounCountability.Count), dog)
        assertEquals(ConveyNounProperties(ConveyNounAnimacy.Inanimate, ConveyNounCountability.Mass), water)
        assertEquals(ConveyNounProperties(ConveyNounAnimacy.Inanimate, ConveyNounCountability.Count), ConveyNounLexicon.classify("rock"))
    }

    @Test
    fun edgePunctuationAndPossessivesDoNotStopANounResolving() {
        val dog = ConveyNounLexicon.classify("dog")
        assertEquals(dog, ConveyNounLexicon.classify("dog."))
        assertEquals(dog, ConveyNounLexicon.classify("dog's"))
        assertEquals(ConveyNounLexicon.classify("cheetah"), ConveyNounLexicon.classify("(cheetahs)"))
        assertEquals("dog", ConveyNounLexicon.lemmatize("dog's"))
    }

    @Test
    fun emptyAndPunctuationOnlyInputHaveNoNounEntry() {
        assertNull(ConveyNounLexicon.classify(""))
        assertNull(ConveyNounLexicon.classify("..."))
        assertNull(ConveyNounLexicon.lemmatize(""))
        assertNull(ConveyNounLexicon.lemmatize("..."))
    }

    @Test
    fun theLexiconReportsItselfLoadedOnceUsed() {
        ConveyNounLexicon.classify("dog")
        kotlin.test.assertTrue(ConveyNounLexicon.isLoaded)
    }
}
