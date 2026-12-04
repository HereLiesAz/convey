package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.zIndex
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

// ── Public vocabulary ────────────────────────────────────────────────────────

/** The axes a [ConveyScrubField] can be dragged along. */
enum class ConveyScrubAxis { Horizontal, Vertical, Both }

/**
 * Which way a [ConveyScrubField] may be dragged on its axis. [Up] and [Down] restrict the
 * vertical axis and [Left] and [Right] the horizontal one; with [ConveyScrubAxis.Both], the
 * other axis stays bidirectional.
 */
enum class ConveyScrubDirection { Bidirectional, Up, Down, Left, Right }

/** The shape that holds a [ConveyScrubField]'s number. */
enum class ConveyScrubShape { Circle, Square, Rounded }

/**
 * How a [ConveyScrubField] is sized. Either mode yields the same four numbers (field diameter,
 * font size, dot size, line width); see [conveyScrubMetrics].
 */
sealed interface ConveyScrubSize {
    /** The field's [diameter] decides everything: font size, padding, dot size and line width. */
    data class Diameter(val diameter: Dp) : ConveyScrubSize

    /** The [fontSize] and [padding] decide the field's diameter, and the diameter the dot and line. */
    data class Type(val fontSize: TextUnit, val padding: Dp) : ConveyScrubSize
}

/**
 * A [ConveyScrubField]'s colours. The dot and the line that ties it to the field take the
 * [outline] colour when there is an outline, and the [fill] colour when there is not, whether
 * or not the fill is drawn ([tether]).
 *
 * @property showFill Whether [fill] paints the field. Off, the field is see-through, and [fill]
 *   still colours the dot and line when there is no outline.
 * @property showOutline Whether [outline] strokes the field's edge, at the line's width.
 */
@Immutable
data class ConveyScrubColors(
    val text: Color,
    val fill: Color,
    val outline: Color,
    val showFill: Boolean = true,
    val showOutline: Boolean = false,
) {
    /** The colour of the dot and the line. */
    val tether: Color get() = if (showOutline) outline else fill
}

// ── Pure logic (internal, unit-tested in commonTest) ─────────────────────────

/** The field's measurements, all derived from one [ConveyScrubSize]. */
internal data class ConveyScrubMetrics(
    val diameter: Dp,
    val fontSize: TextUnit,
    val padding: Dp,
    val dot: Dp,
    val line: Dp,
)

/** Font size as a share of the diameter, in [ConveyScrubSize.Diameter] mode. */
internal const val ConveyScrubFontRatio: Float = 0.4f

/** The text line's height as a multiple of its font size. Padding fills the rest of the diameter. */
internal const val ConveyScrubLineHeight: Float = 1.25f

/** The dot's diameter as a share of the field's. */
internal const val ConveyScrubDotRatio: Float = 0.3f

/** The line's width as a share of the field's diameter, never thinner than 1 dp. */
internal const val ConveyScrubLineRatio: Float = 0.05f

/** How long the dot stays where the finger left it before it springs home, in milliseconds. */
internal const val ConveyScrubLingerMillis: Long = 120L

/**
 * Every measurement of a field sized by [size]. In [ConveyScrubSize.Diameter] mode the font is
 * [ConveyScrubFontRatio] of the diameter (a fixed physical size, so the person's font scale does
 * not change it: the diameter was the request) and the padding is what is left around one line.
 * In [ConveyScrubSize.Type] mode the font is the request (font scale applies) and the diameter
 * is one line plus the padding on both sides. Either way the dot is [ConveyScrubDotRatio] and the
 * line [ConveyScrubLineRatio] of the diameter.
 */
