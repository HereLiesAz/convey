package compose.conveyance.foundation

import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyDensity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyDisclosureTest {

    @Test
    fun restAndOpenFollowTheExpandedFlag() {
        val closed = conveyDisclosurePhase(expanded = false, state = ConveyState.Rest)
        assertFalse(closed.roomOpen)
        assertFalse(closed.contentShown)
        val open = conveyDisclosurePhase(expanded = true, state = ConveyState.Rest)
        assertTrue(open.roomOpen)
        assertTrue(open.contentShown)
        assertFalse(open.loading)
        assertFalse(open.locked)
    }

    @Test
    fun yieldingMakesRoomAndLoadsButShowsNoContent() {
        listOf(false, true).forEach { expanded ->
            val p = conveyDisclosurePhase(expanded, ConveyState.Yielding)
            assertTrue(p.roomOpen)
            assertTrue(p.loading)
            assertFalse(p.contentShown)
            assertFalse(p.locked)
        }
    }

    @Test
    fun blockedAndRefusedAreLockedAndClosedWhateverExpandedSays() {
        listOf(ConveyState.Blocked, ConveyState.Refused).forEach { state ->
            listOf(false, true).forEach { expanded ->
                val p = conveyDisclosurePhase(expanded, state)
                assertTrue(p.locked, "$state")
                assertFalse(p.roomOpen, "$state")
                assertFalse(p.contentShown, "$state")
                assertFalse(p.loading, "$state")
            }
        }
    }

    @Test
    fun pressTogglesWhenTheActIsAcceptedRefusesWhenBlockedAndOtherwiseDoesNothing() {
        listOf(ConveyState.Rest, ConveyState.Focused, ConveyState.Selected, ConveyState.Pressed).forEach {
            assertEquals(ConveyDisclosureAction.Toggle, conveyDisclosurePress(it), "$it")
        }
        assertEquals(ConveyDisclosureAction.Refuse, conveyDisclosurePress(ConveyState.Blocked))
        listOf(ConveyState.Yielding, ConveyState.Settled, ConveyState.Refused, ConveyState.Residue).forEach {
            assertEquals(ConveyDisclosureAction.None, conveyDisclosurePress(it), "$it")
        }
    }

    @Test
    fun captionIsTheStatesOwnLabelAndNeverTheRestLabel() {
        val labels = ConveyLabels(rest = "Rest", blocked = "Needs Pro", yielding = "Loading rates", settled = "Opened")
        assertEquals("Needs Pro", conveyDisclosureCaption(ConveyState.Blocked, labels))
        assertEquals("Loading rates", conveyDisclosureCaption(ConveyState.Yielding, labels))
        assertEquals("Opened", conveyDisclosureCaption(ConveyState.Settled, labels))
        assertNull(conveyDisclosureCaption(ConveyState.Rest, labels))
        assertNull(conveyDisclosureCaption(ConveyState.Selected, labels))
        // Blocked without a reason prints nothing rather than the rest label.
        assertNull(conveyDisclosureCaption(ConveyState.Blocked, ConveyLabels(rest = "Rest")))
    }

    @Test
    fun refusedFallsBackToTheBlockedReason() {
        assertEquals("Needs Pro", conveyDisclosureCaption(ConveyState.Refused, ConveyLabels(blocked = "Needs Pro")))
        assertEquals("Not today", conveyDisclosureCaption(ConveyState.Refused, ConveyLabels(blocked = "Needs Pro", refused = "Not today")))
    }

    @Test
    fun stateDescriptionSaysWhyWhenBlockedOrRefusedAndOpenOrClosedOtherwise() {
        val labels = ConveyLabels(blocked = "Needs a Pro plan", yielding = "Loading")
        assertEquals("Needs a Pro plan", conveyDisclosureStateDescription(false, ConveyState.Blocked, labels))
        assertEquals("Needs a Pro plan", conveyDisclosureStateDescription(true, ConveyState.Refused, labels))
        assertEquals("Loading", conveyDisclosureStateDescription(false, ConveyState.Yielding, labels))
        assertEquals("expanded", conveyDisclosureStateDescription(true, ConveyState.Rest, labels))
        assertEquals("collapsed", conveyDisclosureStateDescription(false, ConveyState.Rest, labels))
        // No label given: still says something, never blank.
        assertEquals("locked", conveyDisclosureStateDescription(false, ConveyState.Blocked, ConveyLabels()))
        assertEquals("loading", conveyDisclosureStateDescription(false, ConveyState.Yielding, ConveyLabels()))
    }

    @Test
    fun headerIsNeverBelowTheTouchFloor() {
        ConveyDensity.entries.forEach {
            assertTrue(conveyDisclosureHeaderHeight(it) >= 48.dp, "$it")
        }
        assertEquals(56.dp, conveyDisclosureHeaderHeight(ConveyDensity.Comfortable))
        assertEquals(68.dp, conveyDisclosureHeaderHeight(ConveyDensity.Spacious))
    }

    @Test
    fun independentSectionsOpenAndCloseOnTheirOwn() {
        var open = emptySet<String>()
        open = conveyDisclosureToggle(open, "a", exclusive = false)
        open = conveyDisclosureToggle(open, "b", exclusive = false)
        assertEquals(setOf("a", "b"), open)
        open = conveyDisclosureToggle(open, "a", exclusive = false)
        assertEquals(setOf("b"), open)
    }

    @Test
    fun anAccordionKeepsOnlyTheLastOpened() {
        var open = emptySet<String>()
        open = conveyDisclosureToggle(open, "a", exclusive = true)
        open = conveyDisclosureToggle(open, "b", exclusive = true)
        assertEquals(setOf("b"), open)
        open = conveyDisclosureToggle(open, "b", exclusive = true)
        assertEquals(emptySet(), open)
    }

    // ── shared helpers ──────────────────────────────────────────────────────

    @Test
    fun aPressSqueezesOnlyWhatWouldAcceptIt() {
        assertEquals(ConveyState.Pressed, conveyPressedMotionState(ConveyState.Rest, pressed = true))
        assertEquals(ConveyState.Pressed, conveyPressedMotionState(ConveyState.Selected, pressed = true))
        assertEquals(ConveyState.Rest, conveyPressedMotionState(ConveyState.Rest, pressed = false))
        assertEquals(ConveyState.Blocked, conveyPressedMotionState(ConveyState.Blocked, pressed = true))
        assertEquals(ConveyState.Yielding, conveyPressedMotionState(ConveyState.Yielding, pressed = true))
    }

    @Test
    fun staggerStartsAtZeroEndsAtOneAndNeverArrivesOutOfOrder() {
        val count = 4
        (0 until count).forEach {
            assertEquals(0f, conveyStaggerProgress(0f, it, count), "start $it")
            assertEquals(1f, conveyStaggerProgress(1f, it, count), "end $it")
        }
        var p = 0f
        while (p <= 1f) {
            val values = (0 until count).map { conveyStaggerProgress(p, it, count) }
            assertEquals(values.sortedDescending(), values, "order at $p")
            p += 0.05f
        }
        // The last item has not started when the first is half way.
        assertEquals(0f, conveyStaggerProgress(0.2f, count - 1, count))
        assertTrue(conveyStaggerProgress(0.2f, 0, count) > 0f)
    }

    @Test
    fun staggerPassesSpringOvershootOnAndClampsUndershoot() {
        assertTrue(conveyStaggerProgress(1.05f, 0, 3) > 1f)
        assertTrue(conveyStaggerProgress(1.05f, 2, 3) > 1f)
        assertEquals(0f, conveyStaggerProgress(-0.1f, 0, 3))
        assertEquals(0f, conveyStaggerProgress(-0.1f, 2, 3))
    }

    @Test
    fun aSingleItemFollowsTheOverallProgress() {
        assertEquals(0.5f, conveyStaggerProgress(0.5f, 0, 1))
        assertEquals(0f, conveyStaggerProgress(-1f, 0, 1))
    }

    @Test
    fun reducedMotionSnapsEveryItemTogether() {
        // A snapped overall progress jumps 0 -> 1, so every item jumps with it.
        (0 until 5).forEach { assertEquals(1f, conveyStaggerProgress(1f, it, 5)) }
    }
}
