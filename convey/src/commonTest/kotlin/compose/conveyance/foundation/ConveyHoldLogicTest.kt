package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyHoldLogicTest {

    @Test
    fun progressRunsLinearlyFromZeroToOneAndIsHeldThere() {
        assertEquals(0f, holdProgress(-50, 1200))
        assertEquals(0f, holdProgress(0, 1200))
        assertEquals(0.5f, holdProgress(600, 1200))
        assertEquals(0.25f, holdProgress(300, 1200))
        assertEquals(1f, holdProgress(1200, 1200))
        assertEquals(1f, holdProgress(5000, 1200))
    }

    @Test
    fun aHoldTimeThatIsNotPositiveIsRejected() {
        assertFailsWith<IllegalArgumentException> { holdProgress(10, 0) }
        assertFailsWith<IllegalArgumentException> { ConveyHoldTimer(0) }
        assertFailsWith<IllegalArgumentException> { ConveyHoldTimer(-1) }
    }

    @Test
    fun aTimerThatWasNeverStartedIsIdle() {
        val timer = ConveyHoldTimer(1000)
        assertFalse(timer.isRunning)
        assertEquals(0f, timer.progress(500))
        assertEquals(ConveyHoldOutcome.Idle, timer.advance(500))
        assertEquals(ConveyHoldOutcome.Idle, timer.release(500))
    }

    @Test
    fun holdingReportsHoldingUntilTheTimeIsReachedThenCompletesExactlyOnce() {
        val timer = ConveyHoldTimer(1000)
        timer.start(10_000)
        assertTrue(timer.isRunning)
        assertEquals(ConveyHoldOutcome.Holding, timer.advance(10_400))
        assertEquals(0.4f, timer.progress(10_400))
        assertEquals(ConveyHoldOutcome.Holding, timer.advance(10_999))
        assertEquals(ConveyHoldOutcome.Completed, timer.advance(11_000))
        assertFalse(timer.isRunning)
        assertEquals(ConveyHoldOutcome.Idle, timer.advance(11_500))
        // The fill stays where the hold ended until the next one starts.
        assertEquals(1f, timer.progress(11_500))
    }

    @Test
    fun releasingEarlyCancelsExactlyOnce() {
        val timer = ConveyHoldTimer(1000)
        timer.start(0)
        assertEquals(ConveyHoldOutcome.Holding, timer.advance(300))
        assertEquals(ConveyHoldOutcome.Cancelled, timer.release(300))
        assertFalse(timer.isRunning)
        assertEquals(ConveyHoldOutcome.Idle, timer.release(301))
        assertEquals(ConveyHoldOutcome.Idle, timer.advance(2000))
    }

    @Test
    fun releasingAtOrAfterTheTimeCompletesEvenIfNoFrameSawIt() {
        val timer = ConveyHoldTimer(1000)
        timer.start(0)
        assertEquals(ConveyHoldOutcome.Completed, timer.release(1000))
        timer.start(5000)
        assertEquals(ConveyHoldOutcome.Cancelled, timer.release(5999))
    }

    @Test
    fun aTimerCanRunAgainAfterItEnded() {
        val timer = ConveyHoldTimer(500)
        timer.start(0)
        assertEquals(ConveyHoldOutcome.Cancelled, timer.release(100))
        timer.start(1000)
        assertTrue(timer.isRunning)
        assertEquals(0f, timer.progress(1000))
        assertEquals(ConveyHoldOutcome.Completed, timer.advance(1500))
    }

    @Test
    fun onlyActingStatesBeginAHoldBlockedRefusesTheRestAreIgnored() {
        assertEquals(HoldPress.Begin, holdPressDecision(ConveyState.Rest))
        assertEquals(HoldPress.Begin, holdPressDecision(ConveyState.Focused))
        assertEquals(HoldPress.Begin, holdPressDecision(ConveyState.Selected))
        assertEquals(HoldPress.Refuse, holdPressDecision(ConveyState.Blocked))
        assertEquals(HoldPress.Ignore, holdPressDecision(ConveyState.Yielding))
        assertEquals(HoldPress.Ignore, holdPressDecision(ConveyState.Settled))
        assertEquals(HoldPress.Ignore, holdPressDecision(ConveyState.Refused))
        assertEquals(HoldPress.Ignore, holdPressDecision(ConveyState.Residue))
    }

    @Test
    fun faceLabelsFallBackToSensibleDefaults() {
        val none = ConveyLabels()
        assertEquals("Hold to confirm", holdFaceLabel(ConveyState.Rest, none))
        assertEquals("Done", holdFaceLabel(ConveyState.Settled, none))
        assertEquals("Hold to confirm", holdFaceLabel(ConveyState.Blocked, none))
        val labels = ConveyLabels(rest = "Hold to delete", blocked = "Pick something first", settled = "Deleted", refused = "Not allowed")
        assertEquals("Hold to delete", holdFaceLabel(ConveyState.Rest, labels))
        assertEquals("Hold to delete", holdFaceLabel(ConveyState.Pressed, labels))
        assertEquals("Pick something first", holdFaceLabel(ConveyState.Blocked, labels))
        assertEquals("Not allowed", holdFaceLabel(ConveyState.Refused, labels))
        assertEquals("Deleted", holdFaceLabel(ConveyState.Settled, labels))
    }

    @Test
    fun actionNameUndoAndStatus() {
        assertEquals("Hold to confirm", holdActionName(ConveyLabels()))
        assertEquals("Hold to delete", holdActionName(ConveyLabels(rest = "Hold to delete")))
        assertEquals("Done. Undo", holdUndoLabel(ConveyLabels()))
        assertEquals("Deleted. Undo", holdUndoLabel(ConveyLabels(residue = "Deleted. Undo")))

        val labels = ConveyLabels(blocked = "Pick something first", refused = "Not allowed", yielding = "Deleting", settled = "Deleted")
        assertNull(holdStatus(ConveyState.Rest, labels))
        assertNull(holdStatus(ConveyState.Pressed, labels))
        assertEquals("Pick something first", holdStatus(ConveyState.Blocked, labels))
        assertEquals("Not allowed", holdStatus(ConveyState.Refused, labels))
        assertEquals("Pick something first", holdStatus(ConveyState.Refused, ConveyLabels(blocked = "Pick something first")))
        assertEquals("Deleting", holdStatus(ConveyState.Yielding, labels))
        assertEquals("Deleted", holdStatus(ConveyState.Settled, labels))
        assertEquals("Done", holdStatus(ConveyState.Settled, ConveyLabels()))
        assertNull(holdStatus(ConveyState.Blocked, ConveyLabels()))
    }
}
