package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveySliderTest {
    private val range = 0f..100f
    private val pro = listOf(80f..100f)

    private fun resolve(raw: Float, prev: Float, locks: List<ClosedFloatingPointRange<Float>> = pro, step: Float = 0f) =
        conveySliderResolve(raw, prev, range, conveySliderNormalizeLocks(locks, range), step)

    // ── locks ──

    @Test
    fun normalizeClipsSortsAndMerges() {
        val out = conveySliderNormalizeLocks(listOf(60f..70f, -10f..5f, 65f..90f, 200f..300f, 95f..150f), range)
        assertEquals(listOf(0f..5f, 60f..90f, 95f..100f), out)
    }

    @Test
    fun normalizeMergesTouchingLocksAndDropsOutOfRangeOnes() {
        assertEquals(listOf(10f..40f), conveySliderNormalizeLocks(listOf(10f..20f, 20f..40f), range))
        assertEquals(emptyList(), conveySliderNormalizeLocks(listOf(150f..200f, -5f..-1f), range))
    }

    @Test
    fun freeMovementIsUntouched() {
        val r = resolve(55f, 40f)
        assertEquals(55f, r.value)
        assertNull(r.locked)
        assertEquals(0f, r.overshoot)
    }

    @Test
    fun reachingIntoALockStopsAtItsNearEdgeAndRefuses() {
        val r = resolve(93f, 70f)
        assertEquals(80f, r.value)
        assertEquals(80f..100f, r.locked)
        assertEquals(13f, r.overshoot)
    }

    @Test
    fun jumpingPastALockStopsAtItToo() {
        val locks = listOf(40f..50f)
        val r = resolve(70f, 10f, locks)
        assertEquals(40f, r.value)
        assertEquals(40f..50f, r.locked)
    }

    @Test
    fun comingFromTheOtherSideStopsAtTheFarEdge() {
        val locks = listOf(40f..50f)
        val r = resolve(20f, 90f, locks)
        assertEquals(50f, r.value)
        assertEquals(40f..50f, r.locked)
        assertEquals(-30f, r.overshoot)
    }

    @Test
    fun theEdgeItselfIsReachableWithoutRefusing() {
        val r = resolve(80f, 60f)
        assertEquals(80f, r.value)
        assertNull(r.locked)
    }

    @Test
    fun pushingFromTheEdgeRefusesAgain() {
        val r = resolve(85f, 80f)
        assertEquals(80f, r.value)
        assertEquals(80f..100f, r.locked)
    }

    @Test
    fun movingAwayFromALockIsFree() {
        val r = resolve(70f, 80f)
        assertEquals(70f, r.value)
        assertNull(r.locked)
    }

    @Test
    fun theFirstLockInTheWayWins() {
        val locks = listOf(30f..35f, 60f..70f)
        val r = resolve(90f, 10f, locks)
        assertEquals(30f, r.value)
        assertEquals(30f..35f, r.locked)
    }

    @Test
    fun aPreviousValueInsideALockIsMovedToTheNearerEdgeFirst() {
        val locks = listOf(40f..50f)
        val up = resolve(60f, 48f, locks)
        // nearer edge of 48 is 50, so moving up to 60 passes nothing and is free
        assertEquals(60f, up.value)
        assertNull(up.locked)
        val down = resolve(20f, 42f, locks)
        // nearer edge of 42 is 40, moving down is free
        assertEquals(20f, down.value)
        assertNull(down.locked)
    }

    @Test
    fun noLocksMeansNoRefusal() {
        val r = resolve(100f, 0f, emptyList())
        assertEquals(100f, r.value)
        assertNull(r.locked)
    }

    // ── clamp and snap ──

    @Test
    fun snapClampsToTheRange() {
        assertEquals(0f, conveySliderSnap(-5f, range, 0f))
        assertEquals(100f, conveySliderSnap(120f, range, 0f))
        assertEquals(37.5f, conveySliderSnap(37.5f, range, 0f))
    }

    @Test
    fun snapRoundsToTheNearestStepFromTheRangeStart() {
        assertEquals(40f, conveySliderSnap(37f, range, 10f))
        assertEquals(30f, conveySliderSnap(34f, range, 10f))
        assertEquals(100f, conveySliderSnap(99f, range, 10f))
        // steps count from the start of the range: 5, 10, 15, ...
        assertEquals(15f, conveySliderSnap(14f, 5f..25f, 5f))
    }

    @Test
    fun snapTreatsNaNAsTheStart() {
        assertEquals(0f, conveySliderSnap(Float.NaN, range, 0f))
    }

    @Test
    fun resolveSnapsBeforeItChecksLocks() {
        val r = resolve(79.6f, 50f, step = 10f)
        assertEquals(80f, r.value)
        assertNull(r.locked)
        val pushed = resolve(86f, 50f, step = 10f)
        assertEquals(80f, pushed.value)
        assertEquals(80f..100f, pushed.locked)
    }

    // ── geometry ──

    @Test
    fun fractionIsPositionInRange() {
        assertEquals(0.4f, conveySliderFraction(40f, range))
        assertEquals(0f, conveySliderFraction(-1f, range))
        assertEquals(1f, conveySliderFraction(101f, range))
        assertEquals(0.5f, conveySliderFraction(15f, 10f..20f))
        assertEquals(0f, conveySliderFraction(5f, 5f..5f))
    }

    @Test
    fun valueAtMapsTheThumbTravelOntoTheRange() {
        // 340 wide, thumb radius 15: centre travels 15..325
        assertEquals(0f, conveySliderValueAt(15f, 340f, 15f, range))
        assertEquals(100f, conveySliderValueAt(325f, 340f, 15f, range))
        assertEquals(50f, conveySliderValueAt(170f, 340f, 15f, range))
        assertEquals(0f, conveySliderValueAt(-20f, 340f, 15f, range))
        assertEquals(100f, conveySliderValueAt(999f, 340f, 15f, range))
    }

    @Test
    fun valueAtOnATrackTooNarrowForAThumbIsTheStart() {
        assertEquals(0f, conveySliderValueAt(5f, 20f, 15f, range))
    }

    // ── keys ──

    @Test
    fun keyDeltaIsTheStepOrAHundredthOfTheRange() {
        assertEquals(5f, conveySliderKeyDelta(5f, range, false))
        assertEquals(50f, conveySliderKeyDelta(5f, range, true))
        assertEquals(1f, conveySliderKeyDelta(0f, range, false))
        assertEquals(10f, conveySliderKeyDelta(0f, range, true))
        assertEquals(0.1f, conveySliderKeyDelta(0f, 0f..10f, false))
    }

    @Test
    fun arrowingIntoALockRefusesAtTheEdge() {
        val locks = conveySliderNormalizeLocks(pro, range)
        val r = conveySliderResolve(80f + 1f, 80f, range, locks, 0f)
        assertEquals(80f, r.value)
        assertEquals(80f..100f, r.locked)
        val end = conveySliderResolve(100f, 50f, range, locks, 0f)
        assertEquals(80f, end.value)
        assertEquals(80f..100f, end.locked)
    }

    // ── resistance ──

    @Test
    fun elasticIsAQuarterOfTheAskCappedAndSigned() {
        // 20 value units of 100 over 310 px = 62 px, a quarter is 15.5, capped at 8
        assertEquals(8f, conveySliderElasticPx(20f, range, 310f, 8f))
        assertEquals(-8f, conveySliderElasticPx(-20f, range, 310f, 8f))
        // 2 units = 6.2 px, a quarter is 1.55
        assertEquals(1.55f, conveySliderElasticPx(2f, range, 310f, 8f), 0.001f)
    }

    @Test
    fun noOvershootNoElastic() {
        assertEquals(0f, conveySliderElasticPx(0f, range, 310f, 8f))
        assertEquals(0f, conveySliderElasticPx(5f, 3f..3f, 310f, 8f))
        assertEquals(0f, conveySliderElasticPx(5f, range, 0f, 8f))
    }

    // ── states, words, tell ──

    @Test
    fun aBlockedSliderWithNoLocksIsBlockedAsAWhole() {
        assertTrue(conveySliderIsFullyBlocked(ConveyState.Blocked, emptyList()))
        assertFalse(conveySliderIsFullyBlocked(ConveyState.Blocked, listOf(80f..100f)))
        assertFalse(conveySliderIsFullyBlocked(ConveyState.Rest, emptyList()))
    }

    @Test
    fun stateDescriptionIsTheValueThenTheReason() {
        val labels = ConveyLabels(blocked = "Above 80 needs Pro")
        assertEquals("40 percent", conveySliderStateDescription("40 percent", ConveyState.Rest, labels))
        assertEquals("80 percent, Above 80 needs Pro", conveySliderStateDescription("80 percent", ConveyState.Blocked, labels))
        assertEquals("80 percent, Above 80 needs Pro", conveySliderStateDescription("80 percent", ConveyState.Refused, labels))
        assertEquals("40", conveySliderStateDescription("40", ConveyState.Blocked, ConveyLabels()))
    }

    @Test
    fun stepsAreTheStopsBetweenTheEnds() {
        assertEquals(0, conveySliderSteps(0f, range))
        assertEquals(9, conveySliderSteps(10f, range))
        assertEquals(99, conveySliderSteps(1f, range))
        assertEquals(0, conveySliderSteps(200f, range))
    }

    @Test
    fun theTellPlaysUntilPracticeHasTaughtIt() {
        assertTrue(conveySliderTellPlays(true, 0))
        assertTrue(conveySliderTellPlays(true, ConveySliderTellLimit - 1))
        assertFalse(conveySliderTellPlays(true, ConveySliderTellLimit))
        assertFalse(conveySliderTellPlays(false, 0))
    }

    // ── handle and title ──

    @Test
    fun theTitleStaysOnTheSideTheHandleIsNotOn() {
        assertFalse(conveySliderTitleAtMinEnd(0f))
        assertFalse(conveySliderTitleAtMinEnd(0.49f))
        assertTrue(conveySliderTitleAtMinEnd(0.5f))
        assertTrue(conveySliderTitleAtMinEnd(1f))
    }

    @Test
    fun theHandleCentreTravelsFromHalfADiameterInToHalfADiameterShort() {
        assertEquals(28f, conveySliderHandleCentre(0f, 240f, 56f))
        assertEquals(212f, conveySliderHandleCentre(1f, 240f, 56f))
        assertEquals(120f, conveySliderHandleCentre(0.5f, 240f, 56f))
        // An area shorter than the handle pins it at half a diameter.
        assertEquals(28f, conveySliderHandleCentre(1f, 40f, 56f))
    }

    @Test
    fun theTitleCentreSlidesBetweenTheEnds() {
        assertEquals(230f, conveySliderTitleCentre(0f, 20f, 240f))
        assertEquals(10f, conveySliderTitleCentre(1f, 20f, 240f))
        assertEquals(120f, conveySliderTitleCentre(0.5f, 20f, 240f))
        assertEquals(10f, conveySliderTitleCentre(5f, 20f, 240f))
    }

    @Test
    fun alongIsMeasuredFromTheMinimumEnd() {
        val at = androidx.compose.ui.geometry.Offset(30f, 40f)
        assertEquals(30f, conveySliderAlong(at, 200f, vertical = false, rtl = false))
        assertEquals(170f, conveySliderAlong(at, 200f, vertical = false, rtl = true))
        assertEquals(160f, conveySliderAlong(at, 200f, vertical = true, rtl = false))
    }

    @Test
    fun pressingOnTheHandleCentreAsksForItsOwnValue() {
        val fraction = conveySliderFraction(25f, range)
        val centre = conveySliderHandleCentre(fraction, 240f, 56f)
        assertEquals(25f, conveySliderValueAt(centre, 240f, 28f, range), 0.001f)
    }
}

