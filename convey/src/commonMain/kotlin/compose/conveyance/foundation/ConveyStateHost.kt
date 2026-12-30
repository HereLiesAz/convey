package compose.conveyance.foundation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.conveyance.*
import compose.conveyance.tokens.*

/**
 * A single element that is multiple things over time.
 *
 * This is the central primitive of Resourceful Minimalism: "One element should transition
 * through multiple states rather than using three separate components."
 *
 * [ConveyStateHost] is not AnimatedContent. AnimatedContent swaps content.
 * [ConveyStateHost] is one persistent entity that BECOMES different things.
 * The user never sees a new element appear — they see the same element transform.
 * That transformation communicates the relationship between states.
 *
 * States are declared upfront as an enum. The host manages transitions between them.
 * Each transition is a morph: shape changes, size changes, color changes, content changes —
 * all driven by the grammar's "morph" meaning unless explicitly overridden.
 *
 * The canonical example: a submit button.
 *
 * ```kotlin
 * enum class SubmitState { Idle, Loading, Success, Error }
 *
 * ConveyStateHost(
 *     state = submitState,
 *     targetShape = if (submitState == SubmitState.Idle) ConveyShape.Large else ConveyShape.Circle,
 *     grammar = grammar,
 *     modifier = Modifier.conveyYield(
 *         if (submitState == SubmitState.Loading) ConveyYield.Indeterminate() else ConveyYield.Idle,
 *     ),
 * ) { state ->
 *     when (state) {
 *         SubmitState.Idle -> Text("Submit")
 *         SubmitState.Loading -> Text("Submitting")
 *         SubmitState.Success -> Icon(Icons.Default.Check, contentDescription = null)
 *         SubmitState.Error -> Text("Try again")
 *     }
 * }
 * ```
 *
 * The button does not disappear when loading starts: it fills and compresses in place
 * ([conveyYield]) instead of being swapped for a spinner. It does not disappear when success
 * happens either: THE BUTTON BECOMES THE CHECKMARK.
 * The user's eye follows a single object through its journey. That is Conveyance.
 *
 * @param state The current state. Changes trigger morphs.
 * @param targetShape Shape to morph toward. Can change with state.
 * @param targetColor Background color to morph toward.
 * @param targetContentColor Content color to morph toward. Unspecified keeps the caller's own
 *   [LocalContentColor], so content the host merely wraps (a row, a label) keeps the colour its
 *   surroundings gave it instead of being repainted.
 * @param targetWidth Width to morph toward. Null means wrap content.
 * @param targetHeight Height to morph toward. Null means wrap content. A move between wrap
 *   content and a fixed height starts from, or lands on, the height the content really had.
 * @param grammar Motion vocabulary. Uses "morph" meaning for shape/color/size transitions.
 * @param modifier Applied outside the clip, so layout, graphics-layer effects and semantics that
 *   should move with the whole element belong here.
 * @param contentModifier Applied after the clip and the fill, so a `clickable` here draws its
 *   press indication inside [targetShape] instead of as a rectangle over a rounded or polygonal
 *   element.
 * @param content Content for the current state, provided with a [ConveyStateScope].
 */
@Composable
fun <S : Any> ConveyStateHost(
    state: S,
    targetShape: Shape = ConveyShape.Medium,
    targetColor: Color = Color.Unspecified,
    targetContentColor: Color = Color.Unspecified,
    targetWidth: Dp? = null,
    targetHeight: Dp? = null,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    content: @Composable ConveyStateScope.(state: S) -> Unit,
) {
    val morphSpec = grammar["morph"]

    val animatedColor by animateColorAsState(
        targetValue = if (targetColor == Color.Unspecified) Color.Transparent else targetColor,
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveyStateHost.color",
    )

    val inheritedContentColor = LocalContentColor.current
    val contentColorState = animateColorAsState(
        targetValue = hostContentColor(targetContentColor, inheritedContentColor),
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveyStateHost.contentColor",
    )
    val animatedContentColor by contentColorState

    val morphShape = rememberAnimatedMorphShape(targetShape, morphSpec)

    val density = LocalDensity.current
    val width = remember { WrapAwareExtent(targetWidth) }
    val height = remember { WrapAwareExtent(targetHeight) }
    LaunchedEffect(targetWidth) { width.retarget(targetWidth, morphSpec, density.density) }
    LaunchedEffect(targetHeight) { height.retarget(targetHeight, morphSpec, density.density) }

    // The scope reads the colour through the state, so `scope.contentColor` is the colour on
    // screen now, not the one the first composition happened to have.
    val scope = remember(grammar, contentColorState) { ConveyStateScope(grammar, contentColorState) }

    val sizeModifier = modifier
        .let { m -> width.applied?.let { m.width(it) } ?: m }
        .let { m -> height.applied?.let { m.height(it) } ?: m }
        .onSizeChanged { size ->
            width.measured(size.width)
            height.measured(size.height)
        }

    Box(
        modifier = sizeModifier
            .clip(morphShape)
            .drawBehind { drawRect(animatedColor) }
            .then(contentModifier),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides animatedContentColor) {
            scope.content(state)
        }
    }
}

/**
 * The content colour a host provides: the one asked for, or [inherited] (the caller's own
 * [LocalContentColor]) when none was.
 */