internal fun conveyScrubMetrics(size: ConveyScrubSize, density: Density): ConveyScrubMetrics = with(density) {
    when (size) {
        is ConveyScrubSize.Diameter -> {
            require(size.diameter > 0.dp) { "ConveyScrubSize.Diameter: diameter must be positive, was ${size.diameter}." }
            val fontDp = size.diameter * ConveyScrubFontRatio
            val padding = (size.diameter - fontDp * ConveyScrubLineHeight) / 2
            ConveyScrubMetrics(
                diameter = size.diameter,
                fontSize = fontDp.toSp(),
                padding = padding,
                dot = size.diameter * ConveyScrubDotRatio,
                line = max(1f, size.diameter.value * ConveyScrubLineRatio).dp,
            )
        }
        is ConveyScrubSize.Type -> {
            require(size.fontSize.isSpecified && size.fontSize.value > 0f) {
                "ConveyScrubSize.Type: fontSize must be a positive size, was ${size.fontSize}."
            }
            require(size.padding >= 0.dp) { "ConveyScrubSize.Type: padding must not be negative, was ${size.padding}." }
            val diameter = size.fontSize.toDp() * ConveyScrubLineHeight + size.padding * 2
            ConveyScrubMetrics(
                diameter = diameter,
                fontSize = size.fontSize,
                padding = size.padding,
                dot = diameter * ConveyScrubDotRatio,
                line = max(1f, diameter.value * ConveyScrubLineRatio).dp,
            )
        }
    }
}

/** Whether [direction] restricts an axis [axis] lets the field move on. A direction for an axis the field cannot move on is a contradiction. */
internal fun conveyScrubCompatible(axis: ConveyScrubAxis, direction: ConveyScrubDirection): Boolean = when (direction) {
    ConveyScrubDirection.Bidirectional -> true
    ConveyScrubDirection.Up, ConveyScrubDirection.Down -> axis != ConveyScrubAxis.Horizontal
    ConveyScrubDirection.Left, ConveyScrubDirection.Right -> axis != ConveyScrubAxis.Vertical
}

/** [offset] with the components [axis] does not move on removed. */
internal fun conveyScrubProject(offset: Offset, axis: ConveyScrubAxis): Offset = Offset(
    x = if (axis == ConveyScrubAxis.Vertical) 0f else offset.x,
    y = if (axis == ConveyScrubAxis.Horizontal) 0f else offset.y,
)

/**
 * A drag of [offset] (screen coordinates: +y is down) as the field may take it: projected onto
 * [axis], then with the half of the restricted axis that [direction] forbids clamped to zero.
 */
internal fun conveyScrubConstrain(offset: Offset, axis: ConveyScrubAxis, direction: ConveyScrubDirection): Offset {
    val p = conveyScrubProject(offset, axis)
    return when (direction) {
        ConveyScrubDirection.Bidirectional -> p
        ConveyScrubDirection.Left -> Offset(min(p.x, 0f), p.y)
        ConveyScrubDirection.Right -> Offset(max(p.x, 0f), p.y)
        ConveyScrubDirection.Up -> Offset(p.x, min(p.y, 0f))
        ConveyScrubDirection.Down -> Offset(p.x, max(p.y, 0f))
    }
}

/** How far a constrained drag moves the value, in the drag's units: right and up count up, left and down count down. */
internal fun conveyScrubTravel(constrained: Offset): Float = constrained.x - constrained.y

/**
 * [raw] clamped into [range] and, when [step] is positive, snapped to the nearest multiple of
 * [step] from the range's start. NaN reads as the range's start.
 */
