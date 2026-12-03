package compose.conveyance.tokens

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConveySpringMathTest {

    /** Last time, in ms, a unit-mass spring released from x=1 is farther than [tol] from rest, by direct integration. */
    private fun simulatedSettleMillis(stiffness: Double, zeta: Double, tol: Double): Double {
        val c = 2.0 * zeta * sqrt(stiffness)
        val dt = 0.0001
        var x = 1.0
        var v = 0.0
        var t = 0.0
        var last = 0.0
        while (t < 30.0) {
            v += (-stiffness * x - c * v) * dt
            x += v * dt
            t += dt
            if (abs(x) > tol) last = t
        }
        return last * 1000.0
    }

    private val grid = listOf(
        200f to 0.88f, 380f to 0.8f, 600f to 0.72f, 280f to 0.78f, 1500f to 0.5f,
        380f to 1.0f, 380f to 1.3f, 200f to 2.0f, 1500f to 1.0f, 50f to 0.9f,
    )

    @Test
    fun theEstimateIsNeverEarlierThanTheSpringActuallySettles() {
        for ((k, zeta) in grid) {
            val simulated = simulatedSettleMillis(k.toDouble(), zeta.toDouble(), 0.01)
            val estimate = springSettleMillis(k, zeta)
            assertTrue(estimate >= simulated - 1.0, "k=$k zeta=$zeta: estimate $estimate ms is before the real settle at $simulated ms")
        }
    }

    @Test
    fun anUnderdampedEstimateIsWithinHalfAPeriodOfTheRealSettleTime() {
        for ((k, zeta) in grid.filter { it.second < 1f }) {
            val simulated = simulatedSettleMillis(k.toDouble(), zeta.toDouble(), 0.01)
            val estimate = springSettleMillis(k, zeta)
            val halfPeriodMs = 1000.0 * PI / (sqrt(k.toDouble()) * sqrt(1.0 - zeta * zeta))
            assertTrue(estimate - simulated <= halfPeriodMs + 2.0, "k=$k zeta=$zeta: $estimate vs $simulated, half period $halfPeriodMs")
        }
    }

    @Test
    fun aCriticallyDampedOrOverdampedEstimateMatchesTheRealSettleTime() {
        for ((k, zeta) in grid.filter { it.second >= 1f }) {
            val simulated = simulatedSettleMillis(k.toDouble(), zeta.toDouble(), 0.01)
            val estimate = springSettleMillis(k, zeta)
            assertTrue(abs(estimate - simulated) <= 0.02 * simulated + 2.0, "k=$k zeta=$zeta: $estimate vs $simulated")
        }
    }

    @Test
    fun aCriticallyDampedSpringIsNotReportedAsInstant() {
        // The old formula divided by zero damping headroom and reported a few milliseconds.
        val estimate = springSettleMillis(stiffness = 380f, dampingRatio = 1f)

        assertTrue(estimate > 100, "critically damped k=380 takes hundreds of milliseconds, was $estimate")
    }

    @Test
    fun stifferSpringsSettleSoonerAndMoreDampingSettlesSoonerUntilCritical() {
        assertTrue(springSettleMillis(1000f, 0.8f) < springSettleMillis(200f, 0.8f))
        assertTrue(springSettleMillis(380f, 0.9f) < springSettleMillis(380f, 0.5f))
    }

    @Test
    fun aLooserToleranceSettlesSooner() {
        assertTrue(springSettleMillis(380f, 0.8f, tolerance = 0.05f) < springSettleMillis(380f, 0.8f, tolerance = 0.001f))
    }

    @Test
    fun aSpringWithNoDampingNeverSettles() {
        assertEquals(Int.MAX_VALUE, springSettleMillis(380f, 0f))
        assertEquals(Int.MAX_VALUE, springSettleMillis(380f, -0.5f))
    }

    @Test
    fun badInputsAreRejected() {
        assertFailsWith<IllegalArgumentException> { springSettleMillis(0f, 0.8f) }
        assertFailsWith<IllegalArgumentException> { springSettleMillis(380f, 0.8f, tolerance = 0f) }
        assertFailsWith<IllegalArgumentException> { springSettleMillis(380f, 0.8f, tolerance = 1f) }
    }
}
