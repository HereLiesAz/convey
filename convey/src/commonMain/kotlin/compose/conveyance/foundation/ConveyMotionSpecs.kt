package compose.conveyance.foundation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.rememberConveyMotionPolicy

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

/** Content opening in place, on the grammar's `reveal`; at once where nothing may move. */
@Composable
internal fun conveyUnfold(): EnterTransition {
    if (!rememberConveyMotionPolicy().allowsMotion) return EnterTransition.None
    val reveal = LocalConveyGrammar.current["reveal"]
    return expandVertically(reveal.retyped()) + fadeIn(reveal.retyped())
}

/** Content closing in place, on the grammar's `dismiss`; at once where nothing may move. */
@Composable
internal fun conveyFold(): ExitTransition {
    if (!rememberConveyMotionPolicy().allowsMotion) return ExitTransition.None
    val dismiss = LocalConveyGrammar.current["dismiss"]
    return shrinkVertically(dismiss.retyped()) + fadeOut(dismiss.retyped())
}

/** One content becoming another in the same place: its size on `morph`, what leaves on `dismiss`. */
@Composable
internal fun <S> conveyBecome(): AnimatedContentTransitionScope<S>.() -> ContentTransform {
    val still = !rememberConveyMotionPolicy().allowsMotion
    val grammar = LocalConveyGrammar.current
    return {
        if (still) {
            EnterTransition.None togetherWith ExitTransition.None using null
        } else {
            fadeIn(grammar["morph"].retyped()) togetherWith fadeOut(grammar["dismiss"].retyped()) using
                SizeTransform { _, _ -> grammar["morph"].retyped() }
        }
    }
}
