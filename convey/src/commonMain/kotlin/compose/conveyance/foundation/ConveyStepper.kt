package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyPress
import compose.conveyance.tokens.ConveySize
import kotlin.math.roundToInt
import kotlin.math.sign

/** Why a [ConveyStepper] refused a press. Reported through `onRefused`; the caller decides what to say and when. */
enum class ConveyStepRefusal {
    /** The value is already at the bottom of the range and the press asked for fewer. */
    AtMinimum,

    /** The value is already at the top of the range and the press asked for more. */
    AtMaximum,

    /** The stepper was handed [ConveyState.Blocked]; it does not change value until its gate is met. */
    Blocked,
}

/**
 * A numeric control with a minus and a plus. It replaces the disabled "−" at zero and the
 * greyed "+" at the cap: at either limit the press is **refused** (the control shakes and, when
 * you hand it the words, says the limit in place), never dimmed.
 *
 * The number rolls in the direction it was pushed (`navigate`). A change is a write, so the
 * caller usually answers it with [ConveyState.Yielding] while it lands (the control compresses
 * and a bar fills along its bottom edge, `yield`), then [ConveyState.Settled] (one overshoot,
 * `confirm`). The stepper does not own that state: it reports the act by callback and renders
 * the state it is handed, like [ConveyOffer] does with its phase.
 *
 * ```kotlin
 * var qty by remember { mutableIntStateOf(2) }
 * val write = rememberConveyStateController()
 * val scope = rememberCoroutineScope()
 *
 * ConveyStepper(
 *     value = qty,
 *     onValueChange = { next -> scope.launch { write.yieldWhile { qty = next; api.setQuantity(next) } } },
 *     state = write.state,
 *     range = 0..5,
 *     labels = ConveyLabels(refused = "Five is the most per order."),
 *     onRefused = { scope.launch { write.refuse() } },
 * )
 * ```
 *
 * Step arithmetic is pure and unit-tested (`stepperResolve`): a step that would overshoot a limit
 * lands on the limit, a press while already on the limit is refused, and nothing wraps or
 * overflows. While the state is [ConveyState.Yielding] presses are ignored (the write is in
 * flight); while [ConveyState.Blocked] they are refused with [ConveyStepRefusal.Blocked].
 *
 * **Accessibility.** The buttons are 48 dp targets with [Role.Button] and the labels
 * [decreaseLabel]/[increaseLabel], and answer Enter and Space. The value is a polite live region
 * exposing `progressBarRangeInfo` and a `stateDescription` that carries the Blocked/Refused reason
 * (and the Yielding/Settled label, if given). The message is also its own live region.
 *
 * **Verification.** Compiled for desktop and the logic is unit-tested. Rendering and motion have
 * not been checked visually, and the semantics have not been tested against a screen reader.
 *
 * @param value The current value. The stepper never stores it; it asks for changes through [onValueChange].
 * @param onValueChange Called with the next value when a press lands. Not called for a refused or ignored press.
 * @param modifier Applied to the whole control, message included.
 * @param state The state to render. [ConveyState.Yielding]/[ConveyState.Settled]/[ConveyState.Refused]
 *   are the ones a caller normally drives; [ConveyState.Blocked] leans and refuses every press.
 * @param labels Words per state. Only `blocked` and `refused` are shown (as the in-place message; `refused`
 *   falls back to `blocked`). `yielding` and `settled` are spoken, not shown. `rest` is not used.
 * @param style Tone (the yield bar), shape (the control corners) and density.
 * @param grammar Motion vocabulary: `navigate` for the roll, `yield` for the bar, `reveal` for the message.
 * @param range Inclusive limits. Must not be empty.
 * @param step How far one press moves the value. Must be positive.
 * @param onRefused Called when a press is refused, with the reason. Typically answered by showing
 *   [ConveyState.Refused] with the matching [labels].
 * @param valueText How a value is written, for the display and for assistive technology.
 * @param decreaseLabel Accessibility label of the minus button.
 * @param increaseLabel Accessibility label of the plus button.
 */
