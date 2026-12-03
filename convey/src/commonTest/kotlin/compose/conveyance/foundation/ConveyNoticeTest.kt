package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyNoticeTest {

    @Test
    fun restAndTheTransientInputStatesAreClosed() {
        listOf(ConveyState.Rest, ConveyState.Pressed, ConveyState.Focused, ConveyState.Selected)
            .forEach { assertEquals(ConveyNoticeLook.Closed, noticeLook(it, escalated = false), "$it") }
    }

    @Test
    fun everyOtherStateOpensTheSlot() {
        assertEquals(ConveyNoticeLook.Pending, noticeLook(ConveyState.Blocked, false))
        assertEquals(ConveyNoticeLook.Busy, noticeLook(ConveyState.Yielding, false))
        assertEquals(ConveyNoticeLook.Settled, noticeLook(ConveyState.Settled, false))
        assertEquals(ConveyNoticeLook.Refused, noticeLook(ConveyState.Refused, false))
        assertEquals(ConveyNoticeLook.Residue, noticeLook(ConveyState.Residue, false))
    }

    @Test
    fun onlyABlockedNoticeEscalates() {
        assertEquals(ConveyNoticeLook.Escalated, noticeLook(ConveyState.Blocked, escalated = true))
        // A stale escalated flag must not recolour a different state.
        assertEquals(ConveyNoticeLook.Settled, noticeLook(ConveyState.Settled, escalated = true))
        assertEquals(ConveyNoticeLook.Closed, noticeLook(ConveyState.Rest, escalated = true))
    }

    @Test
    fun escalationWaitsOnlyWhileBlockedAndOnlyWhenAsked() {
        assertEquals(5_000L, noticeEscalationDelay(ConveyState.Blocked, 5_000L))
        assertEquals(0L, noticeEscalationDelay(ConveyState.Blocked, 0L))
        assertNull(noticeEscalationDelay(ConveyState.Blocked, null))
        assertNull(noticeEscalationDelay(ConveyState.Blocked, -1L))
        assertNull(noticeEscalationDelay(ConveyState.Refused, 5_000L))
        assertNull(noticeEscalationDelay(ConveyState.Rest, 5_000L))
    }

    @Test
    fun theWordsFollowTheState() {
        val labels = ConveyLabels(
            rest = "Backup",
            blocked = "Backup is off",
            yielding = "Turning backup on",
            settled = "Backup is on",
            refused = "Backup could not start",
            residue = "Backup removed",
        )
        assertNull(noticeText(labels, ConveyState.Rest, false, null))
        assertEquals("Backup is off", noticeText(labels, ConveyState.Blocked, false, null))
        assertEquals("Turning backup on", noticeText(labels, ConveyState.Yielding, false, null))
        assertEquals("Backup is on", noticeText(labels, ConveyState.Settled, false, null))
        assertEquals("Backup could not start", noticeText(labels, ConveyState.Refused, false, null))
        assertEquals("Backup removed", noticeText(labels, ConveyState.Residue, false, null))
    }

    @Test
    fun anEscalatedNoticePrefersItsOwnWordsThenTheBlockedOnes() {
        val labels = ConveyLabels(blocked = "Backup is off")
        assertEquals("Off for days", noticeText(labels, ConveyState.Blocked, true, "Off for days"))
        assertEquals("Backup is off", noticeText(labels, ConveyState.Blocked, true, null))
    }

    @Test
    fun aMissingLabelFallsBackToRestAndNeverCrashes() {
        assertEquals("Backup", noticeText(ConveyLabels(rest = "Backup"), ConveyState.Settled, false, null))
        assertNull(noticeText(ConveyLabels(), ConveyState.Settled, false, null))
    }

    @Test
    fun onlyRefusedSettledAndBusyDriveTheMotionEngine() {
        assertEquals(ConveyState.Refused, noticeMotionState(ConveyNoticeLook.Refused))
        assertEquals(ConveyState.Settled, noticeMotionState(ConveyNoticeLook.Settled))
        assertEquals(ConveyState.Yielding, noticeMotionState(ConveyNoticeLook.Busy))
        listOf(ConveyNoticeLook.Closed, ConveyNoticeLook.Pending, ConveyNoticeLook.Escalated, ConveyNoticeLook.Residue)
            .forEach { assertEquals(ConveyState.Rest, noticeMotionState(it), "$it") }
    }

    @Test
    fun aRefusalAndAnIgnoredNoticeInterruptTheOthersWait() {
        assertTrue(noticeAssertive(ConveyNoticeLook.Refused))
        assertTrue(noticeAssertive(ConveyNoticeLook.Escalated))
        listOf(ConveyNoticeLook.Pending, ConveyNoticeLook.Busy, ConveyNoticeLook.Settled, ConveyNoticeLook.Residue)
            .forEach { assertFalse(noticeAssertive(it), "$it") }
    }

    @Test
    fun everyOpenLookHasAStateDescriptionAndClosedHasNone() {
        assertNull(noticeStateDescription(ConveyNoticeLook.Closed))
        val tokens = ConveyNoticeLook.entries.filter { it != ConveyNoticeLook.Closed }
            .map { noticeStateDescription(it) }
        assertTrue(tokens.all { !it.isNullOrBlank() })
        assertEquals(tokens.size, tokens.toSet().size, "tokens must be distinct")
    }

    @Test
    fun actionsAreOfferedOnlyWhereTheyMeanSomething() {
        assertEquals(ConveyNoticeAction.Undo, noticeAction(ConveyNoticeLook.Residue, hasPrimary = true, hasUndo = true))
        assertNull(noticeAction(ConveyNoticeLook.Residue, hasPrimary = true, hasUndo = false))
        listOf(ConveyNoticeLook.Pending, ConveyNoticeLook.Escalated, ConveyNoticeLook.Refused).forEach {
            assertEquals(ConveyNoticeAction.Primary, noticeAction(it, hasPrimary = true, hasUndo = true), "$it")
            assertNull(noticeAction(it, hasPrimary = false, hasUndo = true), "$it")
        }
        listOf(ConveyNoticeLook.Closed, ConveyNoticeLook.Busy, ConveyNoticeLook.Settled).forEach {
            assertNull(noticeAction(it, hasPrimary = true, hasUndo = true), "$it")
        }
    }

    @Test
    fun theDotAppearsOnlyAfterTheNoticeClosesAndOnlyIfItCanReopen() {
        assertTrue(noticeDotVisible(ConveyNoticeLook.Closed, hasReopen = true))
        assertFalse(noticeDotVisible(ConveyNoticeLook.Closed, hasReopen = false))
        assertFalse(noticeDotVisible(ConveyNoticeLook.Pending, hasReopen = true))
    }

    @Test
    fun theDotIsNamedByItsLabelAndCount() {
        assertEquals("Reopen notice", noticeDotDescription("Reopen notice", null))
        assertEquals("Reopen notice", noticeDotDescription("Reopen notice", "  "))
        assertEquals("Reopen notice, 1", noticeDotDescription("Reopen notice", "1"))
    }
}
