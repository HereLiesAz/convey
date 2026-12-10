package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyExplorationTest {

    private data class Plan(val id: String, val priceScore: Float, val speedScore: Float)

    @Test
    fun tradeoffReranksLiveWhenAxisWeightsLean() {
        val cheap = Plan("cheap", priceScore = 1.0f, speedScore = 0.2f)
        val fast = Plan("fast", priceScore = 0.2f, speedScore = 1.0f)
        val axes = listOf(
            ConveyTradeoffAxis<Plan>("price", "Price") { it.priceScore },
            ConveyTradeoffAxis<Plan>("speed", "Speed") { it.speedScore },
        )
        val state = ConveyTradeoffState(axes)

        state.setWeight("speed", 3f)
        state.setWeight("price", 1f)
        val rankedFast = state.rank(listOf(cheap, fast))
        assertEquals("fast", rankedFast.first().item.id)
        assertEquals("speed", rankedFast.first().winningAxisId)

        state.setWeight("price", 3f)
        state.setWeight("speed", 0f)
        val rankedCheap = state.rank(listOf(cheap, fast))
        assertEquals("cheap", rankedCheap.first().item.id)
        assertEquals("price", rankedCheap.first().winningAxisId)
    }

    @Test
    fun deltaFormatsRelativeDifferencesCleanly() {
        assertEquals("-\$40", conveyDeltaText(candidate = 160f, baseline = 200f, prefix = "\$"))
        assertEquals("+12 min", conveyDeltaText(candidate = 42f, baseline = 30f, suffix = " min"))
        assertEquals("Same", conveyDeltaText(candidate = 100f, baseline = 100f, prefix = "\$"))
    }

    @Test
    fun shortlistConvergesToWinnerWithGhostReversal() {
        val state = ConveyShortlistState<String>()
        state.add(ConveyShortlistItem("a", "Option A", "a"))
        state.add(ConveyShortlistItem("b", "Option B", "b"))
        assertNull(state.winner)

        assertTrue(state.knockOut("a"))
        assertEquals("b", state.winner?.id)
        assertEquals(listOf("a"), state.ghostItems.map { it.id })

        assertTrue(state.restoreGhost("a"))
        assertNull(state.winner)
        assertEquals(2, state.activeItems.size)
    }

    @Test
    fun lensSpotlightsOneAttributeAndRecedesOthers() {
        val lens = ConveyLensState()
        assertFalse(lens.isHighlighted("Battery"))
        lens.toggle("Battery")
        assertTrue(lens.isHighlighted("Battery"))
        assertTrue(lens.isReceded("Weight"))
        lens.toggle("Battery")
        assertFalse(lens.isReceded("Weight"))
    }

    @Test
    fun horizonLinePartitionsAndExpandsInPlace() {
        val items = (1..12).toList()
        val state = ConveyHorizonLineState(initialCutoff = 5, step = 4)
        val (above1, below1) = conveyHorizonPartition(items, state.cutoff)
        assertEquals(5, above1.size)
        assertEquals(7, below1.size)

        state.expand()
        val (above2, below2) = conveyHorizonPartition(items, state.cutoff)
        assertEquals(9, above2.size)
        assertEquals(3, below2.size)
    }
}
