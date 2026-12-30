package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyRailLogicTest {

    @Test
    fun rolesFollowTheCurrentStep() {
        assertEquals(RailRole.Done, railNodeRole(0, 2))
        assertEquals(RailRole.Done, railNodeRole(1, 2))
        assertEquals(RailRole.Current, railNodeRole(2, 2))
        assertEquals(RailRole.Upcoming, railNodeRole(3, 2))
    }

    @Test
    fun currentIsHeldToTheValidRange() {
        assertEquals(0, railClampCurrent(-3, 4))
        assertEquals(2, railClampCurrent(2, 4))
        assertEquals(3, railClampCurrent(99, 4))
        assertEquals(0, railClampCurrent(5, 1))
        assertFailsWith<IllegalArgumentException> { railClampCurrent(0, 0) }
    }

    @Test
    fun aLineIsFilledOnceItsEarlierStepIsDone() {
        assertTrue(railSegmentFilled(0, 1))
        assertFalse(railSegmentFilled(1, 1))
        assertFalse(railSegmentFilled(2, 1))
    }

    @Test
    fun doneNodesSettleTheCurrentOneIsSelectedLaterOnesRestOrLean() {
        val rest = ConveyState.Rest
        assertEquals(ConveyState.Settled, railNodeState(0, 2, false, rest, null))
        assertEquals(ConveyState.Selected, railNodeState(2, 2, false, rest, null))
        assertEquals(ConveyState.Rest, railNodeState(3, 2, false, rest, null))
        assertEquals(ConveyState.Blocked, railNodeState(3, 2, true, rest, null))
    }

    @Test
    fun theRailsOwnStateLandsOnTheCurrentNodeOnly() {
        assertEquals(ConveyState.Yielding, railNodeState(1, 1, false, ConveyState.Yielding, null))
        assertEquals(ConveyState.Refused, railNodeState(1, 1, false, ConveyState.Refused, null))
        assertEquals(ConveyState.Blocked, railNodeState(1, 1, false, ConveyState.Blocked, null))
        assertEquals(ConveyState.Selected, railNodeState(1, 1, false, ConveyState.Settled, null))
        assertEquals(ConveyState.Settled, railNodeState(0, 1, false, ConveyState.Yielding, null))
        assertEquals(ConveyState.Rest, railNodeState(2, 1, false, ConveyState.Yielding, null))
    }

    @Test
    fun aPressedBlockedNodeShakesWhateverElseItIs() {
        assertEquals(ConveyState.Refused, railNodeState(2, 0, true, ConveyState.Rest, 2))
        assertEquals(ConveyState.Blocked, railNodeState(2, 0, true, ConveyState.Rest, 3))
        assertEquals(ConveyState.Settled, railNodeState(0, 1, false, ConveyState.Rest, 3))
    }

    @Test
    fun theFirstBlockerIsTheNearestGateInTheWay() {
        val blocked = listOf(false, false, true, false, true)
        assertEquals(2, railFirstBlocker(blocked, current = 0, index = 2))
        assertEquals(2, railFirstBlocker(blocked, current = 0, index = 3))
        assertEquals(2, railFirstBlocker(blocked, current = 0, index = 4))
        assertEquals(4, railFirstBlocker(blocked, current = 2, index = 4))
        assertNull(railFirstBlocker(blocked, current = 0, index = 1))
        assertNull(railFirstBlocker(blocked, current = 3, index = 3))
    }

    @Test
    fun goingBackwardsIsNeverBlockedAndTheCurrentStepIsNotItsOwnBlocker() {
        val blocked = listOf(true, true, true)
        assertNull(railFirstBlocker(blocked, current = 2, index = 0))
        assertNull(railFirstBlocker(blocked, current = 1, index = 1))
    }

    @Test
    fun anIndexPastTheEndOfTheFlagsIsTreatedAsTheEnd() {
        assertEquals(1, railFirstBlocker(listOf(false, true), current = 0, index = 7))
        assertNull(railFirstBlocker(listOf(false, false), current = 0, index = 7))
    }

    @Test
    fun pressDecisions() {
        val blocked = listOf(false, false, true, false)
        assertEquals(RailPress.Ignore, railPressDecision(1, 1, blocked))
        assertEquals(RailPress.Select, railPressDecision(0, 1, blocked))
        assertEquals(RailPress.Select, railPressDecision(3, 1, listOf(false, false, false, false)))
        assertEquals(RailPress.Refuse(2), railPressDecision(2, 1, blocked))
        assertEquals(RailPress.Refuse(2), railPressDecision(3, 1, blocked))
        assertEquals(RailPress.Select, railPressDecision(3, 2, blocked))
    }

    @Test
    fun blockedReasonPrefersTheStepsOwnWords() {
        val labels = ConveyLabels(blocked = "Not yet")
        assertEquals("Needs a recipient", railBlockedReason(ConveyRailStep("Send", blockedLabel = "Needs a recipient"), labels))
        assertEquals("Not yet", railBlockedReason(ConveyRailStep("Send"), labels))
        assertNull(railBlockedReason(ConveyRailStep("Send"), ConveyLabels()))
        assertNull(railBlockedReason(ConveyRailStep("Send", blockedLabel = " "), ConveyLabels()))
    }

    @Test
    fun theSummaryNamesTheCurrentStep() {
        assertEquals("Step 2 of 4: Review", railSummary(1, listOf("Draft", "Review", "Send", "Done")))
        assertEquals("Step 4 of 4: Done", railSummary(10, listOf("Draft", "Review", "Send", "Done")))
    }

    @Test
    fun nodeDescriptionsSayWhereAStepStandsAndWhyItIsBlocked() {
        fun describe(index: Int, role: RailRole, state: ConveyState, blocked: Boolean = false, reason: String? = null, yielding: String? = null) =
            railNodeDescription(index, 4, listOf("Draft", "Review", "Send", "Done")[index], role, state, blocked, reason, yielding)

        assertEquals("Step 1 of 4, Draft, done", describe(0, RailRole.Done, ConveyState.Settled))
        assertEquals("Step 2 of 4, Review, current", describe(1, RailRole.Current, ConveyState.Selected))
        assertEquals("Step 4 of 4, Done, upcoming", describe(3, RailRole.Upcoming, ConveyState.Rest))
        assertEquals(
            "Step 3 of 4, Send, upcoming. Blocked: Needs a recipient",
            describe(2, RailRole.Upcoming, ConveyState.Blocked, blocked = true, reason = "Needs a recipient"),
        )
        assertEquals("Step 3 of 4, Send, upcoming. Blocked", describe(2, RailRole.Upcoming, ConveyState.Blocked, blocked = true))
        assertEquals(
            "Step 2 of 4, Review, current. Sending",
            describe(1, RailRole.Current, ConveyState.Yielding, yielding = "Sending"),
        )
        // A yielding label is only spoken for the current node while it is actually yielding.
        assertEquals("Step 2 of 4, Review, current", describe(1, RailRole.Current, ConveyState.Selected, yielding = "Sending"))
    }

    @Test
    fun linesShareWhatIsSpareButNeverGoUnderTheLeast() {
        assertEquals(50, railSegmentWidth(spare = 100, segments = 2, min = 20))
        assertEquals(20, railSegmentWidth(spare = 10, segments = 2, min = 20))
        assertEquals(20, railSegmentWidth(spare = -300, segments = 2, min = 20))
        assertEquals(0, railSegmentWidth(spare = 100, segments = 0, min = 20))
    }

    @Test
    fun theCurrentStepIsScrolledToTheMiddleAsFarAsTheEndsAllow() {
        assertEquals(0, railScrollTarget(start = 0, end = 80, viewport = 240, max = 500))
        assertEquals(220, railScrollTarget(start = 300, end = 380, viewport = 240, max = 500))
        assertEquals(500, railScrollTarget(start = 660, end = 740, viewport = 240, max = 500))
        assertEquals(0, railScrollTarget(start = 300, end = 380, viewport = 800, max = 0))
    }
}
