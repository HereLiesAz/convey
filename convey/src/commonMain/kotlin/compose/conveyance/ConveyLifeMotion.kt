package compose.conveyance

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** One frame of idle motion, as the values a layer applies. [Neutral] draws the element untouched. */
internal data class ConveyLifeFrame(
    val scale: Float = 1f,
    val alpha: Float = 1f,
    val rotationZ: Float = 0f,
    val scaleY: Float = 1f,
) {
    companion object {
        val Neutral = ConveyLifeFrame()
    }
}

/**
 * The idle profiles as plain functions of time, with no Compose in them, so they can be tested
 * and so several glyphs can share one clock.
 */
internal object ConveyLifeMotion {

    /** True for the profiles that move on their own. */
    fun isIdle(profile: ConveyLife): Boolean = profile is ConveyLife.Breathe ||
        profile is ConveyLife.Twinkle || profile is ConveyLife.Wobble

    fun periodMs(profile: ConveyLife): Long = when (profile) {
        is ConveyLife.Breathe -> profile.period
        is ConveyLife.Twinkle -> profile.period
        is ConveyLife.Wobble -> profile.period
        else -> 0L
    }

    /**
     * How much of the profile's swing is applied at [localMs] since this element's own start:
     * `1` under `Full` (the whole swing, always), a half sine over one period under `Economy`
     * (so the element eases out of rest, moves once and eases back to rest), `0` under `Rest`.
     */
    fun envelope(policy: ConveyMotionPolicy, localMs: Long, periodMs: Long): Float = when (policy) {
        ConveyMotionPolicy.Full -> 1f
        ConveyMotionPolicy.Economy ->
            if (localMs <= 0L || localMs >= periodMs) 0f else sin(PI * localMs / periodMs).toFloat()
        ConveyMotionPolicy.Rest -> 0f
    }

    /**
     * The frame at [elapsedMs] of a shared clock for an element whose own start is
     * [phaseOffsetMs] after the clock's. Pure: the same inputs always give the same frame.
     */
    fun frame(
        profile: ConveyLife,
        policy: ConveyMotionPolicy,
        elapsedMs: Long,
        phaseOffsetMs: Long,
    ): ConveyLifeFrame {
        if (!isIdle(profile)) return ConveyLifeFrame.Neutral
        val period = periodMs(profile)
        val local = elapsedMs - phaseOffsetMs
        val envelope = envelope(policy, local, period)
        if (envelope == 0f) return ConveyLifeFrame.Neutral

        val position = (((local % period) + period) % period).toDouble() / period
        val signed = sin(2.0 * PI * position).toFloat() // -1..1
        val unit = (signed + 1f) / 2f // 0..1
        return when (profile) {
            is ConveyLife.Breathe -> ConveyLifeFrame(
                scale = 1f + (profile.peakScale - 1f) * unit * envelope,
                alpha = 1f - (1f - profile.minOpacity) * (1f - unit) * envelope,
            )
            is ConveyLife.Twinkle -> ConveyLifeFrame(
                alpha = 1f - (1f - profile.minOpacity) * (1f - unit) * envelope,
            )
            is ConveyLife.Wobble -> ConveyLifeFrame(
                rotationZ = profile.skewDegrees * signed * envelope,
                scaleY = 1f + WOBBLE_SCALE_Y * abs(signed) * envelope,
            )
            else -> ConveyLifeFrame.Neutral
        }
    }

    /**
     * How long a shared clock must run for [profile] to finish: null means forever (`Full`), zero
     * means it never needs to start (`Rest`), and under `Economy` it is the stagger plus one period.
     */
    fun spanMs(profile: ConveyLife, policy: ConveyMotionPolicy, maxPhaseOffsetMs: Long): Long? = when (policy) {
        ConveyMotionPolicy.Full -> null
        ConveyMotionPolicy.Economy -> periodMs(profile) + maxPhaseOffsetMs.coerceAtLeast(0L)
        ConveyMotionPolicy.Rest -> 0L
    }

    private const val WOBBLE_SCALE_Y = 0.05f
}
