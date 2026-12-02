package compose.conveyance

import compose.conveyance.foundation.Vec2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveySvoSimulationTest {

    private val contact = ConveyVerbEventTimeline(
        approaches = true, contactAtEnd = true, continuousNoContact = false, possessionTransfer = false,
    )
    private val locomotion = ConveyVerbEventTimeline(
        approaches = true, contactAtEnd = false, continuousNoContact = true, possessionTransfer = false,
    )
    private val still = ConveyVerbEventTimeline(
        approaches = false, contactAtEnd = false, continuousNoContact = false, possessionTransfer = false,
    )

    private fun sim(
        timeline: ConveyVerbEventTimeline = contact,
        distance: Float = 300f,
        radius: Float = 60f,
        animate: Boolean = true,
        mass: Boolean = false,
    ) = ConveySvoSimulation(timeline, Vec2(distance, 0f), radius, animate, mass)

    /** Runs [seconds] of real time as frames of length 1/[hz]. */
    private fun ConveySvoSimulation.run(seconds: Float, hz: Int) {
        repeat((seconds * hz).toInt()) { advance(1f / hz) }
    }

    @Test
    fun aVerbWithNoSpatialComponentStartsSettledAndNeverMoves() {
        val s = sim(timeline = still)
        assertTrue(s.isSettled)
        s.run(2f, 60)
        assertEquals(Vec2.Zero, s.subjectOffset)
        assertNull(s.arrivalSeconds)
    }

    @Test
    fun anUnreachableOrNonFiniteObjectSettlesInsteadOfLooping() {
        assertTrue(ConveySvoSimulation(contact, Vec2(Float.NaN, 0f), 60f, true, false).isSettled)
        assertTrue(ConveySvoSimulation(contact, Vec2(Float.POSITIVE_INFINITY, 0f), 60f, true, false).isSettled)
    }

    @Test
    fun theEventAlwaysEndsSettledBackAtHome() {
        for (timeline in listOf(contact, locomotion)) {
            val s = sim(timeline = timeline)
            s.run(30f, 60)
            assertTrue(s.isSettled, "$timeline")
            assertEquals(Vec2.Zero, s.subjectOffset)
            assertEquals(0f, s.squash, 1e-2f)
            assertTrue(s.elapsedSeconds < 12f, "took ${s.elapsedSeconds}s")
        }
    }

    @Test
    fun aSettledSimulationIgnoresFurtherTime() {
        val s = sim()
        s.run(30f, 60)
        val elapsed = s.elapsedSeconds
        s.run(5f, 60)
        assertEquals(elapsed, s.elapsedSeconds)
    }

    @Test
    fun contactVerbReachesTheObjectInReasonableTime() {
        val s = sim(distance = 320f, radius = 60f)
        s.run(10f, 60)
        val arrival = assertNotNull(s.arrivalSeconds)
        assertTrue(arrival in 1f..3.5f, "arrival at ${arrival}s")
    }

    @Test
    fun timeToContactDoesNotDependOnRefreshRate() {
        val arrivals = listOf(30, 60, 120, 144).map { hz ->
            val s = sim(distance = 320f, radius = 60f)
            s.run(10f, hz)
            assertNotNull(s.arrivalSeconds)
        }
        val reference = arrivals.first()
        for (arrival in arrivals) assertEquals(reference, arrival, 0.02f)
    }

    @Test
    fun positionAtAGivenTimeDoesNotDependOnRefreshRate() {
        val positions = listOf(30, 60, 120, 144).map { hz ->
            val s = sim(distance = 400f, radius = 20f)
            s.run(1f, hz)
            s.subjectOffset.x
        }
        val reference = positions.first()
        for (x in positions) assertEquals(reference, x, 1.5f)
    }

    @Test
    fun impactSquashDoesNotDependOnRefreshRate() {
        val peaks = listOf(30, 60, 120, 144).map { hz ->
            val s = sim(distance = 320f, radius = 60f)
            var peak = 0f
            repeat(6 * hz) {
                s.advance(1f / hz)
                peak = maxOf(peak, kotlin.math.abs(s.squash))
            }
            peak
        }
        assertTrue(peaks.first() > 0.05f, "peak ${peaks.first()}")
        for (peak in peaks) assertEquals(peaks.first(), peak, peaks.first() * 0.1f)
    }

    @Test
    fun theSubjectStopsAtTheContactRadiusNotInsideTheObject() {
        val s = sim(distance = 300f, radius = 60f)
        while (s.arrivalSeconds == null) s.advance(1f / 60f)
        val gap = (Vec2(300f, 0f) - s.subjectOffset).length
        assertTrue(gap <= 60f && gap > 55f, "gap $gap")
    }

    @Test
    fun aNoContactVerbStopsShortAndNeverSquashesTheObject() {
        val s = sim(timeline = locomotion, distance = 300f, radius = 60f)
        var peak = 0f
        while (!s.isSettled) {
            s.advance(1f / 60f)
            peak = maxOf(peak, kotlin.math.abs(s.squash))
        }
        assertEquals(0f, peak)
    }

    @Test
    fun aNoContactVerbDoesNotCreepAfterArriving() {
        val s = sim(timeline = locomotion, distance = 300f, radius = 60f)
        while (s.phase == ConveySvoPhase.Approach) s.advance(1f / 240f)
        val arrivedAt = s.subjectOffset
        assertTrue(arrivedAt.x < 300f - 60f, "stops before touching: $arrivedAt")
        // Hold lasts at least a third of a second; the subject must not drift during it.
        repeat(40) { s.advance(1f / 240f) }
        assertEquals(ConveySvoPhase.Hold, s.phase)
        assertEquals(arrivedAt, s.subjectOffset)
    }

    @Test
    fun anObjectAlreadyWithinReachIsReachedImmediately() {
        val s = sim(distance = 30f, radius = 60f)
        s.advance(0.05f)
        assertEquals(ConveySvoPhase.Hold, s.phase)
        assertNotNull(s.arrivalSeconds)
        assertEquals(0f, s.arrivalSeconds!!, 0.02f)
    }

    @Test
    fun anObjectOnAnotherLineIsApproachedAlongTheStraightLine() {
        val s = ConveySvoSimulation(contact, Vec2(200f, 120f), 60f, true, false)
        while (s.arrivalSeconds == null) {
            s.advance(1f / 60f)
            val p = s.subjectOffset
            // The path stays on the line from origin to object.
            assertEquals(p.x * 120f / 200f, p.y, 1f)
        }
    }

    @Test
    fun aMassObjectWobblesLongerThanACountObject() {
        fun contactToSettled(mass: Boolean): Float {
            val s = sim(mass = mass)
            s.run(30f, 120)
            return s.elapsedSeconds - assertNotNull(s.arrivalSeconds)
        }
        assertTrue(contactToSettled(mass = true) > contactToSettled(mass = false) + 0.5f)
    }

    @Test
    fun anInanimateSubjectHasNoGait() {
        val s = sim(animate = false)
        repeat(60) {
            s.advance(1f / 60f)
            assertEquals(0f, s.bob)
            assertEquals(0f, s.tiltDegrees)
        }
    }

    @Test
    fun anAnimateSubjectBobsWhileItTravels() {
        val s = sim(animate = true, distance = 600f)
        var maxBob = 0f
        repeat(120) {
            s.advance(1f / 60f)
            maxBob = maxOf(maxBob, s.bob)
        }
        assertTrue(maxBob > 0.5f, "bob $maxBob")
    }

    @Test
    fun nonPositiveAndNaNStepsDoNothing() {
        val s = sim()
        s.advance(0f)
        s.advance(-1f)
        s.advance(Float.NaN)
        assertEquals(0f, s.elapsedSeconds)
        assertEquals(Vec2.Zero, s.subjectOffset)
    }

    @Test
    fun aStalledFrameIsNotReplayedAsMotion() {
        val s = sim(distance = 5000f, radius = 10f)
        s.advance(60f)
        assertTrue(s.elapsedSeconds <= ConveySvoSimulation.MAX_FRAME_SECONDS + ConveySvoSimulation.STEP_SECONDS)
    }
}

