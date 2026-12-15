package compose.conveyance.foundation

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import compose.conveyance.ConveyGrammar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

// Only obviously fake sample text appears here.
class ConveyFieldMaskTest {

    private val dot = ConveyDefaultMaskCharacter

    @Test
    fun maskReplacesEveryCharacterAndKeepsTheLength() {
        assertEquals("$dot$dot$dot$dot", conveyMaskText("abcd", dot, -1))
        assertEquals("", conveyMaskText("", dot, -1))
        assertEquals("****", conveyMaskText("abcd", '*', -1))
    }

    @Test
    fun theClearTailStaysAsTypedAndEverythingBeforeItMasks() {
        assertEquals("$dot$dot${dot}d", conveyMaskText("abcd", dot, 3))
        assertEquals("abcd", conveyMaskText("abcd", dot, 0))
        // An index past the end (stale) reveals nothing.
        assertEquals("$dot$dot$dot$dot", conveyMaskText("abcd", dot, 9))
    }

    @Test
    fun theTransformationMapsOffsetsOneToOne() {
        val t = ConveyMaskTransformation(dot, 2).filter(AnnotatedString("xyz"))
        assertEquals("$dot${dot}z", t.text.text)
        for (i in 0..3) {
            assertEquals(i, t.offsetMapping.originalToTransformed(i))
            assertEquals(i, t.offsetMapping.transformedToOriginal(i))
        }
        assertEquals(OffsetMapping.Identity, t.offsetMapping)
    }

    @Test
    fun transformationsCompareByMaskAndTailAndNeverPrintTheText() {
        assertEquals(ConveyMaskTransformation(dot, 1), ConveyMaskTransformation(dot, 1))
        assertNotEquals(ConveyMaskTransformation(dot, 1), ConveyMaskTransformation(dot, 2))
        assertNotEquals(ConveyMaskTransformation(dot, 1), ConveyMaskTransformation('*', 1))
        assertEquals("ConveyMaskTransformation", ConveyMaskTransformation(dot, 1).toString())
    }

    @Test
    fun oneCharacterAppendedAtTheEndIsTheOnlyEditThatReveals() {
        assertTrue(conveyMaskAppendedOne("", "a"))
        assertTrue(conveyMaskAppendedOne("ab", "abc"))
        // One code point made of a surrogate pair counts as one character.
        assertTrue(conveyMaskAppendedOne("ab", "ab😀"))
        // Not appended one: unchanged, shorter, replaced, inserted in the middle, several at once.
        assertFalse(conveyMaskAppendedOne("abc", "abc"))
        assertFalse(conveyMaskAppendedOne("abc", "ab"))
        assertFalse(conveyMaskAppendedOne("abc", "abx"))
        assertFalse(conveyMaskAppendedOne("abc", "abxc"))
        assertFalse(conveyMaskAppendedOne("abc", "xabc"))
        assertFalse(conveyMaskAppendedOne("abc", "abcde"))
        assertFalse(conveyMaskAppendedOne("ab", "ab\uD83D"))
    }

    @Test
    fun revealStartIsThePreviousLengthOnlyWhenRevealIsOnAndOneWasAppended() {
        assertEquals(2, conveyMaskRevealStart("ab", "abc", reveal = true))
        assertEquals(-1, conveyMaskRevealStart("ab", "abc", reveal = false))
        assertEquals(-1, conveyMaskRevealStart("abc", "ab", reveal = true))
        assertEquals(-1, conveyMaskRevealStart("ab", "abcde", reveal = true))
    }

    @Test
    fun theRevealTimeComesFromTheGrammarsYieldPeriod() {
        assertEquals(1100L, conveyMaskRevealMillis(ConveyGrammar.Default, null))
    }

    @Test
    fun anOverrideReplacesTheGrammarsTimeAndZeroTurnsTheRevealOff() {
        assertEquals(400L, conveyMaskRevealMillis(ConveyGrammar.Default, 400L))
        assertEquals(0L, conveyMaskRevealMillis(ConveyGrammar.Default, 0L))
        assertEquals(0L, conveyMaskRevealMillis(ConveyGrammar.Default, -5L))
    }

    @Test
    fun reducedMotionNeverRevealsWhateverTheOverrideSays() {
        val reduced = ConveyGrammar.Default.reduced()
        assertEquals(0L, conveyMaskRevealMillis(reduced, null))
        assertEquals(0L, conveyMaskRevealMillis(reduced, 5000L))
    }

    @Test
    fun maskedKeyboardIsAPasswordKeyboardWithAutocorrectOff() {
        val o = conveyMaskKeyboardOptions(KeyboardOptions.Default, masked = true)
        assertEquals(KeyboardType.Password, o.keyboardType)
        assertEquals(false, o.autoCorrectEnabled)
    }

    @Test
    fun aKeyboardTypeTheCallerChoseSurvivesMaskingButAutocorrectStillGoesOff() {
        val o = conveyMaskKeyboardOptions(KeyboardOptions(keyboardType = KeyboardType.NumberPassword), masked = true)
        assertEquals(KeyboardType.NumberPassword, o.keyboardType)
        assertEquals(false, o.autoCorrectEnabled)
    }

    @Test
    fun anUnmaskedFieldKeepsTheCallersOptionsExactly() {
        val given = KeyboardOptions(keyboardType = KeyboardType.Email)
        assertEquals(given, conveyMaskKeyboardOptions(given, masked = false))
        assertEquals(KeyboardOptions.Default, conveyMaskKeyboardOptions(KeyboardOptions.Default, masked = false))
    }

    @Test
    fun theToggleSaysTheActionItWillTakeAndTheStateItIsIn() {
        val labels = ConveyRevealLabels()
        assertEquals("Show text" to "hidden", conveyRevealDescription(labels, shown = false))
        assertEquals("Hide text" to "shown", conveyRevealDescription(labels, shown = true))
        val custom = ConveyRevealLabels(show = "Reveal", hide = "Conceal", shown = "visible", hidden = "covered")
        assertEquals("Reveal" to "covered", conveyRevealDescription(custom, shown = false))
        assertEquals("Conceal" to "visible", conveyRevealDescription(custom, shown = true))
    }
}
