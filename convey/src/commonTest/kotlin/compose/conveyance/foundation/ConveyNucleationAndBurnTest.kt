package compose.conveyance.foundation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyNucleationAndBurnTest {

    @Test
    fun nucleationSweepsFromSeedAndObeysHysteresisOnExit() {
        val state = ConveyNucleationState<String>(meltThreshold = 0.65f)
        assertFalse(state.isActive)

        state.nucleate("Select", Offset(20f, 30f))
        assertEquals(ConveyNucleationPhase.Crystallizing, state.phase)
        assertTrue(state.isActive)

        state.finishCrystallizing()
        assertEquals(ConveyNucleationPhase.Solid, state.phase)

        // Partial melt below threshold snaps back cleanly (hysteresis).
        assertFalse(state.pullMelt(0.4f))
        assertEquals(ConveyNucleationPhase.Melting, state.phase)
        state.cancelMelt()
        assertEquals(ConveyNucleationPhase.Solid, state.phase)
        assertEquals("Select", state.mode)

        // Crossing meltThreshold exits cleanly.
        assertTrue(state.pullMelt(0.7f))
        assertEquals(ConveyNucleationPhase.Liquid, state.phase)
        assertNull(state.mode)

        // Radius reaches farthest corner at t = 1f.
        val r = conveyNucleationRadius(Offset(0f, 0f), Rect(0f, 0f, 30f, 40f), 1f)
        assertEquals(50f, r, 0.01f)
    }

    @Test
    fun burnCompostsColdUnderbrushWhilePreservingLivingItemsAndSupportsRestore() {
        val state = ConveyBurnState<String>(coldAfterMillis = 1000L)
        val items = listOf(
            ConveyBurnItem("live", "v1", "Active Draft", lastTouchedAtMillis = 9_500L),
            ConveyBurnItem("cold1", "v2", "Old Tab", lastTouchedAtMillis = 5_000L),
            ConveyBurnItem("cold2", "v3", "Stale Note", lastTouchedAtMillis = 2_000L),
        )

        val living = state.runBurn(items, nowMillis = 10_000L)
        assertEquals(listOf("live"), living.map { it.id })
        assertEquals(listOf("cold1", "cold2"), state.compostedItems.map { it.id })
        assertEquals("2 cold items composted. Press to restore", conveyBurnAnnouncement(state.compostedItems.size))

        val restoredOne = state.restore("cold1")
        assertEquals("cold1", restoredOne?.id)
        assertEquals(1, state.compostedItems.size)

        val restoredRest = state.restoreAll()
        assertEquals(listOf("cold2"), restoredRest.map { it.id })
        assertTrue(state.compostedItems.isEmpty())
    }
}