class ConveySvoGeometryTest {

    @Test
    fun theOffsetIsBetweenCentresNotLeftEdges() {
        val g = ConveySvoGeometry.of(0f, 0f, 40f, 20f, 200f, 0f, 60f, 20f)
        assertEquals(Vec2(210f, 0f), g.objectOffset)
        assertEquals(50f, g.contactRadius)
    }

    @Test
    fun aWordOnALaterLineIsBelowAsWellAsAhead() {
        val g = ConveySvoGeometry.of(10f, 0f, 40f, 20f, 0f, 30f, 40f, 20f)
        assertEquals(Vec2(-10f, 30f), g.objectOffset)
    }

    @Test
    fun aTinyWordStillGetsAMinimumContactRadius() {
        assertEquals(ConveySvoGeometry.MIN_CONTACT_RADIUS, ConveySvoGeometry.of(0f, 0f, 4f, 10f, 50f, 0f, 4f, 10f).contactRadius)
    }

    @Test
    fun theSubjectStopsWithItsEdgeAgainstTheObjectsEdge() {
        // Same line: contact at the combined half widths leaves no overlap and no gap.
        val g = ConveySvoGeometry.of(0f, 0f, 40f, 20f, 200f, 0f, 60f, 20f)
        val s = ConveySvoSimulation(
            ConveyVerbEventTimeline(true, true, false, false), g.objectOffset, g.contactRadius, true, false,
        )
        while (s.arrivalSeconds == null) s.advance(1f / 60f)
        val subjectRight = 0f + 40f + s.subjectOffset.x
        assertEquals(200f, subjectRight, 3f)
    }
}
