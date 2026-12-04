package compose.conveyance.foundation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Scope
import com.hereliesaz.conveyance.SubjectId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ConveyShoal's pure rules: the lean, the Ghost's thickness, selection arithmetic and the Ghost's state. */
class ConveyShoalTest {

    private fun near(expected: Float, actual: Float, what: String) =
        assertTrue(abs(expected - actual) < 1e-3f, "$what: expected $expected, was $actual")

    @Test
    fun aSelectionOfOneDoesNotLean() {
        assertEquals(listOf(ConveyShoalLean(0f, 0f, 0f)), conveyShoalLean(listOf(Rect(0f, 0f, 100f, 40f))))
        assertEquals(emptyList(), conveyShoalLean(emptyList()))
    }

    @Test
    fun aColumnLeansTogetherByAFifthOfTheGapAtMostTenPx() {
        // Centres at y = 20 and y = 70: 25 px from the centroid each, a fifth is 5 px.
        val leans = conveyShoalLean(listOf(Rect(0f, 0f, 100f, 40f), Rect(0f, 50f, 100f, 90f)))
        near(5f, leans[0].dy, "top moves down")
        near(-5f, leans[1].dy, "bottom moves up")
        near(0f, leans[0].tilt, "no sideways lean, no tilt")
        val far = conveyShoalLean(listOf(Rect(0f, 0f, 100f, 40f), Rect(0f, 400f, 100f, 440f)))
        near(10f, far[0].dy, "capped at 10 px")
    }

    @Test
    fun aSidewaysLeanTiltsTowardTheMass() {
        val leans = conveyShoalLean(listOf(Rect(0f, 0f, 40f, 40f), Rect(200f, 0f, 240f, 40f)))
        near(10f, leans[0].dx, "left item moves right")
        near(1.5f, leans[0].tilt, "and tilts clockwise, top toward the mass")
        near(-1.5f, leans[1].tilt, "right item tilts the other way")
    }

    @Test
    fun theGhostIsFortyDpPlusFourPerFurtherItemCappedAtAHundred() {
        assertEquals(40.dp, conveyGhostThickness(1))
        assertEquals(48.dp, conveyGhostThickness(3))
        assertEquals(100.dp, conveyGhostThickness(16))
        assertEquals(100.dp, conveyGhostThickness(500))
        assertEquals(40.dp, conveyGhostThickness(0))
    }

    @Test
    fun selectionArithmeticKeepsTheShoalsOrder() {
        val order = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("a", "c"), conveyShoalToggle(order, setOf("c"), "a"))
        assertEquals(listOf("c"), conveyShoalToggle(order, setOf("a", "c"), "a"))
        assertEquals(listOf("a", "b", "c", "d"), conveyShoalExtend(order, setOf("a"), "b", "d"))
        assertEquals(listOf("b", "c", "d"), conveyShoalExtend(order, emptySet(), "d", "b"))
        assertEquals(listOf("c"), conveyShoalExtend(order, emptySet(), null, "c"))
        assertEquals("None selected", conveyShoalCountText(0))
        assertEquals("3 selected", conveyShoalCountText(3))
    }

    @Test
    fun aGhostHidesItsBatchUntilRestoredOrCommitted() {
        val committed = mutableListOf<List<String>>()
        val state = ConveyShoalState(onCommit = { committed += it })
        state.destroy(listOf("a", "b"))
        assertTrue(state.isHidden("a"))
        assertFalse(state.isHidden("c"))
        state.restore()
        assertNull(state.ghosted)
        assertFalse(state.isHidden("a"))
        state.destroy(listOf("b"))
        state.destroy(listOf("c"))
        assertEquals(listOf(listOf("b")), committed, "a second batch commits the first")
        state.commit()
        assertTrue(state.isHidden("b") && state.isHidden("c"), "committed items stay hidden until removed")
        state.forgetRemoved(listOf("a", "c"))
        assertFalse(state.isHidden("b"))
        assertTrue(state.isHidden("c"))
    }

    @Test
    fun aGhostForAnActTakesItsWindowAndRefusesAnIrreversibleOne() {
        val state = ConveyShoalState()
        val irreversible = Act.destroyIrreversibly("all.delete", SubjectId("selection"), ElementId("inbox"), scope = Scope.Collection)
        assertFailsWith<IllegalArgumentException> { state.destroyFor(irreversible, listOf("a")) }
        val reversible = Act.destroy(
            "all.delete", SubjectId("selection"), ElementId("inbox"), scope = Scope.Collection,
            inverse = Act.create("all.restore", SubjectId("selection"), ElementId("inbox")),
        )
        state.destroyFor(reversible, listOf("a"))
        assertEquals(listOf("a"), state.ghosted)
    }
}
