package compose.conveyance

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Transform composables: the physical language of interaction.
 *
 * These are not animations for their own sake. Each transform communicates something:
 *
 * Scale on press -> "I received your input"
 * Lift on hover  -> "I can be interacted with"
 * Rotate hint    -> "I have an orientation or direction"
 * Scale in       -> "I am new here: notice me, then I'll be quiet"
 *
 * The Manifesto says: "Shape/Morphing: use varied forms to direct focus without literal arrows."
 * Transform is how shape becomes dynamic. Static shape is vocabulary. Transform is syntax.
 *
 * All transforms use the ambient [ConveyGrammar] by default. Override `grammar` only when a
 * specific UI element needs isolated motion behavior, for example an element that uses "delight"
 * motion independent of the surface's default timing.
 *
 * Transforms that respond to the pointer (press, hover) change instantly under
 * [ConveyMotionPolicy.Rest]; the entrances ([ConveyTransformScope.scaleIn],
 * [ConveyTransformScope.slideIn]) start in their final state.
 */

/**
 * DSL entry point for composing multiple transforms.
 *
 * ```kotlin
 * Button(
 *     modifier = Modifier.conveyTransform {
 *         Modifier.scaleOnPress().liftOnHover(elevation = 8.dp)
 *     }
 * )
 * ```
 *
 * @param grammar the vocabulary for every transform in [block], or null for [LocalConveyGrammar].
 */
fun Modifier.conveyTransform(
    grammar: ConveyGrammar? = null,
    block: @Composable ConveyTransformScope.() -> Modifier,
): Modifier = composed {
    val scope = ConveyTransformScope(grammar ?: LocalConveyGrammar.current)
    this.then(scope.block())
}

@Stable
class ConveyTransformScope(private val grammar: ConveyGrammar) {

    /**
     * Scale down on press, recover on release.
     *
     * Both moves run through the grammar's [recoveryMeaning] spring; the overshoot on release tells
     * the user their touch was received. The spring does not just restore scale: it confirms.
     * The pointer is observed, not consumed, so a click on the same element still works.
     *
     * @param pressedScale Scale at peak press. Default 0.94f.
     * @param recoveryMeaning Which grammar entry drives the press and the recovery.
     */
    @Composable
    fun Modifier.scaleOnPress(
        pressedScale: Float = 0.94f,
        recoveryMeaning: String = "confirm",
    ): Modifier = composed {
        val spec = grammar[recoveryMeaning]
        val policy = rememberConveyMotionPolicy()
        val scale = remember { Animatable(1f) }
        var pressed by remember { mutableStateOf(false) }

        LaunchedEffect(pressed, policy, pressedScale, spec) {
            val target = if (pressed) pressedScale else 1f
            if (policy.allowsMotion) scale.animateTo(target, spec) else scale.snapTo(target)
        }

        Modifier
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .pointerInput(Unit) {
                observePresses(onPress = { pressed = true }, onEnd = { pressed = false })
            }
    }

    /**
     * Translate upward and scale up while the pointer hovers.
     *
     * Physical lift communicates that the element is above the surface and can be engaged: the
     * digital equivalent of a card rising from a table. It draws no shadow of its own; pair it
     * with an elevation change if the surface has one. Touch has no hover, so this only responds
     * to a mouse or stylus.
     *
     * @param elevation How far to translate upward at peak hover.
     * @param scaleUp How much to scale up at peak hover.
     * @param meaning Grammar entry for the lift animation.
     */
    @Composable
    fun Modifier.liftOnHover(
        elevation: Dp = 8.dp,
        scaleUp: Float = 1.03f,
        meaning: String = "reveal",
    ): Modifier = composed {
        val spec = grammar[meaning]
        val policy = rememberConveyMotionPolicy()
        val source = remember { MutableInteractionSource() }
        val hovered by source.collectIsHoveredAsState()
        val progress = remember { Animatable(0f) }

        LaunchedEffect(hovered, policy, spec) {
            val target = if (hovered) 1f else 0f
            if (policy.allowsMotion) progress.animateTo(target, spec) else progress.snapTo(target)
        }

        Modifier
            .graphicsLayer {
                // Dp is converted here, where the density is known.
                translationY = -elevation.toPx() * progress.value
                val scale = 1f + (scaleUp - 1f) * progress.value
                scaleX = scale
                scaleY = scale
            }
            .hoverable(source)
    }