internal fun conveyScrubResolve(raw: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float {
    if (raw.isNaN()) return range.start
    val clamped = raw.coerceIn(range.start, range.endInclusive)
    if (step <= 0f) return clamped
    val n = ((clamped - range.start) / step).roundToInt()
    return (range.start + n * step).coerceIn(range.start, range.endInclusive)
}

/** The value a drag of [constrainedDp] (already constrained, in dp) from [start] asks for. */
internal fun conveyScrubValueFor(
    start: Float,
    constrainedDp: Offset,
    valuePerDp: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
): Float = conveyScrubResolve(start + conveyScrubTravel(constrainedDp) * valuePerDp, range, step)

/** Whether [direction] lets the value move from [from] to [to]: a single direction moves it only the way its drag does. */
internal fun conveyScrubAllows(direction: ConveyScrubDirection, from: Float, to: Float): Boolean = when (direction) {
    ConveyScrubDirection.Bidirectional -> true
    ConveyScrubDirection.Up, ConveyScrubDirection.Right -> to >= from
    ConveyScrubDirection.Down, ConveyScrubDirection.Left -> to <= from
}

/**
 * How many decimals a value with [step] needs: the step's own decimals (at most 6), or 2 for a
 * continuous field.
 */
internal fun conveyScrubDecimals(step: Float): Int {
    if (step <= 0f) return 2
    for (d in 0..6) {
        val scaled = step * 10f.pow(d)
        if (abs(scaled - scaled.roundToInt()) < 1e-3f) return d
    }
    return 6
}

/**
 * How many decimals the `start + n * step` grid needs: the more precise of [step]'s
 * ([conveyScrubDecimals]) and [rangeStart]'s own (at most 6). A range starting at 0.5 with a step
 * of 1 holds 1.5, which the step's 0 decimals would show as "2" and a commit would then read as 2.5.
 */
internal fun conveyScrubGridDecimals(rangeStart: Float, step: Float): Int {
    val origin = abs(rangeStart)
    if (!origin.isFinite() || origin == 0f) return conveyScrubDecimals(step)
    return max(conveyScrubDecimals(step), conveyScrubDecimals(origin))
}

/** Whether a press that has travelled [total] (px) is a scrub, someone else's gesture, or not yet either. */
internal enum class ConveyScrubSlop { Waiting, Scrub, Elsewhere }

/**
 * Reads [total] against [slop] along the axes [axis] moves on. A Horizontal field claims the press
 * once it travels [slop] sideways, and leaves it ([ConveyScrubSlop.Elsewhere]) when it travels
 * [slop] up or down first, so a scrolling parent keeps a perpendicular swipe. A Both field claims
 * any travel past [slop].
 */
internal fun conveyScrubSlop(total: Offset, axis: ConveyScrubAxis, slop: Float): ConveyScrubSlop {
    val along = when (axis) {
        ConveyScrubAxis.Horizontal -> abs(total.x)
        ConveyScrubAxis.Vertical -> abs(total.y)
        ConveyScrubAxis.Both -> total.getDistance()
    }
    if (along > slop) return ConveyScrubSlop.Scrub
    val across = when (axis) {
        ConveyScrubAxis.Horizontal -> abs(total.y)
        ConveyScrubAxis.Vertical -> abs(total.x)
        ConveyScrubAxis.Both -> 0f
    }
    return if (across > slop) ConveyScrubSlop.Elsewhere else ConveyScrubSlop.Waiting
}

/** [value] written with [decimals] places, trailing zeros (and a bare point) removed, and no "-0". */
internal fun conveyScrubFormat(value: Float, decimals: Int): String {
    var factor = 1L
    repeat(decimals.coerceIn(0, 9)) { factor *= 10L }
    val units = kotlin.math.round(value.toDouble() * factor).toLong()
    val whole = abs(units) / factor
    val fraction = (abs(units) % factor).toString().padStart(decimals, '0').trimEnd('0')
    val sign = if (units < 0) "-" else ""
    return if (fraction.isEmpty()) "$sign$whole" else "$sign$whole.$fraction"
}

/** The keys that move a focused field. */
internal enum class ConveyScrubKey { Left, Right, Up, Down, PageUp, PageDown }

/**
 * How many steps [key] moves a field: an arrow moves one along an axis the field may move on
 * (right and up count up), Page Up/Down ten up or down. Zero when the axis or direction forbids it.
 */
internal fun conveyScrubKeySteps(key: ConveyScrubKey, axis: ConveyScrubAxis, direction: ConveyScrubDirection): Float {
    val arrow = when (key) {
        ConveyScrubKey.Left -> Offset(-1f, 0f)
        ConveyScrubKey.Right -> Offset(1f, 0f)
        ConveyScrubKey.Up -> Offset(0f, -1f)
        ConveyScrubKey.Down -> Offset(0f, 1f)
        ConveyScrubKey.PageUp -> return if (conveyScrubAllows(direction, 0f, 1f)) 10f else 0f
        ConveyScrubKey.PageDown -> return if (conveyScrubAllows(direction, 0f, -1f)) -10f else 0f
    }
    return conveyScrubTravel(conveyScrubConstrain(arrow, axis, direction))
}

/** Reads typed text as a number: trims it, takes a comma as the decimal point, and answers null for anything else. */
internal fun conveyScrubParse(text: String): Float? {
    val t = text.trim().replace(',', '.')
    if (t.isEmpty()) return null
    return t.toFloatOrNull()?.takeIf { it.isFinite() }
}

/** What committing typed text does. */
internal sealed interface ConveyScrubCommit {
    /** Take [value]. */
    data class Accept(val value: Float) : ConveyScrubCommit

    /** The text is not a number, or asks the value to move the way the field may not: refuse in place. */
    data object Refuse : ConveyScrubCommit
}

/**
 * Decides what typed [text] does to a field at [current]. A number is resolved against [range]
 * and [step]; one that would move against [direction] is refused, as is text that is not a number.
 */
internal fun conveyScrubCommit(
    text: String,
    current: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    direction: ConveyScrubDirection,
    parse: (String) -> Float?,
): ConveyScrubCommit {
    val parsed = parse(text) ?: return ConveyScrubCommit.Refuse
    val resolved = conveyScrubResolve(parsed, range, step)
    if (!conveyScrubAllows(direction, current, resolved)) return ConveyScrubCommit.Refuse
    return ConveyScrubCommit.Accept(resolved)
}

/** The shape a [ConveyScrubShape] draws with, for a field whose diameter is [diameter]. */
internal fun conveyScrubOutlineShape(shape: ConveyScrubShape, diameter: Dp): Shape = when (shape) {
    ConveyScrubShape.Circle -> CircleShape
    ConveyScrubShape.Square -> RectangleShape
    ConveyScrubShape.Rounded -> RoundedCornerShape(diameter * 0.25f)
}

// ── The element ──────────────────────────────────────────────────────────────

/**
 * A number you drag. The field holds an editable number in a circle, square or rounded square;
 * dragging it scrubs the value, and the finger pulls a dot out of the field on a line, so the
 * distance you have dragged stays visible as a thing attached to the number it is changing
 * (`continuity.antecedent`: the dot comes out of the field and goes back into it). Let go, and
 * after a short linger ([ConveyScrubLingerMillis]) the dot springs home on the grammar's `delight`
 * meaning, overshooting through the field, and the field gulps it (a squash on `confirm`, back on
 * `delight`). Under reduced motion both are snaps: the dot disappears after the linger.
 *
 * - [axis] is the way the field can be dragged: horizontal, vertical or both. [direction] narrows
 *   it to one way: [ConveyScrubDirection.Up]/[ConveyScrubDirection.Down] restrict the vertical axis
 *   and [ConveyScrubDirection.Left]/[ConveyScrubDirection.Right] the horizontal one (with
 *   [ConveyScrubAxis.Both] the other axis stays bidirectional). A direction for an axis the field
 *   cannot move on throws.
 * - Right and up count up, left and down count down, at [valuePerDp] per dp of drag. With
 *   [ConveyScrubAxis.Both] the two add. A single direction therefore only ever moves the value
 *   one way, and typed numbers that would move it the other way are refused.
 * - The dot sits under the finger along the axes the field may move on: with one axis it stays on
 *   the field's centre line, with a single direction it stops at the field's centre rather than
 *   cross to the forbidden side. It is placed from the field's centre as laid out now, so a
 *   longer number that widens the field does not move it off the finger.
 * - A press claims the drag only once it travels past the touch slop along an axis the field moves
 *   on (`conveyScrubSlop`). A press that crosses the slop the other way first is left to a parent,
 *   so a horizontal field inside a vertical scroll does not stop the scroll, and it does not open
 *   the editor either.
 * - Tap (or Enter, or the accessibility click) to type a number. Enter or Done, or moving focus
 *   away, commits it; Escape cancels. Enter, Done and Escape put focus back on the field; moving
 *   focus away leaves it where it went. Typing during the return puts the dot and the field home
 *   at once. Text that is not a number, or that the direction forbids, is refused in place (one
 *   shake, `refuse`) and the number is restored.
 * - [size] decides every measurement: by [ConveyScrubSize.Diameter], or by
 *   [ConveyScrubSize.Type]'s font size and padding (see [conveyScrubMetrics]). A number wider
 *   than the field widens it into a pill (or a wider rectangle); it never shrinks the type.
 * - [colors]: text, fill and outline; the dot and line follow [ConveyScrubColors.tether].
 *
 * ```kotlin
 * var tempo by remember { mutableFloatStateOf(120f) }
 * ConveyScrubField(
 *     value = tempo,
 *     onValueChange = { tempo = it },
 *     label = "Tempo",
 *     axis = ConveyScrubAxis.Vertical,
 *     valueRange = 20f..300f,
 *     size = ConveyScrubSize.Diameter(64.dp),
 * )
 * ```
 *
 * **Accessibility.** One focusable node named by [label], with the formatted value as its state,
 * `progressBarRangeInfo`, a `setProgress` action (resolved against the range, step and direction
 * like a drag) and a click action that starts typing. Arrow keys along the allowed axes move one
 * [step] (a hundredth of the range when continuous), Page Up/Down ten. The field is never marked
 * disabled. Like every pointer input here, its hit area extends to Compose's 48 dp minimum touch
 * target without changing its layout.
 *
 * **Verification.** The sizing, constraint, travel, snapping, formatting, parsing and commit
 * decisions are internal functions with unit tests (`ConveyScrubFieldTest`);
 * `ConveyScrubFieldDesktopTest` drives the drag, the tap-to-type path, a refusal and the
 * semantics headlessly. How the spring feels on a real display
 * has not been judged.
 *
 * @param value The current value. Coerced into [valueRange] for display.
 * @param onValueChange Called with each new value, already clamped and snapped.
 * @param label The accessible name, e.g. "Tempo". Required: a field names what it sets.
 * @param modifier Applied to the field.
 * @param axis The axes the field can be dragged along.
 * @param direction Bidirectional, or the single way it can be dragged.
 * @param size How the field is measured.
 * @param shape What holds the number.
 * @param colors Text, fill and outline, and whether the fill and outline are drawn. Defaults to
 *   the style's tone: the accent fills, the text is the accent's ink, no outline.
 * @param style Tone and motion.
 * @param grammar Motion vocabulary. Defaults to the ambient, already speed-scaled grammar.
 * @param valueRange The values the field can hold. Must be finite.
 * @param step Distance between allowed values from the range's start; 0 is continuous.
 * @param valuePerDp How much one dp of drag changes the value.
 * @param format Writes a value for display and for the screen reader. The default writes as many
 *   decimals as the grid needs (`conveyScrubGridDecimals`: the step's or the range start's), so
 *   the text it puts in the editor commits back to the same value.
 * @param parse Reads typed text; null means "not a number".
 * @param onValueChangeFinished Called when a drag ends or typed text is accepted.
 */
@Composable
fun ConveyScrubField(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    axis: ConveyScrubAxis = ConveyScrubAxis.Horizontal,
    direction: ConveyScrubDirection = ConveyScrubDirection.Bidirectional,
    size: ConveyScrubSize = ConveyScrubSize.Diameter(56.dp),
    shape: ConveyScrubShape = ConveyScrubShape.Circle,
    style: ConveyStyle = LocalConveyStyle.current,
    colors: ConveyScrubColors = ConveyScrubColors(
        text = style.tone.onAccent,
        fill = style.tone.accent,
        outline = style.tone.accent,
    ),
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    valueRange: ClosedFloatingPointRange<Float> = 0f..100f,
    step: Float = 1f,
    valuePerDp: Float = 0.5f,
    format: (Float) -> String = { conveyScrubFormat(it, conveyScrubGridDecimals(valueRange.start, step)) },
    parse: (String) -> Float? = ::conveyScrubParse,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    require(conveyScrubCompatible(axis, direction)) {
        "ConveyScrubField: direction $direction cannot restrict a field that only moves $axis."
    }
    require(valueRange.start.isFinite() && valueRange.endInclusive.isFinite()) {
        "ConveyScrubField: valueRange must be finite, was $valueRange."
    }
    require(step >= 0f) { "ConveyScrubField: step must not be negative, was $step." }

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val metrics = remember(size, density) { conveyScrubMetrics(size, density) }
    val outlineShape = remember(shape, metrics.diameter) { conveyScrubOutlineShape(shape, metrics.diameter) }
    val current = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val shown = format(current)

    // Where the dot is, from the field's centre, in px. (0, 0) means home.
    val dotX = remember { Animatable(0f) }
    val dotY = remember { Animatable(0f) }
    val gulp = remember { Animatable(1f) }
    var dragging by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var refusals by remember { mutableIntStateOf(0) }
    var refusing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(TextFieldValue("")) }
    var returning: Job? by remember { mutableStateOf(null) }
    var springing by remember { mutableStateOf(false) }
    var springGeneration by remember { mutableIntStateOf(0) }
    var editHadFocus by remember { mutableStateOf(false) }
    // While a drag is live: where it went down, in window coordinates, and the drag as the field
    // takes it. The dot is drawn from these against the field's centre as laid out now, so a
    // longer number that widens the field does not pull the dot out from under the finger.
    var dragDownWindow by remember { mutableStateOf<Offset?>(null) }
    var dragConstrained by remember { mutableStateOf(Offset.Zero) }
    val outerCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val fieldCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val fieldFocus = remember { FocusRequester() }
    val editFocus = remember { FocusRequester() }

    val latestValue by rememberUpdatedState(current)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestGrammar by rememberUpdatedState(grammar)

    fun change(to: Float) {
        if (to != latestValue) latestOnValueChange(to)
    }

    fun startEditing() {
        // Typing interrupts a return: the dot and the field go home at once (convey-web's #home),
        // so neither the tether nor the gulp is left where the cancelled spring stopped them.
        returning?.cancel()
        scope.launch {
            dotX.snapTo(0f)
            dotY.snapTo(0f)
            gulp.snapTo(1f)
        }
        val text = format(latestValue)
        draft = TextFieldValue(text, selection = TextRange(0, text.length))
        editHadFocus = false
        editing = true
    }

    // [refocus] is false for a blur: focus is already on its way somewhere else and stays there.
    fun finishEditing(commit: Boolean, refocus: Boolean = true) {
        if (!editing) return
        editing = false
        if (commit) {
            when (val r = conveyScrubCommit(draft.text, latestValue, valueRange, step, direction, parse)) {
                is ConveyScrubCommit.Accept -> {
                    change(r.value)
                    latestOnFinished?.invoke()
                }
                ConveyScrubCommit.Refuse -> refusals++
            }
        }
        if (refocus) fieldFocus.requestFocus()
    }

    LaunchedEffect(editing) { if (editing) editFocus.requestFocus() }

    // A refusal plays once through the shared state engine, then rests.
    LaunchedEffect(refusals) {
        if (refusals == 0) return@LaunchedEffect
        refusing = true
        delay(grammar.refuseMillis().coerceAtLeast(1L))
        refusing = false
    }

    // The dot lingers, then springs home; the field gulps it as it arrives.
    suspend fun springHome() {
        val g = latestGrammar
        val radiusPx = with(density) { metrics.diameter.toPx() } / 2f
        coroutineScope {
            launch {
                snapshotFlow { hypot(dotX.value, dotY.value) }.first { it <= radiusPx }
                gulp.animateTo(1.14f, g["confirm"])
                gulp.animateTo(1f, g["delight"])
            }
            launch { dotX.animateTo(0f, g["delight"]) }
            launch { dotY.animateTo(0f, g["delight"]) }
        }
    }

    fun release() {
        returning?.cancel()
        val generation = ++springGeneration
        springing = true
        returning = scope.launch {
            try {
                delay(ConveyScrubLingerMillis)
                springHome()
            } finally {
                // A cancelled spring finishes after its replacement started; only the latest one says it is done.
                if (springGeneration == generation) springing = false
            }
        }
    }

    // The live dot, from the outer box's centre, or null when no drag is live.
    fun liveDot(): Offset? {
        val down = dragDownWindow ?: return null
        val outer = outerCoords[0]?.takeIf { it.isAttached } ?: return dragConstrained
        val centre = Offset(outer.size.width / 2f, outer.size.height / 2f)
        return conveyScrubProject(outer.windowToLocal(down) - centre, axis) + dragConstrained
    }

    val keyDelta = if (step > 0f) step else (valueRange.endInclusive - valueRange.start) / 100f
    val lineColor = colors.tether
    val active = dragging || springing

    Box(
        modifier = modifier
            .zIndex(if (active) 1f else 0f)
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Report, ConveyJob.Confirm),
                derived = setOf(ConveyJob.Invite, ConveyJob.Locate),
                ambient = false,
            )
            .conveyStateMotion(
                state = if (refusing) ConveyState.Refused else ConveyState.Rest,
                grammar = grammar,
            )
            .onGloballyPositioned { outerCoords[0] = it }
            .drawWithContent {
                val centre = Offset(this.size.width / 2f, this.size.height / 2f)
                val dot = centre + (liveDot() ?: Offset(dotX.value, dotY.value))
                if ((dot - centre).getDistance() > 0.5f) {
                    drawLine(
                        color = lineColor,
                        start = centre,
                        end = dot,
                        strokeWidth = metrics.line.toPx(),
                        cap = StrokeCap.Round,
                    )
                    drawCircle(color = lineColor, radius = metrics.dot.toPx() / 2f, center = dot)
                }
                drawContent()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = gulp.value
                    scaleY = gulp.value
                }
                .defaultMinSize(minWidth = metrics.diameter)
                .height(metrics.diameter)
                .clip(outlineShape)
                .then(if (colors.showFill) Modifier.background(colors.fill, outlineShape) else Modifier)
                .then(
                    if (colors.showOutline) Modifier.border(metrics.line, colors.outline, outlineShape) else Modifier,
                )
                .conveyFocusRing(outlineShape, colors.text, grammar)
                .focusRequester(fieldFocus)
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || editing) return@onKeyEvent false
                    val key = when (event.key) {
                        Key.DirectionRight -> ConveyScrubKey.Right
                        Key.DirectionLeft -> ConveyScrubKey.Left
                        Key.DirectionUp -> ConveyScrubKey.Up
                        Key.DirectionDown -> ConveyScrubKey.Down
                        Key.PageUp -> ConveyScrubKey.PageUp
                        Key.PageDown -> ConveyScrubKey.PageDown
                        Key.Enter, Key.NumPadEnter -> {
                            startEditing()
                            return@onKeyEvent true
                        }
                        else -> return@onKeyEvent false
                    }
                    val steps = conveyScrubKeySteps(key, axis, direction)
                    if (steps == 0f) return@onKeyEvent false
                    change(conveyScrubResolve(latestValue + steps * keyDelta, valueRange, step))
                    true
                }
                .onGloballyPositioned { fieldCoords[0] = it }
                .pointerInput(axis, direction, valueRange, step, valuePerDp, metrics) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (editing) return@awaitEachGesture
                        val slop = viewConfiguration.touchSlop
                        val downWindow = fieldCoords[0]?.takeIf { it.isAttached }?.localToWindow(down.position)
                        var dragged = false
                        // A press that travels across the field's axis first is a parent's (a scroll).
                        var elsewhere = false
                        var start = latestValue
                        var total = Offset.Zero
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!pointer.pressed) {
                                if (!elsewhere) pointer.consume()
                                break
                            }
                            if (elsewhere) continue
                            total += pointer.positionChangeIgnoreConsumed()
                            if (!dragged) {
                                when (conveyScrubSlop(total, axis, slop)) {
                                    ConveyScrubSlop.Waiting -> continue
                                    ConveyScrubSlop.Elsewhere -> {
                                        elsewhere = true
                                        continue
                                    }
                                    ConveyScrubSlop.Scrub -> Unit
                                }
                                dragged = true
                                dragging = true
                                returning?.cancel()
                                start = latestValue
                                dragDownWindow = downWindow ?: Offset.Zero
                                fieldFocus.requestFocus()
                            }
                            if (dragged) {
                                pointer.consume()
                                val constrained = conveyScrubConstrain(total, axis, direction)
                                dragConstrained = constrained
                                val dp = Offset(constrained.x / density.density, constrained.y / density.density)
                                change(conveyScrubValueFor(start, dp, valuePerDp, valueRange, step))
                            }
                        }
                        if (dragged) {
                            dragging = false
                            val last = liveDot() ?: Offset.Zero
                            scope.launch {
                                // Hand the dot from the live drag to the spring without a frame at home.
                                dotX.snapTo(last.x)
                                dotY.snapTo(last.y)
                                dragDownWindow = null
                                dragConstrained = Offset.Zero
                                release()
                            }
                            latestOnFinished?.invoke()
                        } else if (!elsewhere) {
                            startEditing()
                        }
                    }
                }
                .semantics {
                    contentDescription = label
                    stateDescription = shown
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = current,
                        range = valueRange,
                        steps = if (step > 0f) {
                            (((valueRange.endInclusive - valueRange.start) / step).roundToInt() - 1).coerceAtLeast(0)
                        } else {
                            0
                        },
                    )
                    setProgress { target ->
                        val resolved = conveyScrubResolve(target, valueRange, step)
                        if (!conveyScrubAllows(direction, latestValue, resolved)) return@setProgress false
                        change(resolved)
                        true
                    }
                    onClick(label = "Type a value") {
                        startEditing()
                        true
                    }
                }
                .padding(horizontal = metrics.padding),
            contentAlignment = Alignment.Center,
        ) {
            val textStyle = TextStyle(
                color = colors.text,
                fontSize = metrics.fontSize,
                lineHeight = metrics.fontSize * ConveyScrubLineHeight,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            if (editing) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(colors.text),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { finishEditing(commit = true) }),
                    modifier = Modifier
                        .width(IntrinsicSize.Min)
                        .defaultMinSize(minWidth = metrics.diameter - metrics.padding * 2)
                        .focusRequester(editFocus)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.Enter, Key.NumPadEnter -> {
                                    finishEditing(commit = true)
                                    true
                                }
                                Key.Escape -> {
                                    finishEditing(commit = false)
                                    true
                                }
                                else -> false
                            }
                        }
                        .onFocusChanged {
                            if (it.isFocused) {
                                editHadFocus = true
                            } else if (editHadFocus) {
                                finishEditing(commit = true, refocus = false)
                            }
                        },
                )
            } else {
                Text(text = shown, style = textStyle, maxLines = 1, softWrap = false)
            }
        }
    }
}
