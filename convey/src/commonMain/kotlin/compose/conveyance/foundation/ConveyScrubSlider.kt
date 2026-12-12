package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveyColor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// ── Public vocabulary ────────────────────────────────────────────────────────

/** Which way a [ConveyScrubSlider] runs. Horizontal grows to the right (to the left in a right-to-left layout); vertical grows upward. */
enum class ConveyScrubSliderOrientation { Horizontal, Vertical }

/** How the title of a vertical [ConveyScrubSlider] is written: across (horizontal) or along the slider (vertical, reading bottom to top). A horizontal slider's title is always horizontal. */
enum class ConveyScrubSliderTitle { Horizontal, Vertical }

// ── Pure logic (internal, unit-tested in commonTest) ─────────────────────────

/** Where [value] sits in [range], 0 at its start and 1 at its end. A range with no width reads as 0. */
internal fun conveyScrubSliderFraction(value: Float, range: ClosedFloatingPointRange<Float>): Float {
    val span = range.endInclusive - range.start
    if (span <= 0f || value.isNaN()) return 0f
    return ((value - range.start) / span).coerceIn(0f, 1f)
}

/**
 * Whether the title belongs at the minimum end of the slider: it stays on the side the handle is not on, so it is at the
 * minimum end once the handle is at or past the half-way mark, and at the maximum end before.
 */
internal fun conveyScrubSliderTitleAtMinEnd(fraction: Float): Boolean = fraction >= 0.5f

/** The centre of the handle, measured from the minimum end of an area [length] long, for a handle [diameter] wide. */
internal fun conveyScrubSliderHandleCentre(fraction: Float, length: Float, diameter: Float): Float =
    diameter / 2f + fraction.coerceIn(0f, 1f) * max(0f, length - diameter)

/** The value the handle's centre at [centre] (from the minimum end, in px) asks for, snapped to [step] and clamped to [range]. */
internal fun conveyScrubSliderValueAt(
    centre: Float,
    length: Float,
    diameter: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
): Float {
    val travel = length - diameter
    val fraction = if (travel <= 0f) 0f else ((centre - diameter / 2f) / travel).coerceIn(0f, 1f)
    return conveyScrubResolve(range.start + fraction * (range.endInclusive - range.start), range, step)
}

/**
 * The centre of the title along the slider, from the minimum end, for a title [extent] long in an area [length] long.
 * [progress] is 0 with the title at the maximum end and 1 at the minimum end, so a title mid-slide is between them.
 */
internal fun conveyScrubSliderTitleCentre(progress: Float, extent: Float, length: Float): Float {
    val atMax = length - extent / 2f
    val atMin = extent / 2f
    return atMax + (atMin - atMax) * progress.coerceIn(0f, 1f)
}

// ── The element ──────────────────────────────────────────────────────────────

/**
 * A slider without a track. The handle is a [ConveyScrubField]'s field (the same circle, square or rounded square, the same
 * colours and sizing) and shows the value in it; nothing is drawn for the range it can travel. The [label], the name of the
 * thing the slider changes, is written on the far side of the slider's area from the handle, and when the handle crosses the
 * half-way mark the label slides across to the other end (on the grammar's `navigate`, a snap under reduced motion).
 *
 * Drag the handle and it follows the finger; press anywhere else on the area and the handle goes there and follows from
 * there. The arrow keys move a focused handle one step (Page Up and Page Down ten), and the accessibility actions are a
 * range slider's.
 *
 * Give the area room for the handle and the label: the label is never moved out from under the handle, so a [length] shorter
 * than the handle plus the label lets them overlap.
 *
 * - [orientation] is the way it runs; a vertical slider has its minimum at the bottom.
 * - [titleOrientation] only matters when the slider is vertical: the label may be written across ([ConveyScrubSliderTitle.Horizontal],
 *   which widens the area to hold it) or along the slider ([ConveyScrubSliderTitle.Vertical], reading bottom to top).
 * - [length] is the area's extent along the slider; its other extent is the handle's (or the label's, if wider).
 * - [size], [shape] and [colors] are the scrub field's. [titleColor] is the label's, drawn on whatever is behind the slider.
 *
 * @param value The current value; clamped into [valueRange].
 * @param label The name of the value being changed; also the accessibility name.
 * @param step The grid the value snaps to; 0 or less means continuous.
 * @param format How the value is written in the handle.
 * @param onValueChangeFinished Called when a drag ends.
 */