    /**
     * Rotate by [degrees] while the pointer hovers.
     *
     * Useful for icon buttons, directional indicators, and decorative accents that should respond
     * to proximity. The rotation implies directionality or liveliness.
     *
     * @param degrees Rotation at peak hover. Positive = clockwise.
     * @param meaning Grammar entry for the rotation animation.
     */
    @Composable
    fun Modifier.rotateOnHover(
        degrees: Float = 8f,
        meaning: String = "reveal",
    ): Modifier = composed {
        val spec = grammar[meaning]
        val policy = rememberConveyMotionPolicy()
        val source = remember { MutableInteractionSource() }
        val hovered by source.collectIsHoveredAsState()
        val progress = remember { Animatable(0f) }

        LaunchedEffect(hovered, policy, spec) {
            val target = if (hovered) 1f else 0f
            if (policy.allowsMotion) progress.animateTo(target, spec) else progress.snapTo(target)
        }

        Modifier
            .graphicsLayer { rotationZ = degrees * progress.value }
            .hoverable(source)
    }

    /**
     * Scale and fade in from [initialScale] to 1f on first composition.
     *
     * New elements should announce their presence, then become quiet. This animates once, on
     * entry. It does not repeat and it does not pulse. Under [ConveyMotionPolicy.Rest] the element
     * is simply there.
     *
     * @param initialScale Starting scale. 0.85f gives a "grow in" feel.
     * @param initialAlpha Starting opacity.
     * @param meaning Grammar entry for the reveal animation.
     */
    @Composable
    fun Modifier.scaleIn(
        initialScale: Float = 0.85f,
        initialAlpha: Float = 0f,
        meaning: String = "reveal",
    ): Modifier = composed {
        val spec = grammar[meaning]
        val animate = rememberConveyMotionPolicy().allowsMotion
        val scale = remember { Animatable(if (animate) initialScale else 1f) }
        val alpha = remember { Animatable(if (animate) initialAlpha else 1f) }

        LaunchedEffect(Unit) {
            coroutineScope {
                launch { scale.animateTo(1f, spec) }
                launch { alpha.animateTo(1f, spec) }
            }
        }

        Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            this.alpha = alpha.value
        }
    }

    /**
     * Translate in from [offsetDp] on the specified axis.
     *
     * Content that slides in carries spatial information: it came from somewhere. "Navigate"
     * transitions use this: the new screen slides in from the direction of the navigation
     * hierarchy. Under [ConveyMotionPolicy.Rest] the element is simply there.
     *
     * @param offsetDp Starting translation in dp. Positive = from right (horizontal) or bottom (vertical).
     * @param horizontal If true, translates along X. If false, along Y.
     * @param meaning Grammar entry. Should be "navigate" for navigation transitions.
     */
    @Composable
    fun Modifier.slideIn(
        offsetDp: Float = 32f,
        horizontal: Boolean = false,
        meaning: String = "navigate",
    ): Modifier = composed {
        val spec = grammar[meaning]
        val animate = rememberConveyMotionPolicy().allowsMotion
        val offset = remember { Animatable(if (animate) offsetDp else 0f) }

        LaunchedEffect(Unit) { offset.animateTo(0f, spec) }

        // The offset is in dp and the layer works in pixels, so convert where the density is known.
        Modifier.graphicsLayer {
            val px = offset.value.dp.toPx()
            if (horizontal) translationX = px else translationY = px
        }
    }
}