@Composable
fun ConveyStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    range: IntRange = 0..10,
    step: Int = 1,
    onRefused: (ConveyStepRefusal) -> Unit = {},
    valueText: (Int) -> String = { it.toString() },
    decreaseLabel: String = "Fewer",
    increaseLabel: String = "More",
) {
    val palette = style.palette
    require(step > 0) { "ConveyStepper: step must be positive, was $step." }
    require(!range.isEmpty()) { "ConveyStepper: range must not be empty, was $range." }

    val shape = style.shape.control
    val accent = style.tone.accent
    val message = stepperMessage(state, labels)
    val yieldFraction = rememberStepperYieldFraction(state == ConveyState.Yielding, grammar)

    val press = { direction: Int ->
        when (val outcome = stepperResolve(state, value, direction, step, range)) {
            is StepperOutcome.Land -> onValueChange(outcome.value)
            is StepperOutcome.Refuse -> onRefused(outcome.reason)
            StepperOutcome.Ignore -> Unit
        }
    }

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .conveyEmploymentOf(
                    declared = setOf(ConveyJob.Report, ConveyJob.Progress, ConveyJob.Confirm),
                    derived = setOf(ConveyJob.Invite),
                    ambient = false,
                )
                .conveyStateMotion(state, lean = 6.dp, yieldFill = Color.Transparent, grammar = grammar)
                .clip(shape)
                .background(palette.surfaceContainerHigh)
                .drawWithContent {
                    drawContent()
                    val fraction = yieldFraction.value.coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        val barHeight = 4.dp.toPx()
                        drawYieldFill(accent, fraction, top = size.height - barHeight, height = barHeight)
                    }
                }
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StepperButton(plus = false, label = decreaseLabel, shape = shape, grammar = grammar) { press(-1) }
            RollingNumber(
                value = value,
                valueText = valueText,
                range = range,
                step = step,
                description = stepperDescription(valueText(value), state, labels),
                grammar = grammar,
            )
            StepperButton(plus = true, label = increaseLabel, shape = shape, grammar = grammar) { press(1) }
        }
        StepperMessage(message = message, grammar = grammar)
    }
}

// -- Pure logic ---------------------------------------------------------------------------------

/** What a press on a stepper button amounts to. */
internal sealed interface StepperOutcome {
    /** The press lands: the value becomes [value]. */
    data class Land(val value: Int) : StepperOutcome

    /** The press is refused for [reason]. */
    data class Refuse(val reason: ConveyStepRefusal) : StepperOutcome

    /** The press does nothing (a write is in flight, or the element is gone). */
    data object Ignore : StepperOutcome
}

/**
 * Decides a press. [direction] is `-1` (fewer) or `1` (more). A step that would pass a limit lands
 * on the limit; a press while already at (or past, in that direction) the limit is refused.
 * Arithmetic is done in `Long`, so a huge [step] or a value near `Int.MAX_VALUE` cannot wrap.
 */
internal fun stepperResolve(
    state: ConveyState,
    value: Int,
    direction: Int,
    step: Int,
    range: IntRange,
): StepperOutcome {
    require(direction == -1 || direction == 1) { "direction must be -1 or 1, was $direction." }
    require(step > 0) { "step must be positive, was $step." }
    require(!range.isEmpty()) { "range must not be empty." }
    return when (state) {
        ConveyState.Yielding, ConveyState.Residue -> StepperOutcome.Ignore
        ConveyState.Blocked -> StepperOutcome.Refuse(ConveyStepRefusal.Blocked)
        else -> when {
            direction > 0 && value >= range.last -> StepperOutcome.Refuse(ConveyStepRefusal.AtMaximum)
            direction < 0 && value <= range.first -> StepperOutcome.Refuse(ConveyStepRefusal.AtMinimum)
            else -> {
                val target = value.toLong() + direction.toLong() * step.toLong()
                StepperOutcome.Land(target.coerceIn(range.first.toLong(), range.last.toLong()).toInt())
            }
        }
    }
}

/** `1` when the number should roll up (it grew), `-1` when it should roll down, `0` when it did not change. */
internal fun stepperRollDirection(from: Int, to: Int): Int = sign((to.toLong() - from.toLong()).toDouble()).toInt()

/** The words shown in place under the control: only Blocked and Refused say anything. */
internal fun stepperMessage(state: ConveyState, labels: ConveyLabels): String? = when (state) {
    ConveyState.Blocked -> labels.blocked
    ConveyState.Refused -> labels.refused ?: labels.blocked
    else -> null
}?.takeIf { it.isNotBlank() }

/** What assistive technology hears for the value: the number, then why, or what is happening. */
internal fun stepperDescription(valueText: String, state: ConveyState, labels: ConveyLabels): String {
    val extra = when (state) {
        ConveyState.Blocked, ConveyState.Refused -> stepperMessage(state, labels)
        ConveyState.Yielding -> labels.yielding
        ConveyState.Settled -> labels.settled
        else -> null
    }?.takeIf { it.isNotBlank() }
    return if (extra == null) valueText else "$valueText. $extra"
}

/** Discrete positions between the ends of [range] when moving by [step], for `ProgressBarRangeInfo.steps`. */
internal fun stepperRangeSteps(range: IntRange, step: Int): Int {
    require(step > 0) { "step must be positive, was $step." }
    if (range.isEmpty()) return 0
    val span = range.last.toLong() - range.first.toLong()
    return (span / step - 1).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}

// -- Pieces -------------------------------------------------------------------------------------

/**
 * The bar that fills along a yielding element's bottom edge: 0 until [active], then 0 to 1 over the
 * grammar's `yield` meaning, then held. Shared by [ConveyStepper] and [ConveyRail] so both read the
 * same meaning the same way. Read `.value` in a draw scope so the fill does not recompose.
 */
