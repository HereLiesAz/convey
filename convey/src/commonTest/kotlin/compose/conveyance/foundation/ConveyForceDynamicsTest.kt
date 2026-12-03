package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyForceDynamicsTest {

    private fun rigidAfter(seconds: Float, framesPerSecond: Int, force: Vec2): ConveyRigidBody {
        val body = ConveyRigidBody(Vec2.Zero, mass = 1f, damping = 0.92f)
        repeat((seconds * framesPerSecond).toInt()) { body.advance(1f / framesPerSecond, force) }
        return body
    }

    @Test
    fun rigidBodyReachesTheSameSpeedAtEveryRefreshRate() {
        val force = Vec2(900f, 0f)
        val speeds = listOf(30, 60, 120, 144).map { rigidAfter(2f, it, force).velocity.x }
        val reference = speeds.first()
        // The per-step damping this replaced differed by a factor of two to five across these rates.
        for (speed in speeds) assertEquals(reference, speed, reference * 0.01f)
    }

    @Test
    fun rigidBodyTravelsTheSameDistanceAtEveryRefreshRate() {
        val force = Vec2(900f, 0f)
        val distances = listOf(30, 60, 120, 144).map { rigidAfter(2f, it, force).position.x }
        val reference = distances.first()
        for (distance in distances) assertEquals(reference, distance, reference * 0.03f)
    }

    @Test
    fun terminalSpeedIsForceOverDragRate() {
        // damping 0.92 per 1/60 s is a drag rate of -60 ln 0.92 per second.
        val body = rigidAfter(6f, 240, Vec2(900f, 0f))
        val expected = 900f / (-60f * kotlin.math.ln(0.92f))
        assertEquals(expected, body.velocity.x, expected * 0.005f)
    }

    @Test
    fun rigidBodyRejectsMassesThatBreakTheMaths() {
        assertFailsWith<IllegalArgumentException> { ConveyRigidBody(Vec2.Zero, mass = 0f) }
        assertFailsWith<IllegalArgumentException> { ConveyRigidBody(Vec2.Zero, mass = -1f) }
        assertFailsWith<IllegalArgumentException> { ConveyRigidBody(Vec2.Zero, mass = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { ConveyRigidBody(Vec2.Zero, mass = Float.POSITIVE_INFINITY) }
    }

    @Test
    fun rigidBodyRejectsDampingOutsideZeroToOne() {
        assertFailsWith<IllegalArgumentException> { ConveyRigidBody(Vec2.Zero, damping = 1.5f) }
        assertFailsWith<IllegalArgumentException> { ConveyRigidBody(Vec2.Zero, damping = -0.1f) }
        assertFailsWith<IllegalArgumentException> { ConveyRigidBody(Vec2.Zero, damping = Float.NaN) }
    }

    @Test
    fun rigidBodyIgnoresStepsAndForcesThatWouldPoisonIt() {
        val body = ConveyRigidBody(Vec2(3f, 4f))
        body.advance(Float.NaN, Vec2(10f, 0f))
        body.advance(-1f, Vec2(10f, 0f))
        body.advance(0f, Vec2(10f, 0f))
        body.advance(1f / 60f, Vec2(Float.NaN, 0f))
        body.advance(1f / 60f, Vec2(Float.POSITIVE_INFINITY, 0f))
        assertEquals(Vec2(3f, 4f), body.position)
        assertEquals(Vec2.Zero, body.velocity)
    }

    @Test
    fun anOverlongStepIsShortenedToTheMaximum() {
        val long = ConveyRigidBody(Vec2.Zero).apply { advance(10f, Vec2(100f, 0f)) }
        val capped = ConveyRigidBody(Vec2.Zero).apply { advance(MAX_STEP_SECONDS, Vec2(100f, 0f)) }
        assertEquals(capped.position, long.position)
        assertEquals(capped.velocity, long.velocity)
    }

    @Test
    fun applyForceIsAdvanceWithTheArgumentsSwapped() {
        val a = ConveyRigidBody(Vec2.Zero).apply { applyForce(Vec2(5f, 2f), 0.01f) }
        val b = ConveyRigidBody(Vec2.Zero).apply { advance(0.01f, Vec2(5f, 2f)) }
        assertEquals(a.position, b.position)
    }

    @Test
    fun frictionlessBodyCoastsAtConstantSpeed() {
        val body = ConveyRigidBody(Vec2.Zero, damping = 1f)
        body.advance(0.01f, Vec2(100f, 0f))
        val speed = body.velocity.x
        repeat(100) { body.advance(0.01f) }
        assertEquals(speed, body.velocity.x, 1e-3f)
    }

    @Test
    fun simulationIsDeterministic() {
        fun run(): Pair<Vec2, Vec2> {
            val body = ConveyRigidBody(Vec2.Zero)
            repeat(500) { body.advance(1f / 144f, Vec2(300f, -50f)) }
            return body.position to body.velocity
        }
        assertEquals(run(), run())
    }

    @Test
    fun springRejectsStiffnessAndDampingThatBreakTheMaths() {
        assertFailsWith<IllegalArgumentException> { ConveySpringMassBody(stiffness = 0f) }
        assertFailsWith<IllegalArgumentException> { ConveySpringMassBody(stiffness = -5f) }
        assertFailsWith<IllegalArgumentException> { ConveySpringMassBody(stiffness = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { ConveySpringMassBody(dampingRatio = -0.1f) }
        assertFailsWith<IllegalArgumentException> { ConveySpringMassBody(dampingRatio = Float.NaN) }
    }

    @Test
    fun springSettlesAfterAnImpulse() {
        val spring = ConveySpringMassBody()
        spring.impulse(3f)
        assertFalse(spring.isAtRest())
        repeat(240 * 12) { spring.step(1f / 240f) }
        assertTrue(spring.isAtRest())
    }

    @Test
    fun underdampedSpringOvershootsAndCriticalOneDoesNot() {
        fun minDisplacement(ratio: Float): Float {
            val spring = ConveySpringMassBody(dampingRatio = ratio)
            spring.impulse(3f)
            var min = 0f
            repeat(240 * 3) {
                spring.step(1f / 240f)
                if (spring.displacement < min) min = spring.displacement
            }
            return min
        }
        assertTrue(minDisplacement(0.12f) < -0.05f)
        assertTrue(minDisplacement(1f) > -1e-3f)
    }

    @Test
    fun springIgnoresNonFiniteImpulsesAndSteps() {
        val spring = ConveySpringMassBody()
        spring.impulse(Float.NaN)
        spring.impulse(Float.POSITIVE_INFINITY)
        spring.step(Float.NaN)
        spring.step(-1f)
        assertEquals(0f, spring.displacement)
        assertTrue(spring.isAtRest())
    }

    @Test
    fun gaitRejectsNonPositiveParameters() {
        assertFailsWith<IllegalArgumentException> { ConveyGaitOscillator(strideHz = 0f) }
        assertFailsWith<IllegalArgumentException> { ConveyGaitOscillator(referenceSpeedPxPerSec = 0f) }
        assertFailsWith<IllegalArgumentException> { ConveyGaitOscillator(referenceSpeedPxPerSec = Float.NaN) }
    }

    @Test
    fun gaitStandsStillWhenTheSubjectDoes() {
        val gait = ConveyGaitOscillator()
        repeat(60) { gait.step(1f / 60f, 0f) }
        assertEquals(0f, gait.bobPx(0f))
        assertEquals(0f, gait.tiltDegrees(0f))
    }

    @Test
    fun gaitAmplitudeIsBoundedAndScalesWithSpeed() {
        val gait = ConveyGaitOscillator(referenceSpeedPxPerSec = 100f)
        var maxBob = 0f
        var maxHalfBob = 0f
        repeat(600) {
            gait.step(1f / 120f, 100f)
            maxBob = maxOf(maxBob, gait.bobPx(100f, amplitudePx = 4f))
            maxHalfBob = maxOf(maxHalfBob, gait.bobPx(50f, amplitudePx = 4f))
        }
        assertTrue(maxBob <= 4f + 1e-4f)
        assertTrue(maxBob > 3.5f)
        assertEquals(maxBob / 2f, maxHalfBob, 0.05f)
    }

    @Test
    fun gaitTreatsNaNSpeedAsStill() {
        val gait = ConveyGaitOscillator()
        gait.step(1f / 60f, Float.NaN)
        assertEquals(0f, gait.bobPx(Float.NaN))
        assertEquals(0f, gait.tiltDegrees(Float.NaN))
    }

    @Test
    fun attractionAndRepulsionAreMirrorImages() {
        val a = Vec2(0f, 0f)
        val b = Vec2(10f, 0f)
        val pull = ConveyForceDynamics.attraction(a, b, 5f)
        val push = ConveyForceDynamics.repulsion(a, b, 5f)
        assertEquals(5f, pull.x)
        assertEquals(0f, pull.y)
        assertEquals(-5f, push.x)
        assertEquals(0f, push.y, 0f)
        assertEquals(Vec2.Zero, ConveyForceDynamics.attraction(a, a, 5f))
    }

    @Test
    fun hasCollidedIsInclusiveOfTheRadius() {
        assertTrue(ConveyForceDynamics.hasCollided(Vec2.Zero, Vec2(10f, 0f), 10f))
        assertFalse(ConveyForceDynamics.hasCollided(Vec2.Zero, Vec2(10.1f, 0f), 10f))
    }
}
