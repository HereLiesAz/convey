package compose.conveyance

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

/**
 * Continuous idle motion for chrome that should never look inert.
 *
 * [ConveyAffordance] teaches once, then stops — that is correct for a control the user
 * is about to touch. But some elements are not controls. A live counter, a status badge,
 * a presence indicator: these are not teaching interactivity, they are reporting that the
 * system is alive right now. [ConveyLife] is that second category, made structural.
 *
 * The Manifesto's physics-first stance applies here too: idle motion is not a canned
 * "pulse" you bolt onto anything. Each profile below has a distinct amplitude/period
 * signature so that two different [ConveyLife] profiles never read as the same thing
 * moving. If you need a new idle behavior, add a profile — do not tune an existing one
 * until it means something else.
 *
 * Under [ConveyMotionPolicy.Full] a profile never stops on its own. Stop it explicitly
 * (e.g. by removing the modifier, or driving `enabled` to false) when the thing it
 * represents actually goes quiet — a badge that breathes forever after its subject has
 * gone offline is a lie the UI is telling. Under [ConveyMotionPolicy.Economy] it plays one
 * cycle and returns to rest; under [ConveyMotionPolicy.Rest] it does not move at all.
 *
 * ```kotlin
 * Badge(
 *     modifier = Modifier.conveyLife(ConveyLife.Breathe(period = 2600L)),
 * ) { Text("LIVE") }
 * ```
 */
sealed interface ConveyLife {
    /** No idle motion. The element is chrome, not a living indicator. */
    data object None : ConveyLife

    /** Gentle scale/opacity breathing. Communicates: "present, unhurried." */
    data class Breathe(
        val period: Long = 2600L,
        val peakScale: Float = 1.12f,
        val minOpacity: Float = 0.82f,
    ) : ConveyLife {
        init {
            require(period > 0L) { "period must be > 0 ms, was $period" }
            require(peakScale.isFinite() && peakScale > 0f) { "peakScale must be finite and > 0, was $peakScale" }
            require(minOpacity in 0f..1f) { "minOpacity must be in 0..1, was $minOpacity" }
        }
    }

    /** Opacity + glow flicker, non-uniform. Communicates: "distant, still transmitting." */
    data class Twinkle(
        val period: Long = 2200L,
        val minOpacity: Float = 0.5f,
    ) : ConveyLife {
        init {
            require(period > 0L) { "period must be > 0 ms, was $period" }
            require(minOpacity in 0f..1f) { "minOpacity must be in 0..1, was $minOpacity" }
        }
    }

    /** Rotation and scaleY tension about rest, swinging both ways. Communicates: "under pressure, held." */
    data class Wobble(
        val period: Long = 4500L,
        val skewDegrees: Float = 4f,
    ) : ConveyLife {
        init {
            require(period > 0L) { "period must be > 0 ms, was $period" }
            require(skewDegrees.isFinite()) { "skewDegrees must be finite, was $skewDegrees" }
        }
    }

    /**
     * A one-shot amplified motion, played on demand via [Modifier.conveyLifeBurst] rather
     * than continuously — for the "delight" moment when a living element is deliberately
     * struck (tapped, achieved, completed). Composes on top of any idle [ConveyLife] profile.
     */
    data class Burst(
        val meaning: String = "delight",
    ) : ConveyLife
}

/**
 * Applies continuous idle motion described by [profile]. No-op for [ConveyLife.None].
 *
 * [phaseOffset] staggers multiple elements sharing one profile (e.g. each letter of a
 * word, each item in a live list) so they don't move in unison — synchronized idle motion
 * reads as one puppet, staggered idle motion reads as several living things.
 *
 * @param motion the policy this element obeys; null reads [rememberConveyMotionPolicy], so the
 *   person's own reduced-motion setting is honoured without every call site passing it.
 */
