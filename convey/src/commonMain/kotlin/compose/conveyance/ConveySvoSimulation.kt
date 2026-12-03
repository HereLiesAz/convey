package compose.conveyance

import compose.conveyance.foundation.ConveyForceDynamics
import compose.conveyance.foundation.ConveyGaitOscillator
import compose.conveyance.foundation.ConveyRigidBody
import compose.conveyance.foundation.ConveySpringMassBody
import compose.conveyance.foundation.Vec2

/** The stages of one subject-verb-object event, in the order [ConveySvoSimulation] moves through them. */
internal enum class ConveySvoPhase {
    /** The subject travels toward the object. */
    Approach,

    /** The subject has arrived; a contact verb's object is still wobbling. */
    Hold,

    /** The subject eases back to where the sentence put it. */
    Return,

    /** Nothing moves any more; a scene in this phase asks for no more frames. */
    Settled,
}

/**
 * Where the object is relative to the subject, from the two words' laid-out boxes (all in one
 * unit, dp in the scene). Boxes are given by their top-left corner and size, and the vector is
 * measured between their centres: a left edge says where a word starts, not where it is.
 *
 * @property contactRadius the centre distance at which the two words touch, half of each width,
 *   never less than [MIN_CONTACT_RADIUS] so a one-letter word still has something to hit.
 */
internal data class ConveySvoGeometry(val objectOffset: Vec2, val contactRadius: Float) {
    companion object {
        const val MIN_CONTACT_RADIUS = 12f

        fun of(
            subjectLeft: Float, subjectTop: Float, subjectWidth: Float, subjectHeight: Float,
            objectLeft: Float, objectTop: Float, objectWidth: Float, objectHeight: Float,
        ): ConveySvoGeometry {
            val subjectCentre = Vec2(subjectLeft + subjectWidth / 2f, subjectTop + subjectHeight / 2f)
            val objectCentre = Vec2(objectLeft + objectWidth / 2f, objectTop + objectHeight / 2f)
            return ConveySvoGeometry(
                objectOffset = objectCentre - subjectCentre,
                contactRadius = ((subjectWidth + objectWidth) / 2f).coerceAtLeast(MIN_CONTACT_RADIUS),
            )
        }
    }
}

/**
 * The scene's physics with no Compose in it: the subject approaches the object, makes contact (or
 * arrives without it), the object squashes, and the subject returns home so the sentence ends
 * exactly as it reads. Everything is in dp and every number is per second of simulated time.
 *
 * [advance] consumes real elapsed time in fixed steps of [STEP_SECONDS], so the trajectory is the
 * same on a 30 Hz and a 144 Hz display up to one step of timing. Once the event is over the phase
 * is [ConveySvoPhase.Settled] and further calls do nothing, which is what lets the scene stop
 * requesting frames.
 *
 * @param objectOffset the vector from the subject's centre to the object's centre, in dp. Centres,
 *   not left edges: a word's centre is where its extent is balanced.
 * @param contactRadius the centre distance at which the two words touch (half of each width).
 */
