package compose.conveyance.foundation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConveySieveAndTideTest {

    private data class Issue(val id: String, val open: Boolean, val urgent: Boolean)

    private val items = listOf(
        Issue("1", open = true, urgent = true),
        Issue("2", open = true, urgent = false),
        Issue("3", open = false, urgent = false),
    )

    private val facets = listOf(
        ConveyFacetSpec<Issue, String>("open", "Open") { it.open },
        ConveyFacetSpec<Issue, String>("closed", "Closed") { !it.open },
        ConveyFacetSpec<Issue, String>("urgent", "Urgent") { it.urgent },
    )

    @Test
    fun sieveEscortsContradictionThenPivotsAtomicallyWithGhostReversal() {
        val state = ConveySieveState(items, facets)
        assertEquals(3, state.filteredItems.size)

        // Activate "open" -> 2 matching items.
        assertIs<ConveySievePressResult.Activated<String>>(state.toggleOrEscort("open"))
        assertEquals(2, state.filteredItems.size)

        // "closed" has 0 overlap with "open": first press escorts.
        val first = state.toggleOrEscort("closed")
        assertIs<ConveySievePressResult.EscortedConflict<String>>(first)
        assertEquals(setOf("open"), first.conflicts)
        assertEquals(setOf("open"), state.activeKeys)

        // Second press atomically pivots: drops "open" to Ghost and activates "closed".
        val second = state.toggleOrEscort("closed")
        assertIs<ConveySievePressResult.Pivoted<String>>(second)
        assertEquals(setOf("closed"), state.activeKeys)
        assertEquals(setOf("open"), state.ghostDroppedKeys)
        assertEquals(1, state.filteredItems.size)

        // Restoring the Ghost reverses the pivot cleanly.
        state.restoreGhost("open")
        assertEquals(setOf("open"), state.activeKeys)
        assertTrue(state.ghostDroppedKeys.isEmpty())
    }

    @Test
    fun tideMeniscusAndChromaHeatScaleMonotonically() {
        assertEquals(0.dp, conveyTideMeniscusDp(0))
        assertEquals(6.dp, conveyTideMeniscusDp(1))
        assertEquals(24.dp, conveyTideMeniscusDp(50))

        assertEquals(1f, conveyTideHeat(ageMillis = 5_000L, staleAfterMillis = 10_000L))
        val mid = conveyTideHeat(ageMillis = 20_000L, staleAfterMillis = 10_000L, floor = 0.25f)
        assertTrue(mid in 0.60f..0.65f)
        assertEquals(0.25f, conveyTideHeat(ageMillis = 60_000L, staleAfterMillis = 10_000L, floor = 0.25f))

        val vivid = Color(1f, 0f, 0f, 0.8f)
        val cooled = vivid.withConveyTideHeat(0.25f)
        // Alpha is never touched (`channels.opacity-transition`).
        assertEquals(0.8f, cooled.alpha)
        assertTrue(cooled.red < vivid.red)
    }
}
