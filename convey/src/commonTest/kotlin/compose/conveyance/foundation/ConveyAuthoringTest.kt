package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyAuthoringTest {

    @Test
    fun strataPromotesOlderRevisionAndRestoresGhostNewer() {
        val state = ConveyStrataState(ConveyStratum("r1", "Initial", "Hello"))
        state.commitRevision(ConveyStratum("r2", "Expanded", "Hello world"))
        state.commitRevision(ConveyStratum("r3", "Final", "Hello brave world"))
        assertEquals("r3", state.current.id)

        state.promote(0)
        assertEquals("r1", state.current.id)
        assertEquals(listOf("r2", "r3"), state.ghostNewer.map { it.id })

        assertTrue(state.restoreGhostNewer())
        assertEquals("r3", state.current.id)
        assertTrue(state.ghostNewer.isEmpty())
    }

    @Test
    fun graftRelocatesBlockWithoutClipboardLoss() {
        val graft = ConveyGraftState<String>()
        val blocks = listOf("Intro", "Body", "Conclusion")
        graft.lift("b3", "Conclusion", originIndex = 2, value = "Conclusion")
        assertTrue(graft.isLifted)

        val reordered = graft.graftInto(blocks, targetIndex = 0)
        assertEquals(listOf("Conclusion", "Intro", "Body"), reordered)
        assertFalse(graft.isLifted)
    }

    @Test
    fun marginTogglesInPlaceAnnotationPerBlock() {
        val margin = ConveyMarginState()
        assertFalse(margin.isOpen("p1"))
        margin.toggle("p1")
        assertTrue(margin.isOpen("p1"))
        margin.closeAll()
        assertFalse(margin.isOpen("p1"))
    }

    @Test
    fun fidelityTogglesBetweenRawAndRendered() {
        val fidelity = ConveyFidelityState(initial = 1f)
        assertFalse(fidelity.isRaw)
        fidelity.toggle()
        assertTrue(fidelity.isRaw)
        fidelity.adjustTo(0.8f)
        assertFalse(fidelity.isRaw)
    }

    @Test
    fun scopeCompressesSurroundingBlocksIntoLandmarks() {
        val scope = ConveyScopeState()
        assertFalse(scope.isCompressed("b1"))
        scope.focus("b2")
        assertTrue(scope.isFocused("b2"))
        assertTrue(scope.isCompressed("b1"))
        assertTrue(scope.isCompressed("b3"))
        scope.clear()
        assertNull(scope.focusedBlockId)
        assertFalse(scope.isCompressed("b1"))
    }
}
