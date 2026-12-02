package compose.conveyance.foundation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A pure-Kotlin 2D force-dynamics simulator — no external physics engine dependency, per
 * `docs/Procedural Animation of Subject-Verb-Object Typography.md`'s "Implementation status"
 * (§"Rigid Body Physics and Force Dynamics"). This is the one thing in that section's blueprint
 * that is genuinely buildable as pure Kotlin: attraction/repulsion vectors between a subject and
 * an object, simple circle-circle collision response, a scalar spring-mass "soft body" wobble,
 * and a periodic gait approximation for animate locomotion. None of this is a general-purpose
 * physics engine — it is exactly the handful of primitives [compose.conveyance.ConveySvoScene]
 * needs and nothing more.
 *
 * Every body is integrated in whatever length unit the caller uses (the scene uses dp, so the
 * numbers mean the same on every screen density) and, because damping is expressed per second of
 * simulated time rather than per step, produces the same trajectory at any step size up to
 * [MAX_STEP_SECONDS].
 */
data class Vec2(val x: Float, val y: Float) {
    operator fun plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)
    operator fun times(scalar: Float): Vec2 = Vec2(x * scalar, y * scalar)

    val length: Float get() = hypot(x, y)

    val isFinite: Boolean get() = x.isFinite() && y.isFinite()

    fun normalizedOrZero(): Vec2 {
        val len = length
        return if (len < 1e-4f) Zero else Vec2(x / len, y / len)
    }

    companion object {
        val Zero = Vec2(0f, 0f)
    }
}

/** The longest step any body in this file will integrate in one call; a longer one is shortened to it. */
const val MAX_STEP_SECONDS: Float = 0.05f

/** A step the bodies can integrate: finite and positive, shortened to [MAX_STEP_SECONDS]. Zero means skip. */
private fun usableStep(dtSeconds: Float): Float =
    if (dtSeconds.isNaN() || dtSeconds <= 0f) 0f else dtSeconds.coerceAtMost(MAX_STEP_SECONDS)

/**
 * Interactive force dynamics between two on-screen bodies — the report's own vocabulary
 * (§"Rigid Body Physics and Force Dynamics"): "adjusting the strength of magnetic attraction from
 * the Subject to the Object based on the verb."
 */
object ConveyForceDynamics {

    /** A vector from [from] toward [to], scaled by [strength]. Positive [strength] attracts. */
    fun attraction(from: Vec2, to: Vec2, strength: Float): Vec2 =
        (to - from).normalizedOrZero() * strength

    /** The mirror of [attraction]: a vector from [to] pointing away from [from]. */
    fun repulsion(from: Vec2, to: Vec2, strength: Float): Vec2 =
        (to - from).normalizedOrZero() * -strength

    /** True once two circular bounds (by center + combined radius) actually overlap. */
    fun hasCollided(a: Vec2, b: Vec2, combinedRadius: Float): Boolean =
        (b - a).length <= combinedRadius
}

/**
 * A single moving body: position, velocity, and mass, integrated by semi-implicit (symplectic)
 * Euler.
 *
 * @param mass strictly positive and finite; a zero or negative mass would turn every force into a
 *   division by zero or a push the wrong way.
 * @param damping the fraction of velocity that survives each 1/60 s, in `0..1` (`1` is frictionless).
 *   It is applied as `damping.pow(dt * 60)`, so the same value decays velocity at the same rate
 *   per second at every step size. Under a constant force the speed settles at
 *   `force / (mass * -60 * ln(damping))`.
 */
class ConveyRigidBody(
    initialPosition: Vec2,
    val mass: Float = 1f,
    val damping: Float = 0.9f,
) {
    init {
        require(mass.isFinite() && mass > 0f) { "mass must be finite and > 0, was $mass" }
        require(damping in 0f..1f) { "damping must be in 0..1, was $damping" }
        require(initialPosition.isFinite) { "initialPosition must be finite, was $initialPosition" }
    }

    var position: Vec2 = initialPosition
        private set
    var velocity: Vec2 = Vec2.Zero
        private set

    /**
     * Advances the body by [dtSeconds] under [force]. A non-finite [force] and a non-positive or
     * NaN [dtSeconds] leave the body untouched; a step longer than [MAX_STEP_SECONDS] is shortened.
     */
    fun advance(dtSeconds: Float, force: Vec2 = Vec2.Zero) {
        val dt = usableStep(dtSeconds)
        if (dt == 0f || !force.isFinite) return
        val acceleration = force * (1f / mass)
        velocity = when {
            damping >= 1f -> velocity + acceleration * dt
            damping <= 0f -> Vec2.Zero
            else -> {
                // The exact solution of v' = a - k*v over the step, so terminal speed is a/k at any dt.
                val retained = damping.pow(dt * 60f)
                val dragRate = -60f * ln(damping)
                velocity * retained + acceleration * ((1f - retained) / dragRate)
            }
        }
        position += velocity * dt
    }

    /** [advance] with the arguments in the order the scene's older call sites used. */
    fun applyForce(force: Vec2, dtSeconds: Float) = advance(dtSeconds, force)

    fun stop() {
        velocity = Vec2.Zero
    }

    fun snapTo(newPosition: Vec2) {
        if (newPosition.isFinite) position = newPosition
    }
}

