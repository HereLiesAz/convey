package compose.conveyance

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import kotlin.math.pow

// Practice-decay (`practice.decay`): the person who has seen it four thousand times wants speed,
// not pedagogy, so an element's ceremony attenuates with familiarity. [ConveyPracticeRegistry] is
// where an element's operation count lives, [conveyPracticeDecay] turns a count into a `1f..floor`
// multiplier, and [decayed] and [conveyPracticedAffordance] are the two places that multiplier is
// spent: shortening a motion's ceremony, and silencing a Tell that already taught its lesson.

/**
 * The practice registry of the nearest [ConveySystem]: each system has its own, so one window's
 * practice does not shorten another's ceremony.
 *
 * Outside any [ConveySystem] this is one registry shared by everything in the process. That is the
 * honest fallback for practice, which belongs to the person rather than to a surface, but it means
 * code outside a system should not assume a fresh count.
 */
val LocalConveyPracticeRegistry: ProvidableCompositionLocal<ConveyPracticeRegistry> =
    staticCompositionLocalOf { ConveyPracticeRegistry() }

/** Reads [key]'s current operation count from the ambient [ConveyPracticeRegistry]. */
@Composable
fun conveyPracticeCount(
    key: Any,
    registry: ConveyPracticeRegistry = LocalConveyPracticeRegistry.current,
): Int = registry.operationCount(key)

/**
 * The decay curve: exponential falloff from `1f` (first time, full ceremony) toward [floor] as
 * [operationCount] grows, roughly halfway there at [halfLife] operations. [floor] is where a
 * skilled musician's motions stop getting smaller: practice-decay attenuates ceremony, it does
 * not remove motion's meaning entirely (see [ConveyGrammar]: the world's grammar never changes).
 */
fun conveyPracticeDecay(operationCount: Int, floor: Float = 0.4f, halfLife: Int = 5): Float {
    require(floor in 0f..1f) { "floor must be in 0f..1f, was $floor" }
    require(halfLife > 0) { "halfLife must be positive, was $halfLife" }
    val raw = 0.5f.pow(operationCount.toFloat() / halfLife.toFloat())
    return floor + (1f - floor) * raw
}

/**
 * Applies [decay] (see [conveyPracticeDecay]) to this animation spec's ceremony: a [TweenSpec]
 * gets proportionally shorter, never below [minDurationMillis]; a [SpringSpec] gets
 * proportionally stiffer (snappier), never above [maxStiffness]. `decay = 1f` (unpracticed)
 * leaves the spec unchanged. Other spec kinds (e.g. a snap, which has no ceremony to remove) are
 * returned unchanged: there is no universal "less ceremony" transform for every spec shape.
 *
 * @param decay in `0f..1f`; `0f` is the limit of infinite practice and yields the shortest tween
 *   and the stiffest spring the bounds allow.
 */
fun AnimationSpec<Float>.decayed(
    decay: Float,
    minDurationMillis: Int = 80,
    maxStiffness: Float = Spring.StiffnessHigh * 4,
): AnimationSpec<Float> {
    require(decay in 0f..1f) { "decay must be in 0f..1f, was $decay" }
    return when (this) {
        is TweenSpec<Float> -> tween(
            durationMillis = (durationMillis * decay).toInt().coerceAtLeast(minDurationMillis),
            delayMillis = delay,
            easing = easing,
        )
        is SpringSpec<Float> -> spring(
            dampingRatio = dampingRatio,
            stiffness = if (decay == 0f) maxStiffness else (stiffness / decay).coerceAtMost(maxStiffness),
        )
        else -> this
    }
}

/**
 * [Modifier.conveyAffordance], gated by practice: [affordance] plays at most once per [registry]
 * for [key], and not at all once [key] has recorded an operation. The Tell has taught its lesson;
 * teaching it again, when the element re-enters a lazy list or a screen is revisited, is not
 * compassion, it is noise.
 *
 * "Played" is recorded when the hint finishes, so a hint interrupted by the element leaving
 * composition plays again next time.
 *
 * @param registry the registry to consult, or null for [LocalConveyPracticeRegistry].
 * @param grammar the vocabulary for the hint's meaning, or null for the ambient grammar.
 */
fun Modifier.conveyPracticedAffordance(
    key: Any,
    affordance: ConveyAffordance,
    registry: ConveyPracticeRegistry? = null,
    grammar: ConveyGrammar? = null,
): Modifier = this.composed {
    val resolvedRegistry = registry ?: LocalConveyPracticeRegistry.current
    val learned = resolvedRegistry.operationCount(key) > 0 || resolvedRegistry.isTaught(key)
    Modifier.conveyAffordance(
        affordance = if (learned) ConveyAffordance.None else affordance,
        key = key,
        grammar = grammar,
        onTaught = { resolvedRegistry.markTaught(key) },
    )
}
