package compose.conveyance.tokens

import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Time for a unit-mass spring released from rest to stay within [tolerance] (a fraction of the
 * initial displacement) of its target, in milliseconds. [stiffness] and [dampingRatio] are
 * Compose's own `spring()` parameters: natural frequency is `sqrt(stiffness)` and the damping
 * ratio is used as given.
 *
 * Underdamped springs ring inside a decaying envelope, so the result is the envelope's crossing
 * time: the spring is guaranteed settled by then, and may have settled up to half a period
 * earlier. Critically damped and overdamped springs do not ring; their position is monotone and
 * the crossing is solved exactly. A non-positive damping ratio never settles.
 */
internal fun springSettleMillis(stiffness: Float, dampingRatio: Float, tolerance: Float = 0.01f): Int {
    require(stiffness > 0f) { "stiffness must be positive, was $stiffness" }
    require(tolerance > 0f && tolerance < 1f) { "tolerance must be in (0, 1), was $tolerance" }
    if (dampingRatio <= 0f) return Int.MAX_VALUE

    val omega = sqrt(stiffness.toDouble())
    val zeta = dampingRatio.toDouble()
    val tol = tolerance.toDouble()
    val seconds = if (zeta < 1.0) {
        -ln(tol * sqrt(1.0 - zeta * zeta)) / (zeta * omega)
    } else {
        monotoneSettleSeconds(zeta, omega, tol)
    }
    val millis = ceil(seconds * 1000.0)
    return if (millis >= Int.MAX_VALUE.toDouble()) Int.MAX_VALUE else millis.toInt()
}

/** Settling time of a spring with damping ratio >= 1, found by bisection on its monotone decay. */
private fun monotoneSettleSeconds(zeta: Double, omega: Double, tol: Double): Double {
    // Within 1e-6 of critical the two poles coincide and the closed form below divides by ~0.
    val critical = zeta < 1.0 + 1e-6
    val root = if (critical) 0.0 else sqrt(zeta * zeta - 1.0)
    val slow = omega * (zeta - root)
    val fast = omega * (zeta + root)

    fun displacement(t: Double): Double =
        if (critical) (1.0 + omega * t) * exp(-omega * t)
        else (fast * exp(-slow * t) - slow * exp(-fast * t)) / (fast - slow)

    var low = 0.0
    var high = 1.0 / slow
    while (displacement(high) > tol && high < 1e7) high *= 2.0
    repeat(80) {
        val mid = (low + high) / 2.0
        if (displacement(mid) > tol) low = mid else high = mid
    }
    return high
}
