package compose.conveyance.foundation

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyTugAndRecoilTest {

    @Test
    fun tugOffsetPullsDependentTowardSourceAndCapsDisplacement() {
        val dep = Offset(0f, 0f)
        val src = Offset(100f, 0f)

        assertEquals(Offset.Zero, conveyTugOffset(dep, src, tension = 0f, maxDisplacementPx = 16f))
        val half = conveyTugOffset(dep, src, tension = 0.5f, maxDisplacementPx = 16f)
        assertEquals(8f, half.x, 0.01f)
        assertEquals(0f, half.y, 0.01f)

        // Never exceeds 25% of distance between elements.
        val close = conveyTugOffset(Offset(0f, 0f), Offset(20f, 0f), tension = 1f, maxDisplacementPx = 16f)
        assertEquals(5f, close.x, 0.01f)
    }

    @Test
    fun tugAnnouncementNamesVisibleAndOffscreenDependents() {
        val vis = listOf(ConveyTugLink("d1", "p1", "Billing webhook"))
        val off = listOf(ConveyTugLink("d2", "p1", "Auth key"))
        assertEquals(
            "Affects 2 items (1 off screen): Billing webhook, Auth key",
            conveyTugAnnouncement(vis, off),
        )
    }

    @Test
    fun recoilTracksRecoveryAndFiresOnLatchedCompletion() {
        val state = ConveyRecoilState()
        assertEquals(ConveyRecoilPhase.Ready, state.phase)

        state.recoil(4000L)
        assertEquals(ConveyRecoilPhase.Recovering, state.phase)
        assertEquals(0f, state.progress, 0.001f)

        assertFalse(state.tick(2000L))
        assertEquals(0.5f, state.progress, 0.001f)

        state.latch()
        assertEquals(ConveyRecoilPhase.Latched, state.phase)
        assertTrue(conveyRecoilStateDescription(state.phase, state.remainingMillis).contains("queued"))

        assertTrue(state.tick(2000L))
        assertEquals(ConveyRecoilPhase.Ready, state.phase)
        assertEquals(1f, state.progress, 0.001f)
    }

    @Test
    fun unlatchingPreventsAutoFireOnRecovery() {
        val state = ConveyRecoilState()
        state.recoil(1000L)
        state.latch()
        state.unlatch()
        assertEquals(ConveyRecoilPhase.Recovering, state.phase)
        assertFalse(state.tick(1000L))
        assertEquals(ConveyRecoilPhase.Ready, state.phase)
    }
}
