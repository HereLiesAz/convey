package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * How much unprompted motion the kinetic-typography layer may make. Idle loops, scroll entrances
 * and the subject-verb-object simulation all consult this; motion the user asked for (a tap's
 * burst) is always allowed below [Rest].
 *
 * The tiers are ordered from most to least motion, and a surface that needs calmer motion than
 * the person asked for passes a ceiling through [atMost], never a higher one.
 */
enum class ConveyMotionPolicy {
    /** Everything moves: idle loops run for as long as the element is on screen. */
    Full,

    /**
     * Motion is finite. An idle profile plays one cycle and returns to rest, entrances play once,
     * and nothing keeps requesting frames afterwards. Reading text uses this as its ceiling.
     */
    Economy,

    /** Nothing moves unprompted: text renders in its final state with no animation at all. */
    Rest;

    /** The calmer of this policy and [ceiling]. `Full.atMost(Economy)` is `Economy`; `Rest.atMost(Full)` is `Rest`. */
    fun atMost(ceiling: ConveyMotionPolicy): ConveyMotionPolicy = if (ordinal >= ceiling.ordinal) this else ceiling

    /** True when idle loops that never end may run. */
    val allowsLoops: Boolean get() = this == Full

    /** True when any unprompted motion may play. */
    val allowsMotion: Boolean get() = this != Rest
}

/**
 * The policy supplied by [ConveyMotionPolicyProvider], or null when none was and the platform's own
 * reduced-motion setting decides. Read it through [rememberConveyMotionPolicy].
 */
val LocalConveyMotionPolicy: ProvidableCompositionLocal<ConveyMotionPolicy?> =
    staticCompositionLocalOf { null }

/**
 * The effective policy here: the one a [ConveyMotionPolicyProvider] above supplied, else the
 * platform's own signal. That signal is [ConveyMotionPolicy.Rest] when
 *
 * - Android's animator duration scale is 0 (the "remove animations" setting; it is followed live),
 * - iOS's Reduce Motion is on (followed live),
 * - the browser reports `prefers-reduced-motion: reduce` (read when composition starts);
 *
 * and [ConveyMotionPolicy.Full] otherwise. Desktop JVM has no portable setting to read, so it is
 * always `Full` unless the app provides one.
 */
@Composable
fun rememberConveyMotionPolicy(): ConveyMotionPolicy = LocalConveyMotionPolicy.current ?: platformMotionPolicy()

/** Provides [policy] to everything in [content]; null hands the decision back to the platform. */
@Composable
fun ConveyMotionPolicyProvider(policy: ConveyMotionPolicy?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalConveyMotionPolicy provides policy, content = content)
}

/** The platform's reduced-motion setting as a policy: `Rest` when the person asked for less motion, else `Full`. */
@Composable
internal expect fun platformMotionPolicy(): ConveyMotionPolicy
