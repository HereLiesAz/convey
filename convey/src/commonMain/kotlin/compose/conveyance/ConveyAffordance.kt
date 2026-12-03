package compose.conveyance

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Self-revealing interactivity.
 *
 * An affordance is a property of an object that reveals how it can be used. A door handle affords
 * pulling; in UI there is no physical form to lean on, so the element signals it through
 * behavior: it moves, the movement demonstrates what interaction does, and then it stops.
 *
 * The hints are unprompted motion, so they obey [ConveyMotionPolicy]: under `Rest` none of them
 * plays, and a [DragHint] only loops under `Full`. Every hint takes its motion from a meaning in
 * the [ConveyGrammar], never from a private spring.
 *
 * "Once" here means once per composition and [key]: the hint plays when the element enters the
 * composition and again if it leaves and re-enters (a lazy list scrolling it back in, a screen
 * revisited). For once per session use [conveyPracticedAffordance], which remembers in a
 * [ConveyPracticeRegistry] that the lesson was taught.
 *
 * Affordance types:
 *
 * [None] - no self-revelation, for elements whose affordance is structurally obvious (a text
 *   field, a slider with a visible thumb).
 *
 * [PressHint] - scale down and recover, demonstrating pressability.
 *
 * [SwipeHint] - translate a little along the swipe axis and recover.
 *
 * [DragHint] - a gentle float that implies the element can be grabbed. It repeats under `Full`
 *   motion until the person first touches the element, and plays one cycle under `Economy`.
 *
 * [ExpandHint] - the element breathes slightly larger, implying it can be expanded.
 */
sealed interface ConveyAffordance {
    data object None : ConveyAffordance

    /** [scale] is the pressed size, [delay] the wait in milliseconds before the hint starts. */
    data class PressHint(
        val scale: Float = 0.92f,
        val delay: Long = 400L,
        val meaning: String = "confirm",
    ) : ConveyAffordance

    /** [directionDp] is the travel in dp (a negative value travels toward the start or top). */
    data class SwipeHint(
        val directionDp: Float = 20f,
        val horizontal: Boolean = true,
        val delay: Long = 600L,
        val meaning: String = "reveal",
    ) : ConveyAffordance

    /** [amplitudeDp] is the float's reach in dp, either side of rest. */
    data class DragHint(
        val amplitudeDp: Float = 4f,
        val meaning: String = "reveal",
    ) : ConveyAffordance

    data class ExpandHint(
        val scale: Float = 1.06f,
        val delay: Long = 500L,
        val meaning: String = "reveal",
    ) : ConveyAffordance
}

/**
 * Applies a [ConveyAffordance] to a composable.
 *
 * The [key] parameter controls when the hint replays: when it changes the element treats itself as
 * new and plays the hint again. That suits a persistent element that takes on a new role, such as
 * a button that becomes the primary action on the next step of a flow.
 *
 * ```kotlin
 * FloatingActionButton(
 *     modifier = Modifier.conveyAffordance(ConveyAffordance.PressHint(delay = 800L)),
 *     onClick = { openCompose() }
 * )
 * ```
 *
 * @param grammar the vocabulary for the hint's meaning, or null for [LocalConveyGrammar].
 * @param motion the ceiling on unprompted motion, or null for [rememberConveyMotionPolicy].
 * @param onTaught called once when a finite hint finishes in full, or when the person touches a
 *   [ConveyAffordance.DragHint] element; this is the hook [conveyPracticedAffordance] records
 *   "already taught" through. A hint cut short by leaving composition does not call it.
 */
@Stable
fun Modifier.conveyAffordance(
    affordance: ConveyAffordance,
    key: Any = Unit,
    grammar: ConveyGrammar? = null,
    motion: ConveyMotionPolicy? = null,
    onTaught: (() -> Unit)? = null,
): Modifier = when (affordance) {
    ConveyAffordance.None -> this
    is ConveyAffordance.PressHint -> composed {
        val spec = (grammar ?: LocalConveyGrammar.current)[affordance.meaning]
        val policy = motion ?: rememberConveyMotionPolicy()
        val taught = rememberUpdatedState(onTaught)
        val scale = remember { Animatable(1f) }
        LaunchedEffect(key, policy) {
            if (!policy.allowsMotion) return@LaunchedEffect
            delay(affordance.delay)
            scale.animateTo(affordance.scale, animationSpec = spec)
            scale.animateTo(1f, animationSpec = spec)
            taught.value?.invoke()
        }
        Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
    }
    is ConveyAffordance.ExpandHint -> composed {
        val spec = (grammar ?: LocalConveyGrammar.current)[affordance.meaning]
        val policy = motion ?: rememberConveyMotionPolicy()
        val taught = rememberUpdatedState(onTaught)
        val scale = remember { Animatable(1f) }
        LaunchedEffect(key, policy) {
            if (!policy.allowsMotion) return@LaunchedEffect
            delay(affordance.delay)
            scale.animateTo(affordance.scale, animationSpec = spec)
            scale.animateTo(1f, animationSpec = spec)
            taught.value?.invoke()
        }
        Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
    }
    is ConveyAffordance.SwipeHint -> composed {
        val spec = (grammar ?: LocalConveyGrammar.current)[affordance.meaning]
        val policy = motion ?: rememberConveyMotionPolicy()
        val taught = rememberUpdatedState(onTaught)
        val offset = remember { Animatable(0f) }
        LaunchedEffect(key, policy) {
            if (!policy.allowsMotion) return@LaunchedEffect
            delay(affordance.delay)
            offset.animateTo(affordance.directionDp, animationSpec = spec)
            offset.animateTo(0f, animationSpec = spec)
            taught.value?.invoke()
        }
        // The offset is in dp, so it is converted here where the density is known.
        Modifier.graphicsLayer {
            val px = offset.value.dp.toPx()
            if (affordance.horizontal) translationX = px else translationY = px
        }
    }
    is ConveyAffordance.DragHint -> composed {
        val spec = (grammar ?: LocalConveyGrammar.current)[affordance.meaning]
        val policy = motion ?: rememberConveyMotionPolicy()
        val taught = rememberUpdatedState(onTaught)
        var interacted by remember(key) { mutableStateOf(false) }
        val offset = remember { Animatable(0f) }
        LaunchedEffect(key, policy, interacted) {
            if (interacted) {
                offset.animateTo(0f, animationSpec = spec)
                return@LaunchedEffect
            }
            if (!policy.allowsMotion) return@LaunchedEffect
            do {
                offset.animateTo(affordance.amplitudeDp, animationSpec = spec)
                offset.animateTo(-affordance.amplitudeDp, animationSpec = spec)
            } while (policy.allowsLoops)
            offset.animateTo(0f, animationSpec = spec)
            taught.value?.invoke()
        }
        Modifier
            .graphicsLayer { translationY = offset.value.dp.toPx() }
            // An initial-pass observer sees the touch before a child consumes it, so a clickable
            // child cannot leave the hint floating over a person who has already found it.
            .pointerInput(key) {
                observePresses(
                    onPress = {
                        if (!interacted) {
                            interacted = true
                            taught.value?.invoke()
                        }
                    },
                    onEnd = { },
                )
            }
    }
}

/**
 * Declares an element not operational, so it owes no affordance and no jobs: ground, texture or
 * ornament. This is [conveyEmployment] with `ambient = true`, kept as a named spelling for the
 * affordance side of the contract. An ambient element that also declares jobs is reported by the
 * [ConveySystem]'s violation handler.
 *
 * @param reason why the element is inert; it documents the call site and is not used at runtime.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.conveyInert(reason: String = ""): Modifier = conveyEmployment(ambient = true)
