package compose.conveyance.foundation

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * This grammar meaning, for a value that is not a `Float` (a colour, a size): the same spring,
 * tween or snap with the type changed. A snap stays a snap, so reduced motion reaches every kind of
 * value the same way.
 */
internal fun <T> AnimationSpec<Float>.retyped(): FiniteAnimationSpec<T> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, delayMillis = delay, easing = easing)
    is SnapSpec<Float> -> snap(delayMillis = delay)
    else -> spring()
}