/**
 * A one-dimensional damped harmonic oscillator standing in for the report's soft-body spring-mass
 * mesh (§"Soft Body Dynamics and Spring-Mass Deformation"). A true per-vertex spring network needs
 * the glyph mesh access diffvg-style vector morphing would provide, which this library doesn't
 * have (see the SVO doc's "Implementation status" — word-as-image morphing is out of scope). This
 * is the honestly-scoped-down version: one scalar displacement, driven by an [impulse] (impact
 * speed) and relaxed back to rest by [stiffness]/[dampingRatio] — read directly as a squash/stretch
 * scale multiplier by [compose.conveyance.ConveySvoScene].
 *
 * @param stiffness strictly positive and finite.
 * @param dampingRatio `0` for an undamped oscillator; `1` is critical damping; non-negative and finite.
 */
class ConveySpringMassBody(
    private val stiffness: Float = 220f,
    private val dampingRatio: Float = 0.35f,
) {
    init {
        require(stiffness.isFinite() && stiffness > 0f) { "stiffness must be finite and > 0, was $stiffness" }
        require(dampingRatio.isFinite() && dampingRatio >= 0f) { "dampingRatio must be finite and >= 0, was $dampingRatio" }
    }

    var displacement: Float = 0f
        private set
    private var velocity: Float = 0f

    /** True once both displacement and velocity are below [epsilon], so stepping further changes nothing visible. */
    fun isAtRest(epsilon: Float = 1e-3f): Boolean = abs(displacement) < epsilon && abs(velocity) < epsilon

    fun impulse(strength: Float) {
        if (strength.isFinite()) velocity += strength
    }

    fun step(dtSeconds: Float) {
        val dt = usableStep(dtSeconds)
        if (dt == 0f) return
        val springForce = -stiffness * displacement
        val dampingForce = -2f * dampingRatio * sqrt(stiffness) * velocity
        velocity += (springForce + dampingForce) * dt
        displacement += velocity * dt
    }
}

/**
 * The "much simpler periodic gait approximation" the SVO doc's "Implementation status" section
 * commits to instead of true multi-bone Inverse Kinematics (§"Skeletal Deformation and Inverse
 * Kinematics (IK)" is explicitly out of scope — full skeletal IK solving over arbitrary glyph
 * "limbs" is a large undertaking with no vector-glyph access to attach it to). This is a
 * bob/tilt keyed to translation speed: a vertical sine bob (a running gait's up-down bounce) and
 * a rotational tilt (weight shifting side to side), both scaling toward zero as the speed
 * approaches zero — the word stands still when it isn't moving, rather than perpetually fidgeting.
 *
 * Speeds and amplitudes are in the caller's length unit per second and the caller's length unit
 * (the scene simulates in dp), so the reference speed stays meaningful on every screen density.
 *
 * @param referenceSpeedPxPerSec the speed at which the gait reaches full amplitude and cadence;
 *   strictly positive. The name predates the scene's switch to dp; the unit is whatever the caller
 *   simulates in.
 */
class ConveyGaitOscillator(
    private val strideHz: Float = 2.4f,
    private val referenceSpeedPxPerSec: Float = 120f,
) {
    init {
        require(strideHz.isFinite() && strideHz > 0f) { "strideHz must be finite and > 0, was $strideHz" }
        require(referenceSpeedPxPerSec.isFinite() && referenceSpeedPxPerSec > 0f) {
            "referenceSpeedPxPerSec must be finite and > 0, was $referenceSpeedPxPerSec"
        }
    }

    private var phase: Float = 0f

    // A real running gait's cadence, not just its bounce height, quickens with pace -- keyed to
    // the same reference speed bobPx/tiltDegrees use for amplitude, so "intensity" means the same
    // thing in both. Floored at 0.4x so a just-started subject doesn't step in freeze-frame.
    fun step(dtSeconds: Float, speedPxPerSec: Float) {
        val dt = usableStep(dtSeconds)
        if (dt == 0f) return
        val cadence = strideHz * (0.4f + 0.6f * intensity(speedPxPerSec))
        phase += cadence * 2f * PI.toFloat() * dt
        // Keep the phase small so a long-running gait never loses sine precision.
        if (phase > 2f * PI.toFloat()) phase -= 2f * PI.toFloat()
    }

    fun bobPx(speedPxPerSec: Float, amplitudePx: Float = 4f): Float =
        amplitudePx * intensity(speedPxPerSec) * abs(sin(phase))

    fun tiltDegrees(speedPxPerSec: Float, amplitudeDegrees: Float = 6f): Float =
        amplitudeDegrees * intensity(speedPxPerSec) * cos(phase)

    private fun intensity(speed: Float): Float =
        if (speed.isNaN()) 0f else (speed / referenceSpeedPxPerSec).coerceIn(0f, 1f)
}