internal class ConveySvoSimulation(
    private val timeline: ConveyVerbEventTimeline,
    private val objectOffset: Vec2,
    private val contactRadius: Float,
    private val animateSubject: Boolean,
    massObject: Boolean,
) {
    private val rigid = ConveyRigidBody(initialPosition = Vec2.Zero, mass = 1f, damping = APPROACH_DAMPING)

    // Mass nouns keep visibly oscillating after contact (underdamped); count nouns settle in one
    // squash with no bounce (near-critically damped).
    private val spring = ConveySpringMassBody(dampingRatio = if (massObject) 0.12f else 0.9f)
    private val gait = ConveyGaitOscillator()

    private var accumulator = 0f
    private var holdSeconds = 0f

    var phase: ConveySvoPhase =
        if (timeline.approaches && objectOffset.isFinite) ConveySvoPhase.Approach else ConveySvoPhase.Settled
        private set

    /** Total simulated seconds so far. */
    var elapsedSeconds = 0f
        private set

    /** The simulated time at which the subject reached the object, or null if it has not (or never will). */
    var arrivalSeconds: Float? = null
        private set

    /** The subject's displacement from its laid-out position, in dp. */
    val subjectOffset: Vec2 get() = rigid.position

    /** The object's squash amount: `0` at rest, positive while compressed along its travel axis. */
    val squash: Float get() = spring.displacement

    /** The subject's gait bob in dp, zero unless the subject is animate and moving. */
    val bob: Float get() = if (animateSubject) gait.bobPx(rigid.velocity.length, amplitudePx = BOB_DP) else 0f

    /** The subject's gait tilt in degrees, zero unless the subject is animate and moving. */
    val tiltDegrees: Float get() = if (animateSubject) gait.tiltDegrees(rigid.velocity.length) else 0f

    val isSettled: Boolean get() = phase == ConveySvoPhase.Settled

    /** Advances by [dtSeconds] of real time; a non-positive or NaN step does nothing. */
    fun advance(dtSeconds: Float) {
        if (isSettled || dtSeconds.isNaN() || dtSeconds <= 0f) return
        accumulator += dtSeconds.coerceAtMost(MAX_FRAME_SECONDS)
        while (accumulator >= STEP_SECONDS && !isSettled) {
            accumulator -= STEP_SECONDS
            step()
        }
    }

    private fun step() {
        elapsedSeconds += STEP_SECONDS
        when (phase) {
            ConveySvoPhase.Approach -> approach()
            ConveySvoPhase.Hold -> hold()
            ConveySvoPhase.Return -> goHome()
            ConveySvoPhase.Settled -> return
        }
        spring.step(STEP_SECONDS)
        gait.step(STEP_SECONDS, rigid.velocity.length)
    }

    private fun approach() {
        val distance = (objectOffset - rigid.position).length
        // A no-contact verb stops short of the object instead of touching it.
        val stopAt = if (timeline.contactAtEnd) contactRadius else contactRadius * NO_CONTACT_CLEARANCE
        if (distance <= stopAt) {
            arrive()
            return
        }
        rigid.advance(STEP_SECONDS, ConveyForceDynamics.attraction(rigid.position, objectOffset, ATTRACTION))
        if (elapsedSeconds >= MAX_APPROACH_SECONDS) arrive()
    }

    private fun arrive() {
        arrivalSeconds = elapsedSeconds
        if (timeline.contactAtEnd) spring.impulse(rigid.velocity.length * IMPULSE_PER_SPEED)
        rigid.stop()
        holdSeconds = 0f
        phase = ConveySvoPhase.Hold
    }

    private fun hold() {
        holdSeconds += STEP_SECONDS
        val wobbling = timeline.contactAtEnd && !spring.isAtRest()
        if ((!wobbling && holdSeconds >= MIN_HOLD_SECONDS) || holdSeconds >= MAX_HOLD_SECONDS) {
            phase = ConveySvoPhase.Return
        }
    }

    private fun goHome() {
        // A spring toward the origin on top of the body's own drag is close to critically damped,
        // so the subject glides home without overshooting past its place in the sentence.
        rigid.advance(STEP_SECONDS, rigid.position * -RETURN_STIFFNESS)
        if (rigid.position.length < HOME_DISTANCE && rigid.velocity.length < HOME_SPEED && spring.isAtRest()) {
            rigid.snapTo(Vec2.Zero)
            rigid.stop()
            phase = ConveySvoPhase.Settled
        }
    }

    companion object {
        /** The fixed integration step; 240 Hz divides every common refresh rate's frame closely. */
        const val STEP_SECONDS = 1f / 240f

        /** Real time consumed from one frame, so a stalled app does not replay the stall as motion. */
        const val MAX_FRAME_SECONDS = 0.1f

        private const val APPROACH_DAMPING = 0.92f
        private const val ATTRACTION = 900f
        private const val RETURN_STIFFNESS = 8f
        private const val IMPULSE_PER_SPEED = 0.018f
        private const val NO_CONTACT_CLEARANCE = 1.15f
        private const val MAX_APPROACH_SECONDS = 6f
        private const val MIN_HOLD_SECONDS = 0.35f
        private const val MAX_HOLD_SECONDS = 4f
        private const val HOME_DISTANCE = 0.25f
        private const val HOME_SPEED = 1f
        private const val BOB_DP = 2f
    }
}