@Composable
fun ConveyScrubSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    orientation: ConveyScrubSliderOrientation = ConveyScrubSliderOrientation.Horizontal,
    titleOrientation: ConveyScrubSliderTitle = ConveyScrubSliderTitle.Horizontal,
    length: Dp = 240.dp,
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
    titleColor: Color = ConveyColor.OnSurfaceVariant,
    format: (Float) -> String = { conveyScrubFormat(it, conveyScrubGridDecimals(valueRange.start, step)) },
    onValueChangeFinished: (() -> Unit)? = null,
) {
    require(valueRange.start.isFinite() && valueRange.endInclusive.isFinite()) {
        "ConveyScrubSlider: valueRange must be finite, was $valueRange."
    }
    require(step >= 0f) { "ConveyScrubSlider: step must not be negative, was $step." }
    require(length > 0.dp) { "ConveyScrubSlider: length must be positive, was $length." }

    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val metrics = remember(size, density) { conveyScrubMetrics(size, density) }
    val outlineShape = remember(shape, metrics.diameter) { conveyScrubOutlineShape(shape, metrics.diameter) }
    val current = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val shown = format(current)
    val vertical = orientation == ConveyScrubSliderOrientation.Vertical
    val titleAlong = vertical && titleOrientation == ConveyScrubSliderTitle.Vertical
    val fraction = conveyScrubSliderFraction(current, valueRange)
    val atMin = conveyScrubSliderTitleAtMinEnd(fraction)

    // 0 with the title at the maximum end, 1 at the minimum end; it slides when the handle crosses half-way.
    val slide = remember { Animatable(if (atMin) 1f else 0f) }
    LaunchedEffect(atMin) { slide.animateTo(if (atMin) 1f else 0f, grammar["navigate"]) }

    val latestValue by rememberUpdatedState(current)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    var area by remember { mutableStateOf(IntSize.Zero) }
    val diameterPx = with(density) { metrics.diameter.toPx() }
    val keyDelta = if (step > 0f) step else (valueRange.endInclusive - valueRange.start) / 100f

    fun change(to: Float) {
        if (to != latestValue) latestOnValueChange(to)
    }

    val lengthPx = with(density) { length.roundToPx() }

    Layout(
        content = {
            // The handle.
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = metrics.diameter)
                    .height(metrics.diameter)
                    .clip(outlineShape)
                    .then(if (colors.showFill) Modifier.background(colors.fill, outlineShape) else Modifier)
                    .then(if (colors.showOutline) Modifier.border(metrics.line, colors.outline, outlineShape) else Modifier)
                    .conveyFocusRing(outlineShape, colors.text, grammar)
                    .focusable()
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        val key = when (event.key) {
                            Key.DirectionRight -> ConveyScrubKey.Right
                            Key.DirectionLeft -> ConveyScrubKey.Left
                            Key.DirectionUp -> ConveyScrubKey.Up
                            Key.DirectionDown -> ConveyScrubKey.Down
                            Key.PageUp -> ConveyScrubKey.PageUp
                            Key.PageDown -> ConveyScrubKey.PageDown
                            else -> return@onKeyEvent false
                        }
                        val axis = if (vertical) ConveyScrubAxis.Vertical else ConveyScrubAxis.Horizontal
                        val steps = conveyScrubKeySteps(key, axis, ConveyScrubDirection.Bidirectional)
                        if (steps == 0f) return@onKeyEvent false
                        // In a right-to-left layout the horizontal arrows mean the other way round.
                        val signed = if (rtl && !vertical && (key == ConveyScrubKey.Left || key == ConveyScrubKey.Right)) -steps else steps
                        change(conveyScrubResolve(latestValue + signed * keyDelta, valueRange, step))
                        true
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
                            change(conveyScrubResolve(target, valueRange, step))
                            true
                        }
                    }
                    .padding(horizontal = metrics.padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = shown,
                    style = TextStyle(
                        color = colors.text,
                        fontSize = metrics.fontSize,
                        lineHeight = metrics.fontSize * ConveyScrubLineHeight,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            // The title.
            Text(
                text = label,
                style = TextStyle(
                    color = titleColor,
                    fontSize = metrics.fontSize * 0.75f,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.graphicsLayer { rotationZ = if (titleAlong) -90f else 0f },
            )
        },
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Report, ConveyJob.Confirm),
                derived = setOf(ConveyJob.Invite, ConveyJob.Locate),
                ambient = false,
            )
            .onSizeChanged { area = it }
            .pointerInput(vertical, valueRange, step, rtl, diameterPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val total = (if (vertical) area.height else area.width).toFloat()
                    // Distance from the minimum end along the slider, for a pointer position.
                    fun along(p: androidx.compose.ui.geometry.Offset): Float = when {
                        vertical -> total - p.y
                        rtl -> total - p.x
                        else -> p.x
                    }
                    val handleCentre = conveyScrubSliderHandleCentre(conveyScrubSliderFraction(latestValue, valueRange), total, diameterPx)
                    val here = along(down.position)
                    val grabbed = abs(here - handleCentre) <= diameterPx / 2f
                    // On the handle it follows the finger from where it was held; elsewhere it goes to the finger.
                    val held = if (grabbed) handleCentre - here else 0f
                    change(conveyScrubSliderValueAt(here + held, total, diameterPx, valueRange, step))
                    down.consume()
                    drag(down.id) { change ->
                        change.consume()
                        change(conveyScrubSliderValueAt(along(change.position) + held, total, diameterPx, valueRange, step))
                    }
                    latestOnFinished?.invoke()
                }
            },
    ) { measurables, constraints ->
        val handle = measurables[0].measure(Constraints())
        val title = measurables[1].measure(Constraints())
        // The title as it lies on the slider: rotated, it swaps its width and height.
        val titleAcross = if (titleAlong) title.height else title.width
        val titleExtent = if (titleAlong) title.width else title.height
        val titleAlongLength = if (titleAlong) title.width else title.width
        val along = if (constraints.hasBoundedWidth && !vertical) minOf(lengthPx, constraints.maxWidth)
        else if (constraints.hasBoundedHeight && vertical) minOf(lengthPx, constraints.maxHeight)
        else lengthPx
        val across = max(handle.height.coerceAtLeast(handle.width.takeIf { vertical } ?: 0), if (vertical) titleAcross else title.height)
        val w = if (vertical) max(handle.width, titleAcross) else along
        val h = if (vertical) along else max(handle.height, title.height)
        layout(w, h) {
            // Handle: its centre along the slider from the minimum end, centred across.
            val handleCentre = conveyScrubSliderHandleCentre(fraction, along.toFloat(), diameterPx)
            val handleCx: Float
            val handleCy: Float
            if (vertical) {
                handleCx = w / 2f
                handleCy = h - handleCentre
            } else {
                handleCx = if (rtl) w - handleCentre else handleCentre
                handleCy = h / 2f
            }
            handle.placeRelative((handleCx - handle.width / 2f).roundToInt(), (handleCy - handle.height / 2f).roundToInt())

            // Title: on the far side, sliding to the other end when the handle crosses half-way.
            val lengthOfTitle = if (titleAlong) title.width else if (vertical) title.height else title.width
            val titleFootprint = if (vertical) (if (titleAlong) title.width else title.height) else title.width
            val centre = conveyScrubSliderTitleCentre(slide.value, titleFootprint.toFloat(), along.toFloat())
            val tcx: Float
            val tcy: Float
            if (vertical) {
                tcx = w / 2f
                tcy = h - centre
            } else {
                tcx = if (rtl) w - centre else centre
                tcy = h / 2f
            }
            // A title written along the slider is placed by its own centre; the rotation turns it about that centre.
            title.placeRelative((tcx - title.width / 2f).roundToInt(), (tcy - title.height / 2f).roundToInt())
        }
    }
}
