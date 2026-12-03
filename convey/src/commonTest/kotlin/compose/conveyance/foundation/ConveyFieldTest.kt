package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyFieldTest {

    @Test
    fun restWithNothingTypedKeepsTheLabelDownAndTheBarEmpty() {
        val look = conveyFieldLook(ConveyState.Rest, focused = false, hasValue = false)
        assertFalse(look.labelFloated)
        assertFalse(look.barFilled)
        assertFalse(look.markShown)
        assertFalse(look.pulsing)
    }

    @Test
    fun focusOrAValueFloatsTheLabel() {
        assertTrue(conveyFieldLook(ConveyState.Rest, focused = true, hasValue = false).labelFloated)
        assertTrue(conveyFieldLook(ConveyState.Rest, focused = false, hasValue = true).labelFloated)
    }

    @Test
    fun onlyFocusFillsTheBarAtRest() {
        assertTrue(conveyFieldLook(ConveyState.Rest, focused = true, hasValue = false).barFilled)
        assertFalse(conveyFieldLook(ConveyState.Rest, focused = false, hasValue = true).barFilled)
    }

    @Test
    fun yieldingFillsAndPulsesTheBarWithoutFocus() {
        val look = conveyFieldLook(ConveyState.Yielding, focused = false, hasValue = true)
        assertTrue(look.barFilled)
        assertTrue(look.pulsing)
        assertTrue(look.labelFloated)
        assertFalse(look.markShown)
    }

    @Test
    fun settledShowsTheMarkAndKeepsTheLabelUpEvenEmpty() {
        val look = conveyFieldLook(ConveyState.Settled, focused = false, hasValue = false)
        assertTrue(look.markShown)
        assertTrue(look.labelFloated)
        assertTrue(look.barFilled)
        assertFalse(look.barDanger)
    }

    @Test
    fun refusedTurnsTheBarToDangerAndShowsNoMark() {
        val look = conveyFieldLook(ConveyState.Refused, focused = false, hasValue = false)
        assertTrue(look.barDanger)
        assertTrue(look.barFilled)
        assertTrue(look.labelFloated)
        assertFalse(look.markShown)
    }

    @Test
    fun blockedDoesNotFillTheBarByItself() {
        val look = conveyFieldLook(ConveyState.Blocked, focused = false, hasValue = false)
        assertFalse(look.barFilled)
        assertFalse(look.barDanger)
    }

    @Test
    fun blockedAndYieldingTakeNoEditsEverythingElseDoes() {
        for (s in ConveyState.entries) {
            val expected = s != ConveyState.Blocked && s != ConveyState.Yielding
            assertEquals(expected, conveyFieldAcceptsInput(s), "state $s")
        }
    }

    @Test
    fun submitRefusesWhenBlockedIgnoresWhenWorkingAndSubmitsOtherwise() {
        assertEquals(ConveyFieldSubmit.Refuse, conveyFieldSubmit(ConveyState.Blocked))
        assertEquals(ConveyFieldSubmit.Ignore, conveyFieldSubmit(ConveyState.Yielding))
        assertEquals(ConveyFieldSubmit.Submit, conveyFieldSubmit(ConveyState.Rest))
        assertEquals(ConveyFieldSubmit.Submit, conveyFieldSubmit(ConveyState.Refused))
        assertEquals(ConveyFieldSubmit.Submit, conveyFieldSubmit(ConveyState.Settled))
    }

    @Test
    fun theInPlaceReasonIsOnlyForBlockedAndRefused() {
        val labels = ConveyLabels(rest = "Email", blocked = "Locked while verified elsewhere.", yielding = "Checking", settled = "Done")
        assertEquals("Locked while verified elsewhere.", conveyInPlaceReason(ConveyState.Blocked, labels))
        assertEquals("Locked while verified elsewhere.", conveyInPlaceReason(ConveyState.Refused, labels))
        assertNull(conveyInPlaceReason(ConveyState.Rest, labels))
        assertNull(conveyInPlaceReason(ConveyState.Yielding, labels))
        assertNull(conveyInPlaceReason(ConveyState.Settled, labels))
    }

    @Test
    fun refusedPrefersItsOwnReasonOverBlocked() {
        val labels = ConveyLabels(blocked = "Locked.", refused = "Needs an @.")
        assertEquals("Needs an @.", conveyInPlaceReason(ConveyState.Refused, labels))
        assertEquals("Locked.", conveyInPlaceReason(ConveyState.Blocked, labels))
    }

    @Test
    fun aMissingOrBlankReasonIsNull() {
        assertNull(conveyInPlaceReason(ConveyState.Blocked, ConveyLabels()))
        assertNull(conveyInPlaceReason(ConveyState.Refused, ConveyLabels(refused = "  ")))
    }

    @Test
    fun stateDescriptionIsTheLabelOrAFallbackAndNullAtRest() {
        val labels = ConveyLabels(blocked = "Locked while verified.", yielding = "Checking the address", settled = "Address accepted")
        assertEquals("Locked while verified.", conveyFieldStateDescription(ConveyState.Blocked, labels))
        assertEquals("Checking the address", conveyFieldStateDescription(ConveyState.Yielding, labels))
        assertEquals("Address accepted", conveyFieldStateDescription(ConveyState.Settled, labels))
        assertEquals("Locked while verified.", conveyFieldStateDescription(ConveyState.Refused, labels))
        assertNull(conveyFieldStateDescription(ConveyState.Rest, labels))
        assertNull(conveyFieldStateDescription(ConveyState.Focused, labels))
    }

    @Test
    fun stateDescriptionFallbacksKeepAnUnlabelledFieldFromBeingSilent() {
        val none = ConveyLabels()
        assertEquals("locked", conveyFieldStateDescription(ConveyState.Blocked, none))
        assertEquals("refused", conveyFieldStateDescription(ConveyState.Refused, none))
        assertEquals("checking", conveyFieldStateDescription(ConveyState.Yielding, none))
        assertEquals("accepted", conveyFieldStateDescription(ConveyState.Settled, none))
    }
}
