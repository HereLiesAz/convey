package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyGraphemesTest {

    @Test
    fun plainTextSplitsIntoSingleCharacters() {
        assertEquals(listOf("a", "b", "c"), splitGraphemes("abc"))
        assertEquals(emptyList(), splitGraphemes(""))
    }

    @Test
    fun aSurrogatePairIsOneGlyph() {
        assertEquals(listOf("😀", "a"), splitGraphemes("😀a"))
    }

    @Test
    fun aLoneSurrogateDoesNotCrash() {
        assertEquals(listOf("\uD83D", "a"), splitGraphemes("\uD83Da"))
    }

    @Test
    fun aCombiningMarkStaysWithItsBase() {
        assertEquals(listOf("é", "x"), splitGraphemes("éx"))
        assertEquals(listOf("ạ̀"), splitGraphemes("ạ̀"))
    }

    @Test
    fun aZeroWidthJoinerSequenceIsOneGlyph() {
        val family = "👨‍👩‍👧"
        assertEquals(listOf(family), splitGraphemes(family))
    }

    @Test
    fun aJoinerBetweenOrdinaryLettersDoesNotGlueTheNextOne() {
        assertEquals(listOf("a‍", "b"), splitGraphemes("a‍b"))
    }

    @Test
    fun aSkinToneModifierStaysWithItsEmoji() {
        val thumbs = "👍🏽"
        assertEquals(listOf(thumbs), splitGraphemes(thumbs))
    }

    @Test
    fun regionalIndicatorsPairIntoFlags() {
        val us = "🇺🇸"
        val fr = "🇫🇷"
        assertEquals(listOf(us, fr), splitGraphemes(us + fr))
        assertEquals(listOf(us, "🇫"), splitGraphemes(us + "🇫"))
    }

    @Test
    fun aKeycapIsOneGlyph() {
        assertEquals(listOf("1️⃣"), splitGraphemes("1️⃣"))
    }

    @Test
    fun carriageReturnLineFeedIsOneGlyphButOtherControlsAreNot() {
        assertEquals(listOf("\r\n"), splitGraphemes("\r\n"))
        assertEquals(listOf("\n", "\n"), splitGraphemes("\n\n"))
        assertEquals(listOf("\n", "́"), splitGraphemes("\ń"))
    }

    @Test
    fun hangulJamoJoinIntoOneSyllable() {
        assertEquals(listOf("한"), splitGraphemes("한"))
        assertEquals(listOf("한", "글"), splitGraphemes("한글"))
        assertEquals(listOf("한"), splitGraphemes("한"))
        // A precomposed LV syllable takes a trailing consonant jamo.
        assertEquals(listOf("각"), splitGraphemes("각"))
    }

    @Test
    fun splittingNeverLosesOrReordersText() {
        val samples = listOf(
            "plain", "café", "é̂", "😀😁", "a‍b",
            "🇺🇸🇫", "\r\n\r\n", "mixed 👍🏽 text",
        )
        for (s in samples) assertEquals(s, splitGraphemes(s).joinToString(""))
    }

    @Test
    fun scriptsThatNeedShapingAreDetected() {
        assertTrue(needsContextualShaping("مرحبا"))
        assertTrue(needsContextualShaping("שלום"))
        assertTrue(needsContextualShaping("नमस्ते"))
        assertTrue(needsContextualShaping("ไทย"))
        assertTrue(needsContextualShaping("Hello م"))
    }

    @Test
    fun scriptsThatSplitSafelyAreNotFlagged() {
        assertFalse(needsContextualShaping("Hello"))
        assertFalse(needsContextualShaping("café"))
        assertFalse(needsContextualShaping("日本語"))
        assertFalse(needsContextualShaping("😀"))
        assertFalse(needsContextualShaping(""))
    }
}
