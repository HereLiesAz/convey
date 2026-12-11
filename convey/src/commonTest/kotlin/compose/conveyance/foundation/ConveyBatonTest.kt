package compose.conveyance.foundation

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyBatonTest {

    @Test
    fun fastWorkCompletingInPlaceCreatesNoDockedBaton() {
        val state = ConveyBatonState(handoffAfterMillis = 1200L)
        state.start(id = "exp-1", label = "Export PDF", originKey = "export.btn")
        assertEquals(ConveyBatonPhase.InPlace, state.item("exp-1")?.phase)
        assertTrue(state.dockedItems.isEmpty())

        state.complete("exp-1", detail = "PDF ready")
        assertNull(state.item("exp-1"))
        assertTrue(state.dockedItems.isEmpty())
    }

    @Test
    fun handedOffWorkBecomesDockedSubjectThroughDoneAndDismiss() {
        val state = ConveyBatonState()
        state.start(id = "exp-2", label = "Export PDF", originKey = "export.btn")
        state.handoff("exp-2")
        assertEquals(ConveyBatonPhase.HandingOff, state.item("exp-2")?.phase)
        assertFalse(state.item("exp-2")!!.isDocked)

        state.finishHandoff("exp-2")
        assertEquals(ConveyBatonPhase.Running, state.item("exp-2")?.phase)
        assertTrue(state.item("exp-2")!!.isDocked)

        state.progress("exp-2", 0.6f)
        assertEquals(0.6f, state.item("exp-2")?.progress)
        assertEquals("Export PDF running 60 percent", conveyBatonAnnouncement(state.item("exp-2")!!))

        state.complete("exp-2", detail = "report.pdf")
        assertEquals(ConveyBatonPhase.Done, state.item("exp-2")?.phase)
        assertEquals("Export PDF finished: report.pdf. Press to open", conveyBatonAnnouncement(state.item("exp-2")!!))

        state.dismiss("exp-2")
        assertNull(state.item("exp-2"))
    }

    @Test
    fun failureHoldsReasonInPlace() {
        val state = ConveyBatonState()
        state.start(id = "sync-1", label = "Sync", originKey = "sync.btn")
        state.handoff("sync-1")
        state.finishHandoff("sync-1")
        state.fail("sync-1", reason = "Server unreachable")

        val item = state.item("sync-1")!!
        assertEquals(ConveyBatonPhase.Failed, item.phase)
        assertEquals("Server unreachable", item.detail)
        assertEquals("Sync failed: Server unreachable. Press to retry", conveyBatonAnnouncement(item))
    }

    @Test
    fun interpolatedRectTracksOriginToDock() {
        val origin = Rect(10f, 20f, 110f, 60f)
        val dock = Rect(210f, 220f, 310f, 260f)

        assertEquals(origin, conveyBatonInterpolatedRect(origin, dock, 0f))
        assertEquals(dock, conveyBatonInterpolatedRect(origin, dock, 1f))
        assertEquals(Rect(110f, 120f, 210f, 160f), conveyBatonInterpolatedRect(origin, dock, 0.5f))
    }

    @Test
    fun blankInputsAreRefused() {
        val state = ConveyBatonState()
        assertFailsWith<IllegalArgumentException> { state.start("", "Export", "origin") }
        assertFailsWith<IllegalArgumentException> { state.start("id", "  ", "origin") }
        assertFailsWith<IllegalArgumentException> { state.start("id", "Export", "") }
        assertFailsWith<IllegalArgumentException> { ConveyBatonState(handoffAfterMillis = -1L) }
    }
}
