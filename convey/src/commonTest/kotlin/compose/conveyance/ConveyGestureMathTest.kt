package compose.conveyance

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyGestureMathTest {

    private val maxPx = 300f

    /** The old accumulation: shrinking deltas made small drags nearly stationary, then a clamp. */
    private fun displayedAfterFingerTravel(travel: Float, resistance: Float = 0.4f) =
        ConveySwipeMath.offsetFor(travel, resistance, maxPx)

    @Test
    fun thirtyOnePixelEventsShowTheSameOffsetAsOneThirtyPixelEvent() {
        var travel = 0f
        repeat(30) { travel = ConveySwipeMath.permit(SwipeDirection.Horizontal, travel + 1f) }

        assertEquals(displayedAfterFingerTravel(30f), displayedAfterFingerTravel(travel), "deltas must not compound")
    }

    @Test
    fun aDragWellShortOfThresholdDoesNotFire() {
        val shown = displayedAfterFingerTravel(30f)

        assertFalse(ConveySwipeMath.fires(shown, threshold = 0.5f, maxPx = maxPx))
        assertTrue(shown > 0f, "the element must follow the finger")
        assertTrue(shown < 30f, "resistance must show less than the finger's travel")
    }

    @Test
    fun aLongDragFires() {
        val shown = displayedAfterFingerTravel(800f)

        assertTrue(ConveySwipeMath.fires(shown, threshold = 0.5f, maxPx = maxPx))
    }

    @Test
    fun theOffsetNeverPassesMaxDragHoweverFarTheFingerGoes() {
        for (travel in listOf(100f, 1_000f, 100_000f, 1e9f)) {
            assertTrue(abs(displayedAfterFingerTravel(travel)) <= maxPx, "travel $travel")
            assertTrue(abs(displayedAfterFingerTravel(-travel)) <= maxPx, "travel -$travel")
        }
    }

    @Test
    fun offsetGrowsMonotonicallyWithTravelAndIsSymmetric() {
        var previous = 0f
        for (travel in 1..600 step 10) {
            val shown = displayedAfterFingerTravel(travel.toFloat())
            assertTrue(shown > previous, "offset must keep growing at travel $travel")
            assertEquals(-shown, displayedAfterFingerTravel(-travel.toFloat()))
            previous = shown
        }
    }

    @Test
    fun movingTheFingerBackMovesTheElementBack() {
        val out = displayedAfterFingerTravel(200f)
        val back = displayedAfterFingerTravel(120f)

        assertTrue(back < out, "reversing must retreat; the old accumulation kept growing")
    }

    @Test
    fun travelForIsTheInverseOfOffsetFor() {
        for (travel in listOf(-250f, -40f, 0f, 17f, 90f, 400f)) {
            val shown = ConveySwipeMath.offsetFor(travel, 0.4f, maxPx)
            assertEquals(travel, ConveySwipeMath.travelFor(shown, 0.4f, maxPx), 0.01f * (1f + abs(travel)))
        }
    }

    @Test
    fun travelForSurvivesAnOffsetAtOrPastTheAsymptote() {
        val atLimit = ConveySwipeMath.travelFor(maxPx, 0.4f, maxPx)
        val pastLimit = ConveySwipeMath.travelFor(maxPx * 1.2f, 0.4f, maxPx)

        assertTrue(atLimit.isFinite() && atLimit > 0f)
        assertEquals(atLimit, pastLimit)
    }

    @Test
    fun resistanceOfOneStartsOneToOneWithTheFinger() {
        val shown = ConveySwipeMath.offsetFor(1f, resistance = 1f, maxPx = maxPx)

        assertEquals(1f, shown, 0.01f)
    }

    @Test
    fun aSingleDirectionOnlyAllowsTravelThatWay() {
        assertEquals(0f, ConveySwipeMath.permit(SwipeDirection.Left, 25f))
        assertEquals(-25f, ConveySwipeMath.permit(SwipeDirection.Left, -25f))
        assertEquals(0f, ConveySwipeMath.permit(SwipeDirection.Up, 25f))
        assertEquals(25f, ConveySwipeMath.permit(SwipeDirection.Right, 25f))
        assertEquals(0f, ConveySwipeMath.permit(SwipeDirection.Down, -25f))
        assertEquals(-25f, ConveySwipeMath.permit(SwipeDirection.Horizontal, -25f))
        assertEquals(25f, ConveySwipeMath.permit(SwipeDirection.Vertical, 25f))
    }

    @Test
    fun theReportedDirectionIsConcreteAndMatchesTheAxis() {
        assertEquals(SwipeDirection.Left, ConveySwipeMath.directionOf(SwipeDirection.Horizontal, -5f))
        assertEquals(SwipeDirection.Right, ConveySwipeMath.directionOf(SwipeDirection.Horizontal, 5f))
        assertEquals(SwipeDirection.Up, ConveySwipeMath.directionOf(SwipeDirection.Vertical, -5f))
        assertEquals(SwipeDirection.Down, ConveySwipeMath.directionOf(SwipeDirection.Vertical, 5f))
        assertEquals(SwipeDirection.Down, ConveySwipeMath.directionOf(SwipeDirection.Down, 5f))
    }

    @Test
    fun verticalDirectionsMoveOnTheVerticalAxis() {
        assertTrue(ConveySwipeMath.isHorizontal(SwipeDirection.Horizontal))
        assertTrue(ConveySwipeMath.isHorizontal(SwipeDirection.Left))
        assertTrue(ConveySwipeMath.isHorizontal(SwipeDirection.Right))
        assertFalse(ConveySwipeMath.isHorizontal(SwipeDirection.Vertical))
        assertFalse(ConveySwipeMath.isHorizontal(SwipeDirection.Up))
        assertFalse(ConveySwipeMath.isHorizontal(SwipeDirection.Down))
    }

    @Test
    fun longPressFiresAtItsDurationNotAtDelayPlusDuration() {
        assertFalse(ConveyLongPressMath.fires(599, 600))
        assertTrue(ConveyLongPressMath.fires(600, 600))
    }

    @Test
    fun longPressArcAppearsAfterTheInitiationDelayAndNotOnATap() {
        assertFalse(ConveyLongPressMath.showsArc(60, initiationDelayMs = 120, durationMs = 600), "a tap must not flash the arc")
        assertTrue(ConveyLongPressMath.showsArc(120, 120, 600))
        assertFalse(ConveyLongPressMath.showsArc(600, 120, 600), "the arc is gone once the press completes")
    }

    @Test
    fun longPressProgressReachesAFullCircleAtTheDuration() {
        assertEquals(0f, ConveyLongPressMath.progress(0, 600))
        assertEquals(0.5f, ConveyLongPressMath.progress(300, 600))
        assertEquals(1f, ConveyLongPressMath.progress(600, 600))
        assertEquals(1f, ConveyLongPressMath.progress(900, 600), "progress never exceeds a full circle")
    }
}
