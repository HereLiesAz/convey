package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConveySieveTest {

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

        assertIs<ConveySievePressResult.Activated<String>>(state.toggleOrEscort("open"))
        assertEquals(2, state.filteredItems.size)

        val first = state.toggleOrEscort("closed")
        assertIs<ConveySievePressResult.EscortedConflict<String>>(first)
        assertEquals(setOf("open"), first.conflicts)
        assertEquals(setOf("open"), state.activeKeys)

        val second = state.toggleOrEscort("closed")
        assertIs<ConveySievePressResult.Pivoted<String>>(second)
        assertEquals(setOf("closed"), state.activeKeys)
        assertEquals(setOf("open"), state.ghostDroppedKeys)
        assertEquals(1, state.filteredItems.size)

        state.restoreGhost("open")
        assertEquals(setOf("open"), state.activeKeys)
        assertTrue(state.ghostDroppedKeys.isEmpty())
    }

    /** Dropping only the facet that contradicts it directly left "c" facing two that rule it out together. */
    @Test
    fun aPivotNeverLandsOnNothing() {
        val state = ConveySieveState(
            listOf(setOf("a", "b", "d"), setOf("a", "c"), setOf("b", "c")),
            listOf("a", "b", "c", "d").map { name -> ConveyFacetSpec<Set<String>, String>(name, name) { name in it } },
        )
        listOf("a", "b", "d").forEach { state.toggleOrEscort(it) }
        state.toggleOrEscort("c")
        state.toggleOrEscort("c")
        assertEquals(setOf("c"), state.activeKeys)
        assertEquals(2, state.filteredItems.size)
        assertEquals(setOf("a", "b", "d"), state.ghostDroppedKeys)
    }
}
