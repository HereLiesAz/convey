package compose.conveyance.foundation

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyMasterDetailTest {

    @Test
    fun pleatCyclesDepthsAndEnforcesSingleFull() {
        val state = ConveyPleatState(singleFull = true)
        assertEquals(ConveyPleatDepth.Folded, state.depthOf("a"))
        assertEquals(ConveyPleatDepth.Peek, state.cycle("a"))
        assertEquals(ConveyPleatDepth.Full, state.cycle("a"))

        // Opening "b" to Full demotes "a" cleanly to Peek.
        state.setDepth("b", ConveyPleatDepth.Full)
        assertEquals(ConveyPleatDepth.Peek, state.depthOf("a"))
        assertEquals(ConveyPleatDepth.Full, state.depthOf("b"))

        assertEquals(ConveyPleatDepth.Folded, state.cycle("b"))
    }

    @Test
    fun benchHoldsUpToCapacityAndEvictsOldest() {
        val bench = ConveyBenchState<String>(capacity = 2)
        bench.place(ConveyBenchItem("1", "PR #1", "v1"))
        bench.place(ConveyBenchItem("2", "PR #2", "v2"))
        assertEquals(listOf("1", "2"), bench.items.map { it.id })

        bench.place(ConveyBenchItem("3", "PR #3", "v3"))
        assertEquals(listOf("2", "3"), bench.items.map { it.id })

        assertEquals("2", bench.release("2")?.id)
        assertFalse(bench.isOnBench("2"))
    }

    @Test
    fun threadGathersRelatedClusterAndRecedesUnrelated() {
        val links = listOf(
            ConveyThreadLink("m1", "m2", "reply"),
            ConveyThreadLink("m1", "m3", "blocks"),
        )
        val state = ConveyThreadState(links)
        assertEquals(ConveyThreadPosture.Neutral, state.postureOf("m1"))

        state.gather("m1")
        assertEquals(ConveyThreadPosture.Anchor, state.postureOf("m1"))
        assertEquals(ConveyThreadPosture.Related, state.postureOf("m2"))
        assertEquals(ConveyThreadPosture.Related, state.postureOf("m3"))
        assertEquals(ConveyThreadPosture.Receded, state.postureOf("m9"))

        state.release()
        assertEquals(ConveyThreadPosture.Neutral, state.postureOf("m9"))
    }

    @Test
    fun sweepTogglesBetweenTriageAndDeepPostures() {
        val sweep = ConveySweepState(initialPosture = ConveyPosture.Deep)
        assertEquals(16.dp, conveySweepRowPadding(sweep.posture))

        sweep.toggle()
        assertEquals(ConveyPosture.Triage, sweep.posture)
        assertEquals(6.dp, conveySweepRowPadding(sweep.posture))
        assertTrue(sweep.nucleation.isActive)

        sweep.toggle()
        assertEquals(ConveyPosture.Deep, sweep.posture)
        assertFalse(sweep.nucleation.isActive)
    }

    @Test
    fun returnPinOrdersByScrollFractionAndFlattensOnCompletion() {
        val state = ConveyReturnPinState()
        state.pin("b", "Draft B", 0.8f)
        state.pin("a", "Draft A", 0.2f)
        assertEquals(listOf("a", "b"), state.pins.map { it.id })

        assertTrue(state.flatten("a"))
        assertFalse(state.isPinned("a"))
        assertEquals(listOf("b"), state.pins.map { it.id })
    }
}