class ConveySliderDefaultLabelTest {
    @Test
    fun anIntegerRangeReadsAsItAlwaysDid() {
        assertEquals("40", conveySliderDefaultLabel(40f, 0f..100f, 0f))
        assertEquals("0", conveySliderDefaultLabel(0.4f, 0f..100f, 0f))
        assertEquals("7", conveySliderDefaultLabel(7f, 0f..100f, 1f))
    }

    @Test
    fun aFractionalRangeKeepsItsDecimals() {
        assertEquals("0.40", conveySliderDefaultLabel(0.4f, 0f..1f, 0f))
        assertEquals("0.05", conveySliderDefaultLabel(0.05f, 0f..1f, 0f))
        assertEquals("1.00", conveySliderDefaultLabel(1f, 0f..1f, 0f))
        assertEquals("2.5", conveySliderDefaultLabel(2.5f, 0f..10f, 0f))
    }

    @Test
    fun theStepSetsTheDecimalsWhenThereIsOne() {
        assertEquals(1, conveySliderDecimals(0f..100f, 0.5f))
        assertEquals(2, conveySliderDecimals(0f..1f, 0.05f))
        assertEquals(0, conveySliderDecimals(0f..1f, 1f))
        assertEquals("12.5", conveySliderDefaultLabel(12.5f, 0f..100f, 0.5f))
    }

    @Test
    fun aNegativeValueKeepsItsSign() {
        assertEquals("-0.50", conveySliderDefaultLabel(-0.5f, -1f..1f, 0f))
        assertEquals("0.00", conveySliderDefaultLabel(-0.001f, -1f..1f, 0f))
    }
}
