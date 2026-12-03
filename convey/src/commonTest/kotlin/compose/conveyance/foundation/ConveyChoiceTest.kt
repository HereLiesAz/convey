package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyChoiceTest {
    private val print = ConveyChoiceOption("print", "Print")
    private val poster = ConveyChoiceOption("poster", "Poster")
    private val sticker = ConveyChoiceOption("sticker", "Sticker", blockedReason = "Needs Pro")
    private val options = listOf(print, poster, sticker)

    // ── blocked and reasons ──

    @Test
    fun anOptionIsBlockedByItsReasonItsGateOrTheGroup() {
        assertFalse(conveyChoiceOptionBlocked(print, ConveyState.Rest))
        assertTrue(conveyChoiceOptionBlocked(sticker, ConveyState.Rest))
        assertTrue(conveyChoiceOptionBlocked(print, ConveyState.Blocked))
        val shut = ConveyChoiceOption("x", "X", gate = ConveyGate("g") { false })
        val open = ConveyChoiceOption("y", "Y", gate = ConveyGate("g") { true })
        assertTrue(conveyChoiceOptionBlocked(shut, ConveyState.Rest))
        assertFalse(conveyChoiceOptionBlocked(open, ConveyState.Rest))
    }

    @Test
    fun theReasonIsTheOptionsOwnElseTheGroupsBlockedLabel() {
        val labels = ConveyLabels(blocked = "Not yet")
        assertEquals("Needs Pro", conveyChoiceOptionReason(sticker, ConveyState.Rest, labels))
        assertNull(conveyChoiceOptionReason(print, ConveyState.Rest, labels))
        assertEquals("Not yet", conveyChoiceOptionReason(print, ConveyState.Blocked, labels))
        assertEquals("Needs Pro", conveyChoiceOptionReason(sticker, ConveyState.Blocked, labels))
        val shut = ConveyChoiceOption("x", "X", gate = ConveyGate("g") { false })
        assertEquals("Not yet", conveyChoiceOptionReason(shut, ConveyState.Rest, labels))
    }

    @Test
    fun aBlockedOptionWithNoWordsHasNoReasonText() {
        assertNull(conveyChoiceOptionReason(print, ConveyState.Blocked, ConveyLabels()))
        assertNull(conveyChoiceOptionReason(ConveyChoiceOption("a", "A", blockedReason = " "), ConveyState.Rest, ConveyLabels()))
    }

    // ── taps ──

    @Test
    fun manyTogglesAnOptionIntoAndOutOfTheSelection() {
        val add = conveyChoiceTap(setOf("print"), poster, ConveyChoiceMode.Many, false, ConveyState.Rest)
        assertEquals(ConveyChoiceTap.Select(setOf("print", "poster")), add)
        val remove = conveyChoiceTap(setOf("print", "poster"), print, ConveyChoiceMode.Many, false, ConveyState.Rest)
        assertEquals(ConveyChoiceTap.Select(setOf("poster")), remove)
    }

    @Test
    fun manyCanEmptyTheSelection() {
        assertEquals(
            ConveyChoiceTap.Select(emptySet()),
            conveyChoiceTap(setOf("print"), print, ConveyChoiceMode.Many, false, ConveyState.Rest),
        )
    }

    @Test
    fun oneReplacesTheSelection() {
        assertEquals(
            ConveyChoiceTap.Select(setOf("poster")),
            conveyChoiceTap(setOf("print"), poster, ConveyChoiceMode.One, false, ConveyState.Rest),
        )
        assertEquals(
            ConveyChoiceTap.Select(setOf("print")),
            conveyChoiceTap(emptySet(), print, ConveyChoiceMode.One, false, ConveyState.Rest),
        )
    }

    @Test
    fun onePressingTheOnlySelectedOptionAgainChangesNothing() {
        assertEquals(
            ConveyChoiceTap.Ignore,
            conveyChoiceTap(setOf("print"), print, ConveyChoiceMode.One, false, ConveyState.Rest),
        )
    }

    @Test
    fun oneWithSeveralSelectedCollapsesToThePressedOne() {
        assertEquals(
            ConveyChoiceTap.Select(setOf("print")),
            conveyChoiceTap(setOf("print", "poster"), print, ConveyChoiceMode.One, false, ConveyState.Rest),
        )
    }

    @Test
    fun aBlockedOptionRefusesInEitherMode() {
        assertEquals(ConveyChoiceTap.Refuse, conveyChoiceTap(emptySet(), sticker, ConveyChoiceMode.Many, true, ConveyState.Rest))
        assertEquals(ConveyChoiceTap.Refuse, conveyChoiceTap(emptySet(), sticker, ConveyChoiceMode.One, true, ConveyState.Rest))
    }

    @Test
    fun aYieldingGroupTakesNoChoicesNotEvenARefusal() {
        assertEquals(ConveyChoiceTap.Ignore, conveyChoiceTap(emptySet(), print, ConveyChoiceMode.Many, false, ConveyState.Yielding))
        assertEquals(ConveyChoiceTap.Ignore, conveyChoiceTap(emptySet(), sticker, ConveyChoiceMode.Many, true, ConveyState.Yielding))
    }

    // ── drawn selection ──

    @Test
    fun manyDrawsTheSelectionAsIs() {
        assertEquals(setOf("poster", "print"), conveyChoiceCoerceSelection(setOf("poster", "print"), ConveyChoiceMode.Many, options))
    }

    @Test
    fun oneDrawsTheFirstSelectedOptionInOptionOrder() {
        assertEquals(setOf("print"), conveyChoiceCoerceSelection(setOf("poster", "print"), ConveyChoiceMode.One, options))
        assertEquals(emptySet(), conveyChoiceCoerceSelection(setOf("nope"), ConveyChoiceMode.One, options))
        assertEquals(emptySet(), conveyChoiceCoerceSelection(emptySet(), ConveyChoiceMode.One, options))
    }

    // ── row motion ──

    @Test
    fun rowMotionPrefersRefusedThenBlockedThenPressed() {
        assertEquals(ConveyState.Refused, conveyChoiceRowMotion(blocked = true, refused = true, pressed = true))
        assertEquals(ConveyState.Blocked, conveyChoiceRowMotion(blocked = true, refused = false, pressed = true))
        assertEquals(ConveyState.Pressed, conveyChoiceRowMotion(blocked = false, refused = false, pressed = true))
        assertEquals(ConveyState.Rest, conveyChoiceRowMotion(blocked = false, refused = false, pressed = false))
    }
}