@Composable
internal fun rememberStepperYieldFraction(active: Boolean, grammar: ConveyGrammar): State<Float> {
    val fraction = remember { Animatable(0f) }
    val spec by rememberUpdatedState(grammar["yield"])
    LaunchedEffect(active) {
        if (active) {
            fraction.snapTo(0f)
            fraction.animateTo(1f, spec)
        } else {
            fraction.snapTo(0f)
        }
    }
    return fraction.asState()
}

@Composable
private fun StepperButton(
    plus: Boolean,
    label: String,
    shape: Shape,
    grammar: ConveyGrammar,
    onPress: () -> Unit,
) {
    val palette = LocalConveyStyle.current.palette
    Box(
        modifier = Modifier
            .notATabStop().conveyPress(grammar = grammar, onClick = onPress)
            .stepperActivateOnKey(onPress)
            .conveyFocusRing(shape, palette.onSurface, grammar)
            .focusable()
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = label
                onClick(label = label) {
                    onPress()
                    true
                }
            }
            .size(ConveySize.Component.MinTouchTarget)
            .clip(shape)
            .background(palette.surface)
            .drawBehind {
                val half = 6.dp.toPx()
                val stroke = 2.dp.toPx()
                val c = Offset(size.width / 2f, size.height / 2f)
                drawLine(palette.onSurface, Offset(c.x - half, c.y), Offset(c.x + half, c.y), stroke, StrokeCap.Round)
                if (plus) {
                    drawLine(palette.onSurface, Offset(c.x, c.y - half), Offset(c.x, c.y + half), stroke, StrokeCap.Round)
                }
            },
    )
}

/** Enter, NumPadEnter and Space activate on key-up (so holding the key is not a burst of presses). */
private fun Modifier.stepperActivateOnKey(onActivate: () -> Unit): Modifier = onKeyEvent { event ->
    val activates = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
    if (activates) {
        if (event.type == KeyEventType.KeyUp) onActivate()
        true
    } else {
        false
    }
}

@Composable
private fun RollingNumber(
    value: Int,
    valueText: (Int) -> String,
    range: IntRange,
    step: Int,
    description: String,
    grammar: ConveyGrammar,
) {
    val palette = LocalConveyStyle.current.palette
    var shown by remember { mutableIntStateOf(value) }
    var from by remember { mutableIntStateOf(value) }
    var direction by remember { mutableIntStateOf(0) }
    val roll = remember { Animatable(1f) }
    val navigate by rememberUpdatedState(grammar["navigate"])

    LaunchedEffect(value) {
        if (value != shown) {
            from = shown
            direction = stepperRollDirection(shown, value)
            shown = value
            roll.snapTo(0f)
            roll.animateTo(1f, navigate)
        }
    }

    val numberStyle = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Black)
    val rangeInfo = ProgressBarRangeInfo(
        current = value.coerceIn(range.first, range.last).toFloat(),
        range = range.first.toFloat()..range.last.toFloat(),
        steps = stepperRangeSteps(range, step),
    )

    Box(
        modifier = Modifier
            .size(width = 76.dp, height = ConveySize.Component.MinTouchTarget)
            .clipToBounds()
            .clearAndSetSemantics {
                contentDescription = valueText(value)
                stateDescription = description
                liveRegion = LiveRegionMode.Polite
                progressBarRangeInfo = rangeInfo
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = valueText(from),
            style = numberStyle,
            color = palette.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.graphicsLayer {
                translationY = -direction * size.height * roll.value
                alpha = (1f - roll.value).coerceIn(0f, 1f)
            },
        )
        Text(
            text = valueText(shown),
            style = numberStyle,
            color = palette.onSurface,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.graphicsLayer {
                translationY = direction * size.height * (1f - roll.value)
                alpha = if (direction == 0) 1f else roll.value.coerceIn(0f, 1f)
            },
        )
    }
}

@Composable
private fun StepperMessage(message: String?, grammar: ConveyGrammar) {
    val palette = LocalConveyStyle.current.palette
    val reveal by animateFloatAsState(
        targetValue = if (message != null) 1f else 0f,
        animationSpec = grammar["reveal"],
        label = "ConveyStepper.message",
    )
    // Keep the words while the message collapses, so it does not empty before it has gone.
    var lastMessage by remember { mutableStateOf("") }
    LaunchedEffect(message) { if (message != null) lastMessage = message }

    if (message != null || reveal > 0f) {
        Box(modifier = Modifier.stepperReveal(reveal)) {
            Text(
                text = message ?: lastMessage,
                style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                color = palette.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clearAndSetSemantics {
                        contentDescription = message ?: lastMessage
                        liveRegion = LiveRegionMode.Polite
                    },
            )
        }
    }
}

/** Collapses to [t] of its natural height and fades with it. [t] may overshoot above 1 (a spring); it is held to 0..1. */
private fun Modifier.stepperReveal(t: Float): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height * t.coerceIn(0f, 1f)).roundToInt()
        layout(placeable.width, height) { placeable.placeRelative(0, 0) }
    }
    .clipToBounds()
    .graphicsLayer { alpha = t.coerceIn(0f, 1f) }