@Stable
fun Modifier.conveyLife(
    profile: ConveyLife,
    phaseOffset: Long = 0L,
    enabled: Boolean = true,
    motion: ConveyMotionPolicy? = null,
): Modifier = if (!enabled || !ConveyLifeMotion.isIdle(profile)) {
    this
} else {
    this.composed {
        val policy = motion ?: rememberConveyMotionPolicy()
        if (policy == ConveyMotionPolicy.Rest) {
            Modifier
        } else {
            val clock = rememberConveyLifeClock(policy, ConveyLifeMotion.spanMs(profile, policy, phaseOffset))
            Modifier.conveyLifeLayer(profile, phaseOffset, policy, clock)
        }
    }
}

/**
 * Plays the grammar meaning once, whenever [trigger] changes after the first composition. The
 * first composition never plays, whatever the initial value: a counter that starts at 3 has not
 * just been struck.
 * Compose this after [conveyLife] so the burst reads as an amplification of the idle
 * motion, not a replacement for it.
 *
 * ```kotlin
 * var pulses by remember { mutableStateOf(0) }
 * Modifier
 *     .conveyLife(ConveyLife.Breathe())
 *     .conveyLifeBurst(trigger = pulses, peakScale = 1.4f)
 * ```
 *
 * @param grammar the vocabulary [meaning] is looked up in; null uses the ambient [LocalConveyGrammar].
 *   An undeclared [meaning] fails during composition, not later inside the animation.
 * @param delayMs how long after the trigger the burst starts, so a row of elements can pass one
 *   burst along as a wave.
 * @param motion as for [conveyLife]; a burst is skipped under [ConveyMotionPolicy.Rest].
 */
@Stable
fun Modifier.conveyLifeBurst(
    trigger: Any,
    peakScale: Float = 1.35f,
    grammar: ConveyGrammar? = null,
    meaning: String = "delight",
    delayMs: Long = 0L,
    motion: ConveyMotionPolicy? = null,
): Modifier = composed {
    val resolved = grammar ?: LocalConveyGrammar.current
    val spec = remember(resolved, meaning) { resolved[meaning] }
    val policy = motion ?: rememberConveyMotionPolicy()
    val scale = remember { Animatable(1f) }
    val seenFirst = remember { BooleanArray(1) }
    LaunchedEffect(trigger) {
        if (!seenFirst[0]) {
            seenFirst[0] = true
            return@LaunchedEffect
        }
        if (policy == ConveyMotionPolicy.Rest) return@LaunchedEffect
        if (delayMs > 0L) delay(delayMs)
        scale.animateTo(peakScale, animationSpec = tween(BURST_RISE_MS, easing = FastOutSlowInEasing))
        scale.animateTo(1f, animationSpec = spec)
    }
    Modifier.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Duration of the burst's rise to its peak, in milliseconds. */
internal const val BURST_RISE_MS = 160

// ── Shared clock ──────────────────────────────────────────────────────────────

/**
 * A shared millisecond clock for idle motion. It runs on the frame clock for as long as [spanMs]
 * says (forever when null) and then stops asking for frames, so an `Economy` element costs nothing
 * once its cycle is over. One clock serves any number of elements, which is what keeps a page of
 * kinetic prose from running thousands of independent animations.
 */
@Composable
internal fun rememberConveyLifeClock(policy: ConveyMotionPolicy, spanMs: Long?): LongState {
    val clock = remember { mutableLongStateOf(0L) }
    LaunchedEffect(policy, spanMs) {
        clock.longValue = 0L
        if (spanMs == 0L) return@LaunchedEffect
        var start = -1L
        while (true) {
            val now = withFrameMillis { it }
            if (start < 0L) start = now
            val elapsed = now - start
            clock.longValue = elapsed
            if (spanMs != null && elapsed >= spanMs) break
        }
    }
    return clock
}

/** Applies [profile] to this element, reading [clock] in the draw phase so a tick never recomposes. */
internal fun Modifier.conveyLifeLayer(
    profile: ConveyLife,
    phaseOffsetMs: Long,
    policy: ConveyMotionPolicy,
    clock: LongState,
): Modifier = graphicsLayer {
    val frame = ConveyLifeMotion.frame(profile, policy, clock.longValue, phaseOffsetMs)
    scaleX = frame.scale
    scaleY = frame.scale * frame.scaleY
    alpha = frame.alpha
    rotationZ = frame.rotationZ
}
