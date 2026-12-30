package compose.conveyance.foundation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConveySheetTest {

    private val box = Size(300f, 240f)

    @Test
    fun theRevealStartsAsAPoint() {
        assertEquals(0f, conveySheetRevealRadius(box, Offset(150f, 200f), 0f))
        assertEquals(0f, conveySheetRevealRadius(box, Offset(150f, 200f), -0.2f))
    }

    @Test
    fun theRevealEndsExactlyCoveringTheFarthestCorner() {
        val origin = Offset(150f, 201.6f)
        val farthest = sqrt(150f * 150f + 201.6f * 201.6f) // the top corners
        assertEquals(farthest, conveySheetRevealRadius(box, origin, 1f), 0.001f)
    }

    @Test
    fun theRevealGrowsMonotonicallyAndOvershootsPastCover() {
        val origin = Offset(0f, 0f)
        var last = -1f
        listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEach {
            val r = conveySheetRevealRadius(box, origin, it)
            assertTrue(r > last)
            last = r
        }
        assertTrue(conveySheetRevealRadius(box, origin, 1.05f) > conveySheetRevealRadius(box, origin, 1f))
    }

    @Test
    fun theCircleCoversTheSheetWhateverTheOrigin() {
        listOf(Offset(0f, 0f), Offset(300f, 240f), Offset(150f, 120f), Offset(-40f, 500f)).forEach { o ->
            val r = conveySheetRevealRadius(box, o, 1f)
            listOf(Offset(0f, 0f), Offset(300f, 0f), Offset(0f, 240f), Offset(300f, 240f)).forEach { corner ->
                assertTrue((corner - o).getDistance() <= r + 0.001f, "$o does not cover $corner")
            }
        }
    }

    private fun assertOffsetEquals(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.001f)
        assertEquals(expected.y, actual.y, 0.001f)
    }

    @Test
    fun theOriginIsAFractionOfTheSheetUnlessAnAnchorIsKnown() {
        val expected = Offset(150f, 201.6f)
        assertOffsetEquals(expected, conveySheetOriginPx(box, Offset(0.5f, 0.84f), null, null))
        // An anchor without the sheet's own position is not enough to place it.
        assertOffsetEquals(expected, conveySheetOriginPx(box, Offset(0.5f, 0.84f), Offset(10f, 10f), null))
        assertOffsetEquals(expected, conveySheetOriginPx(box, Offset(0.5f, 0.84f), null, Offset(10f, 10f)))
    }

    @Test
    fun anAnchorCentreIsMovedIntoTheSheetsOwnSpace() {
        assertEquals(
            Offset(70f, 180f),
            conveySheetOriginPx(box, Offset(0.5f, 0.84f), anchorCentre = Offset(120f, 230f), sheetTopLeft = Offset(50f, 50f)),
        )
    }

    @Test
    fun aSheetCannotBeLeftWhileBlockedOrWorking() {
        assertEquals(ConveySheetDismissAction.Refuse, conveySheetDismissAction(ConveyState.Blocked))
        assertEquals(ConveySheetDismissAction.Refuse, conveySheetDismissAction(ConveyState.Yielding))
        listOf(
            ConveyState.Rest, ConveyState.Pressed, ConveyState.Focused, ConveyState.Selected,
            ConveyState.Settled, ConveyState.Refused, ConveyState.Residue,
        ).forEach { assertEquals(ConveySheetDismissAction.Dismiss, conveySheetDismissAction(it), "$it") }
    }

    @Test
    fun theStateDescriptionSaysWhyAndOtherwiseOpen() {
        val labels = ConveyLabels(blocked = "Finish the note first", yielding = "Saving")
        assertEquals("Finish the note first", conveySheetStateDescription(ConveyState.Blocked, labels))
        assertEquals("Finish the note first", conveySheetStateDescription(ConveyState.Refused, labels))
        assertEquals("Saving", conveySheetStateDescription(ConveyState.Yielding, labels))
        assertEquals("open", conveySheetStateDescription(ConveyState.Rest, labels))
        assertEquals("cannot close yet", conveySheetStateDescription(ConveyState.Blocked, ConveyLabels()))
        assertEquals("working", conveySheetStateDescription(ConveyState.Yielding, ConveyLabels()))
    }

    @Test
    fun theResidueStandsWhereTheSheetWentAndClearOfItsControl() {
        val sheet = Size(400f, 400f)
        val undo = Size(100f, 40f)
        assertOffsetEquals(Offset(150f, 316f), conveySheetResiduePx(sheet, undo, Offset(0.5f, 0.84f), null, 8f))
        // Above the control it came from, and kept inside the sheet's place.
        assertOffsetEquals(Offset(300f, 292f), conveySheetResiduePx(sheet, undo, Offset(0.5f, 0.84f), Rect(340f, 340f, 400f, 400f), 8f))
        // No room above: below it.
        assertOffsetEquals(Offset(0f, 68f), conveySheetResiduePx(sheet, undo, Offset(0.5f, 0.84f), Rect(0f, 20f, 60f, 60f), 8f))
        // A place smaller than the words still yields a position.
        assertOffsetEquals(Offset.Zero, conveySheetResiduePx(Size(20f, 20f), undo, Offset(0.5f, 0.84f), null, 8f))
    }
}
