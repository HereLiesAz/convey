package compose.conveyance

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.HapticVoice
import com.hereliesaz.conveyance.Weight
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * Bridges conveyance-core's derived inertia [Weight] (`weight.inertia`), stake-preserving
 * practice-decay (`practice.decay`), two-voice haptics (`haptics.voices`), and Azrienoch's
 * zero-reflow optical grade axis (`GRAD`).
 *
 * Weight is derived by core from consequence class, scope, and reversibility — never chosen as a
 * visual style. Heavy acts start slower, never overshoot, keep a higher practice-decay floor so
 * familiarity earns speed without erasing stakes, and deepen optical ink grade without shifting
 * glyph advance width.
 */

/**
 * The lowest practice-decay multiplier [act] may reach regardless of how many times it has been
 * operated (`practice.decay`).
 *
 * Light acts attenuate freely (`0.35f`); Medium acts keep a crisp beat (`0.55f`); reversible Heavy
 * acts stay weighty (`0.85f`); irreversible Heavy acts never decay (`1.0f`).
 */
fun conveyPracticeFloorFor(act: Act): Float = when (act.weight) {
    Weight.Light -> 0.35f
    Weight.Medium -> 0.55f
    Weight.Heavy -> if (act.reversible) 0.85f else 1.0f
}

/**
 * Stake-preserving practice-decay for [act]: attenuates ceremony toward [conveyPracticeFloorFor]
 * rather than a flat floor, so deleting stays Heavy on the ten-thousandth use.
 */
fun conveyPracticeDecay(
    operationCount: Int,
    act: Act,
    halfLife: Int = 5,
): Float = conveyPracticeDecay(
    operationCount = operationCount,
    floor = conveyPracticeFloorFor(act),
    halfLife = halfLife,
)

/**
 * Modulates a float [AnimationSpec] by [weight] (`weight.inertia`):
 * - [Weight.Light]: responsive, slight overshoot allowed;
 * - [Weight.Medium]: crisp, clean settle;
 * - [Weight.Heavy]: high inertia, zero overshoot (`dampingRatio = 1f`).
 *
 * Non-tween/non-spring specs (such as `snap()` under reduced motion) pass through unchanged.
 */
fun AnimationSpec<Float>.weightedBy(weight: Weight): AnimationSpec<Float> = when (this) {
    is SpringSpec<Float> -> when (weight) {
        Weight.Light -> spring(
            dampingRatio = min(dampingRatio, 0.72f),
            stiffness = stiffness * 1.25f,
            visibilityThreshold = visibilityThreshold,
        )
        Weight.Medium -> spring(
            dampingRatio = max(dampingRatio, 0.85f),
            stiffness = stiffness,
            visibilityThreshold = visibilityThreshold,
        )
        Weight.Heavy -> spring(
            dampingRatio = 1.0f,
            stiffness = stiffness * 0.65f,
            visibilityThreshold = visibilityThreshold,
        )
    }
    is TweenSpec<Float> -> {
        val factor = when (weight) {
            Weight.Light -> 0.8f
            Weight.Medium -> 1.0f
            Weight.Heavy -> 1.45f
        }
        tween(
            durationMillis = (durationMillis * factor).roundToInt().coerceAtLeast(1),
            delayMillis = delay,
            easing = easing,
        )
    }
    else -> this
}

/**
 * Zero-reflow Azrienoch `GRAD` (optical grade) value for an element carrying [weight].
 * At rest this is `0f`; while pressed it deepens ink density proportionally to inertia without
 * changing glyph advance width.
 */
fun conveyOpticalGradeFor(weight: Weight, pressed: Boolean): Float {
    if (!pressed) return 0f
    return when (weight) {
        Weight.Light -> 20f
        Weight.Medium -> 45f
        Weight.Heavy -> 80f
    }
}

/**
 * Two-voice haptic speaker (`haptics.voices`): speaks only [HapticVoice.Commit] and
 * [HapticVoice.ModeChange], modulated by [Weight]. Never called per drag frame.
 */
@Stable
class ConveyHaptics internal constructor(
    private val feedback: HapticFeedback,
) {
    fun speak(voice: HapticVoice, weight: Weight) {
        val type = when (voice) {
            HapticVoice.Commit -> when (weight) {
                Weight.Heavy -> HapticFeedbackType.LongPress
                Weight.Medium, Weight.Light -> HapticFeedbackType.TextHandleMove
            }
            HapticVoice.ModeChange -> HapticFeedbackType.LongPress
        }
        feedback.performHapticFeedback(type)
    }

    /** Convenience overload that derives [Weight] from [act]. */
    fun speak(voice: HapticVoice, act: Act) = speak(voice, act.weight)
}

/** Remembers a [ConveyHaptics] bound to the current [LocalHapticFeedback]. */
@Composable
fun rememberConveyHaptics(): ConveyHaptics {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) { ConveyHaptics(feedback) }
}