internal fun hostContentColor(target: Color, inherited: Color): Color =
    if (target.isSpecified) target else inherited

/**
 * One axis of a [ConveyStateHost]'s size. Wrap content has no number to animate from, so the
 * extent the content really had (reported by layout while nothing was applied) stands in for it:
 * a move to a fixed extent starts there and a move back lands there before wrap content resumes.
 */
@Stable
private class WrapAwareExtent(initial: Dp?) {
    private val animation = Animatable(initial?.value ?: 0f)
    private var natural by mutableFloatStateOf(Float.NaN)
    private var clamped by mutableStateOf(initial != null)

    /** The extent to apply now, or null while the content is wrapping. */
    val applied: Dp? get() = if (clamped) animation.value.dp else null

    /** Records the laid-out extent, in pixels, while it is still the content's own. */
    fun measured(px: Int) {
        if (!clamped) natural = px.toFloat()
    }

    suspend fun retarget(target: Dp?, spec: AnimationSpec<Float>, density: Float) {
        if (target != null) {
            if (!clamped) {
                animation.snapTo(if (natural.isNaN()) target.value else natural / density)
                clamped = true
            }
            animation.animateTo(target.value, spec)
        } else if (clamped) {
            if (!natural.isNaN()) animation.animateTo(natural / density, spec)
            clamped = false
        }
    }
}

/**
 * Scope available inside [ConveyStateHost]'s content lambda.
 *
 * Provides access to the current animated content color and the grammar,
 * so content can use grammar-driven animations that stay in sync with the host.
 */
@Stable
class ConveyStateScope internal constructor(
    val grammar: ConveyGrammar,
    private val contentColorState: State<Color>,
) {
    constructor(grammar: ConveyGrammar, contentColor: Color) : this(grammar, mutableStateOf(contentColor))

    /** The content colour on screen now; it follows the host's animation. */
    val contentColor: Color get() = contentColorState.value

    /** Animate a float using a grammar-declared meaning. */
    @Composable
    fun animateFloat(target: Float, meaning: String = "morph"): State<Float> =
        animateFloatAsState(
            targetValue = target,
            animationSpec = grammar[meaning],
            label = "ConveyStateScope.float[$meaning]",
        )
}

// ── Private utilities ────────────────────────────────────────────────────────

private fun AnimationSpec<Float>.toColorSpec(): AnimationSpec<Color> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec<Float> -> snap()
    else -> spring()
}

// ── Standard multi-state composables built on ConveyStateHost ────────────────

private enum class SubmitButtonState { Idle, Loading, Success, Error }

/**
 * A button that morphs through idle → loading → success → idle, or → error and back into work.
 *
 * This is the canonical demonstration of [ConveyStateHost]: one element that IS
 * a button, then IS the work, then IS a checkmark. It never spawns a sibling, and a failure is
 * pressed to try again where it happened. While it works or once it has succeeded a press does
 * nothing; it is never marked disabled, and its state is spoken.
 * The transformation shows the user what their action produced.
 *
 * The user does not see "button disappeared, spinner appeared."
 * The user sees their action acknowledged and fulfilled by the thing they touched.
 * That is Conveyance.
 */
@Composable
fun ConveySubmitButton(
    onClick: () -> Unit,
    isLoading: Boolean,
    isSuccess: Boolean,
    isError: Boolean = false,
    idleColor: Color,
    idleShape: Shape = ConveyShape.Large,
    collapsedShape: Shape = ConveyShape.Circle,
    collapsedSize: Dp = 52.dp,
    idleWidth: Dp = 160.dp,
    idleHeight: Dp = 52.dp,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    idleContent: @Composable () -> Unit,
    loadingContent: @Composable () -> Unit,
    successContent: @Composable () -> Unit,
    errorContent: @Composable () -> Unit = loadingContent,
    modifier: Modifier = Modifier,
) {
    val state = when {
        isError -> SubmitButtonState.Error
        isSuccess -> SubmitButtonState.Success
        isLoading -> SubmitButtonState.Loading
        else -> SubmitButtonState.Idle
    }

    val collapsed = state != SubmitButtonState.Idle
    val accepts = state == SubmitButtonState.Idle || state == SubmitButtonState.Error

    ConveyStateHost(
        state = state,
        targetShape = if (collapsed) collapsedShape else idleShape,
        targetColor = when (state) {
            SubmitButtonState.Error -> LocalConveyStyle.current.palette.error
            else -> idleColor
        },
        targetWidth = if (collapsed) collapsedSize else idleWidth,
        targetHeight = if (collapsed) collapsedSize else idleHeight,
        grammar = grammar,
        modifier = modifier
            .clickable(role = Role.Button) { if (accepts) onClick() }
            .semantics {
                liveRegion = LiveRegionMode.Polite
                stateDescription = when (state) {
                    SubmitButtonState.Idle -> "ready"
                    SubmitButtonState.Loading -> "in progress"
                    SubmitButtonState.Success -> "succeeded"
                    SubmitButtonState.Error -> "failed"
                }
            },
    ) { s ->
        when (s) {
            SubmitButtonState.Idle -> idleContent()
            SubmitButtonState.Loading -> loadingContent()
            SubmitButtonState.Success -> successContent()
            SubmitButtonState.Error -> errorContent()
        }
    }
}
