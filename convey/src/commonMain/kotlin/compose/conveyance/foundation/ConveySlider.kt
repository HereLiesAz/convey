package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.drag
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyPracticeRegistry
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyPracticeRegistry
import compose.conveyance.LocalConveyStyle
import compose.conveyance.ConveyWiggleRegistry
import compose.conveyance.LocalConveyWiggleRegistry
import compose.conveyance.conveyWiggleWaitMillis
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyPracticeDecay
import compose.conveyance.decayed
import compose.conveyance.tokens.ConveyShape
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.lerp as lerpColor

// ── Pure logic (internal, unit-tested in commonTest) ─────────────────────────

/**
 * What a slider does with a requested value.
 *
 * @property value The value the slider takes: the request, clamped to the range, snapped to the
 *   step, and stopped at the edge of a locked range if the request reached into one.
 * @property locked The locked range the request reached into, or null if it reached none. This
 *   is what makes the slider refuse.
 * @property overshoot How far past [value] the request wanted to go, in value units and signed
 *   (positive means it wanted to go higher). Zero when nothing was refused. The thumb uses it to resist.
 */
internal data class ConveySliderResolution(
    val value: Float,
    val locked: ClosedFloatingPointRange<Float>?,
    val overshoot: Float,
)

/**
 * [locks] clipped to [range], sorted, with overlapping or touching ones merged, and with any that
 * fall wholly outside [range] dropped. [conveySliderResolve] expects its locks in this form.
 */
internal fun conveySliderNormalizeLocks(
    locks: List<ClosedFloatingPointRange<Float>>,
    range: ClosedFloatingPointRange<Float>,
): List<ClosedFloatingPointRange<Float>> {
    val clipped = locks.mapNotNull { lock ->
        val start = max(lock.start, range.start)
        val end = min(lock.endInclusive, range.endInclusive)
        if (start <= end) start..end else null
    }.sortedBy { it.start }
    val merged = mutableListOf<ClosedFloatingPointRange<Float>>()
    for (lock in clipped) {
        val last = merged.lastOrNull()
        if (last != null && lock.start <= last.endInclusive) {
            merged[merged.lastIndex] = last.start..max(last.endInclusive, lock.endInclusive)
        } else {
            merged += lock
        }
    }
    return merged
}

/** [raw] clamped into [range] and, when [step] is positive, snapped to the nearest multiple of [step] from the range's start. */
internal fun conveySliderSnap(raw: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float {
    if (raw.isNaN()) return range.start
    val clamped = raw.coerceIn(range.start, range.endInclusive)
    if (step <= 0f) return clamped
    val n = ((clamped - range.start) / step).roundToInt()
    return (range.start + n * step).coerceIn(range.start, range.endInclusive)
}

/**
 * Resolves a request for [raw], coming from [previous], into the value the slider takes.
 *
 * A locked range is a wall, not a stretch the thumb can be dragged across: a request that reaches
 * into one, or jumps past one, stops at the edge it approached from, and [ConveySliderResolution.locked]
 * names the range so the slider can refuse. The edges themselves are open: a thumb resting exactly
 * on an edge has not pushed on the lock, so reaching an edge exactly is not a refusal. If
 * [previous] sits strictly inside a lock (the caller put it there) it is first moved to the
 * nearer edge. [locks] must come from [conveySliderNormalizeLocks].
 */
internal fun conveySliderResolve(
    raw: Float,
    previous: Float,
    range: ClosedFloatingPointRange<Float>,
    locks: List<ClosedFloatingPointRange<Float>>,
    step: Float,
): ConveySliderResolution {
    val target = conveySliderSnap(raw, range, step)
    var from = previous.coerceIn(range.start, range.endInclusive)
    val inside = locks.firstOrNull { from > it.start && from < it.endInclusive }
    if (inside != null) {
        from = if (from - inside.start <= inside.endInclusive - from) inside.start else inside.endInclusive
    }
    var result = target
    var hit: ClosedFloatingPointRange<Float>? = null
    if (target > from) {
        val lock = locks.firstOrNull { from <= it.start && target > it.start }
        if (lock != null) {
            result = lock.start
            hit = lock
        }
    } else if (target < from) {
        val lock = locks.lastOrNull { from >= it.endInclusive && target < it.endInclusive }
        if (lock != null) {
            result = lock.endInclusive
            hit = lock
        }
    }
    return ConveySliderResolution(value = result, locked = hit, overshoot = target - result)
}

/** Where [value] sits in [range], `0f..1f`. A zero-width range reads as 0. */
internal fun conveySliderFraction(value: Float, range: ClosedFloatingPointRange<Float>): Float {
    val span = range.endInclusive - range.start
    return if (span <= 0f) 0f else ((value - range.start) / span).coerceIn(0f, 1f)
}

/**
 * The value under a pointer at [x] on a track [widthPx] wide whose thumb centre travels from
 * [insetPx] to `widthPx - insetPx` (the thumb's radius at each end). Positions past either end
 * read as the end.
 */
internal fun conveySliderValueAt(
    x: Float,
    widthPx: Float,
    insetPx: Float,
    range: ClosedFloatingPointRange<Float>,
): Float {
    val usable = widthPx - 2f * insetPx
    if (usable <= 0f) return range.start
    val fraction = ((x - insetPx) / usable).coerceIn(0f, 1f)
    return range.start + fraction * (range.endInclusive - range.start)
}

/** How far an arrow key (or, with [large], Page Up/Down) moves the value: one [step], or a hundredth of the range with no step. */
internal fun conveySliderKeyDelta(step: Float, range: ClosedFloatingPointRange<Float>, large: Boolean): Float {
    val base = if (step > 0f) step else (range.endInclusive - range.start) / 100f
    return if (large) base * 10f else base
}

/**
 * How far the thumb strains past a locked edge, in px: a quarter of what the pointer asked for,
 * never more than [maxPx], with the sign of [overshoot]. This is the resistance; the value
 * itself never leaves the edge.
 */
internal fun conveySliderElasticPx(
    overshoot: Float,
    range: ClosedFloatingPointRange<Float>,
    usablePx: Float,
    maxPx: Float,
): Float {
    val span = range.endInclusive - range.start
    if (overshoot == 0f || span <= 0f || usablePx <= 0f) return 0f
    val px = overshoot / span * usablePx * 0.25f
    return px.coerceIn(-abs(maxPx), abs(maxPx))
}

/**
 * Whether a state with these locks blocks the whole slider rather than a stretch of it. A
 * [ConveyState.Blocked] slider with no locked range has nothing it can offer at all, so it
 * refuses every attempt instead of moving.
 */
internal fun conveySliderIsFullyBlocked(state: ConveyState, locks: List<ClosedFloatingPointRange<Float>>): Boolean =
    state == ConveyState.Blocked && locks.isEmpty()

/** The words for a screen reader: the value, then the reason while blocked or refused. */
internal fun conveySliderStateDescription(valueText: String, state: ConveyState, labels: ConveyLabels): String {
    val reason = conveyInPlaceReason(state, labels)
    return if (reason == null) valueText else "$valueText, $reason"
}

/** How many times the slider's Tell plays before practice has taught the gesture. */
internal const val ConveySliderTellLimit: Int = 3

/** Whether the first-use Tell plays: it is wanted, and the gesture has not yet been used [ConveySliderTellLimit] times. */
internal fun conveySliderTellPlays(enabled: Boolean, practiceCount: Int): Boolean =
    enabled && practiceCount < ConveySliderTellLimit

/**
 * How many decimals the default value label shows: those of [step] when it has any (up to three),
 * otherwise as many as a continuous range needs to tell its values apart. A range of 2 or less
 * shows two, a range of 10 or less shows one, and a wider range shows none, so integer ranges read
 * as they always did and a 0..1 or -1..1 slider no longer reads 0 or 1.
 */
internal fun conveySliderDecimals(range: ClosedFloatingPointRange<Float>, step: Float): Int {
    if (step > 0f) {
        var decimals = 0
        var scaled = step
        while (decimals < 3 && abs(scaled - scaled.roundToInt()) > 1e-4f * scaled.coerceAtLeast(1f)) {
            scaled *= 10f
            decimals++
        }
        return decimals
    }
    val span = range.endInclusive - range.start
    return when {
        span <= 2f -> 2
        span <= 10f -> 1
        else -> 0
    }
}

/** [value] written with [conveySliderDecimals] decimals (no locale, no grouping). */
internal fun conveySliderDefaultLabel(value: Float, range: ClosedFloatingPointRange<Float>, step: Float): String {
    val decimals = conveySliderDecimals(range, step)
    if (decimals == 0) return value.roundToInt().toString()
    var scale = 1
    repeat(decimals) { scale *= 10 }
    val scaled = (abs(value) * scale).roundToInt()
    val whole = scaled / scale
    val fraction = (scaled % scale).toString().padStart(decimals, '0')
    val sign = if (value < 0f && scaled != 0) "-" else ""
    return "$sign$whole.$fraction"
}

/** The accessibility step count for a slider: the stops strictly between the ends, or 0 for a continuous one. */
internal fun conveySliderSteps(step: Float, range: ClosedFloatingPointRange<Float>): Int {
    if (step <= 0f) return 0
    val span = range.endInclusive - range.start
    return ((span / step).roundToInt() - 1).coerceAtLeast(0)
}

/** Which way a [ConveySlider] runs. Horizontal grows to the right (to the left in a right-to-left layout); vertical grows upward. */
enum class ConveySliderOrientation { Horizontal, Vertical }

/** How the title of a vertical [ConveySlider] is written: across ([Horizontal]) or along the slider, reading bottom to top ([Vertical]). A horizontal slider's title is always horizontal. */
enum class ConveySliderTitle { Horizontal, Vertical }

/**
 * Whether the title belongs at the minimum end of the slider. The title stays on the side the handle is not on: at the
 * maximum end while the handle is in the lower half, and at the minimum end once it is at or past the half-way mark.
 */
internal fun conveySliderTitleAtMinEnd(fraction: Float): Boolean = fraction >= 0.5f

/** The centre of the handle, in px from the minimum end of an area [length] long, for a handle [diameter] wide. The handle's centre travels from half a diameter in to half a diameter short of the far end. */
internal fun conveySliderHandleCentre(fraction: Float, length: Float, diameter: Float): Float =
    diameter / 2f + fraction.coerceIn(0f, 1f) * max(0f, length - diameter)

/**
 * The centre of the title along the slider, in px from the minimum end, for a title [extent] long in an area [length]
 * long. [progress] is 0 with the title at the maximum end and 1 at the minimum end; between them it is mid-slide.
 */
internal fun conveySliderTitleCentre(progress: Float, extent: Float, length: Float): Float {
    val atMax = length - extent / 2f
    val atMin = extent / 2f
    return atMax + (atMin - atMax) * progress.coerceIn(0f, 1f)
}

/** How far along the slider, from its minimum end, a pointer at [position] is, for an area [total] px long. Vertical sliders have their minimum at the bottom; a right-to-left horizontal one at the right. */
internal fun conveySliderAlong(position: Offset, total: Float, vertical: Boolean, rtl: Boolean): Float = when {
    vertical -> total - position.y
    rtl -> total - position.x
    else -> position.x
}

// ── The element ──────────────────────────────────────────────────────────────

private val SliderDefaultLength = 240.dp
private val SliderTellTravel = 14.dp
private val SliderElasticMax = 8.dp
private val SliderLockBand = 10.dp
private val SliderWiggleTravel = 6.dp

/**
 * A value in a range, with stretches of the range that are locked. It replaces the greyed-out slider and the "upgrade to
 * unlock" modal: the locked stretch is hatched where it lies, the handle resists it, and reaching for it is refused in place
 * with the reason.
 *
 * It has no track. The handle is a [ConveyScrubField]'s field (the same circle, square or rounded square, the same colours
 * and sizing) and carries the value inside it; nothing is drawn for how far it can travel. The [label], the name of what the
 * slider changes, is written on the far side of the slider's area from the handle, and when the handle crosses the half-way
 * mark the label slides across to the other end (on the grammar's `navigate`; a snap under reduced motion). Only the
 * locked stretches are drawn along the area, as a hatched band.
 *
 * - [orientation] is the way it runs; a vertical slider has its minimum at the bottom. [titleOrientation] matters only when
 *   it is vertical: the label may be written across ([ConveySliderTitle.Horizontal], which widens the area to hold it) or
 *   along the slider ([ConveySliderTitle.Vertical], reading bottom to top).
 * - [length] is the area's extent along the slider. Unspecified, it fills what the parent offers, or 240 dp where the parent
 *   offers no limit. The area needs room for the handle and the label: the label is never moved out from under the handle,
 *   so a shorter area lets them overlap.
 * - The handle carries its own value in it, and turns the error colour and shakes (`refuse`) when the slider is refused.
 * - [lockedRanges] are walls. Dragging toward one stops the handle at its edge, with a little elastic give (the resistance),
 *   and a request that jumps past one stops there too. Reaching in reports [onLockedAttempt] once per reach, and if [gate] is
 *   set, escorts to it when the gesture ends. The locks are enforced in every state; the state decides how loudly they show.
 * - [ConveyState.Blocked] shows the locked spans in full and breathing (`yield`), and the caption under the area says why,
 *   from `labels.blocked`. A Blocked slider with no locked range is blocked as a whole: it takes no movement and refuses
 *   every press.
 * - [ConveyState.Refused] says the reason (`labels.refused`, falling back to `labels.blocked`) in the caption.
 * - [ConveyState.Yielding] takes no movement while the slider works in place.
 * - The handle grows while it is held (`confirm`).
 * - Tell: until the person has used it, the handle nudges toward the open side once or twice (`tell`) to show it can be
 *   dragged. Each use of any slider counts against [practiceKey]; after three, the Tell never plays, and before that its
 *   ceremony shortens with practice. It does not play under reduced motion, or while the slider is blocked or working.
 *
 * - Wiggle: now and then, at rest, the handle wiggles back and forth along the way the slider runs (`tell`'s motion, to
 *   remind that it moves). Only one slider wiggles at a time and each wiggle is followed by a quiet gap, from
 *   [wiggleRegistry], so sliders on one screen never wiggle together or in quick succession. It does not play while
 *   the slider is held, focused, working, blocked or refused, while the first-use Tell plays, or under reduced motion.
 *
 * Press the handle and it follows the finger from where it was held. Press elsewhere on the area and nothing moves yet:
 * drag along the slider and the handle goes to the finger and follows; tap and it goes there (see [jumpToTouch]); drag
 * across the slider and the gesture is left to whatever scrolls it, so a slider in a scrollable column never throws its
 * handle when the column is scrolled from the slider.
 *
 * The slider renders the state it is handed. Dragging and focus are its own facts and it reports every value and every locked
 * attempt by callback, so the caller decides the state:
 *
 * ```kotlin
 * var opacity by remember { mutableFloatStateOf(40f) }
 * val gateState = rememberConveyStateController(ConveyState.Blocked)
 * val scope = rememberCoroutineScope()
 * ConveySlider(
 *     value = opacity,
 *     onValueChange = { opacity = it },
 *     label = "Opacity",
 *     state = gateState.state,
 *     labels = ConveyLabels(blocked = "Above 80 needs Pro"),
 *     lockedRanges = listOf(80f..100f),
 *     step = 1f,
 *     valueLabel = { "${it.toInt()} percent" },
 *     onLockedAttempt = { scope.launch { gateState.refuse(returnTo = ConveyState.Blocked) } },
 * )
 * ```
 *
 * **Accessibility.** One focusable node (the handle) named by [label], with `progressBarRangeInfo`, a `setProgress` action
 * (which goes through the same lock logic as a drag), and a `stateDescription` of the value followed by the reason while
 * blocked or refused. Arrow keys move one step (right and up count up), Page Up/Down ten, Home/End go to the ends. The caption
 * with the reason is a polite live region. The slider is never marked disabled.
 *
 * **Verification.** The clamp, snap, lock, elastic, key-step, handle and title arithmetic, and the words said, are internal
 * functions with unit tests. The gestures and semantics are driven headlessly in `desktopTest`. How it looks and moves has not
 * been judged on a screen.
 *
 * @param value The current value. Coerced into [valueRange] for drawing.
 * @param onValueChange Called with each new value (already clamped, snapped and stopped at any lock).
 * @param label The name of what the slider changes, written on the slider and read by the screen reader. Required: a slider
 *   names what it sets.
 * @param modifier Applied to the whole element.
 * @param state The state to render; see above. Pressed reads as the handle being held; Rest, Focused, Selected and Residue
 *   draw as Rest.
 * @param labels The words per state. `blocked` and `refused` are the reason in the caption.
 * @param style Tone (the handle's default colours) and motion.
 * @param grammar Motion vocabulary. Defaults to the ambient, already speed-scaled grammar.
 * @param valueRange The range of values.
 * @param lockedRanges Stretches of [valueRange] the slider will not enter. They may overlap and may run past the range; they
 *   are normalised first.
 * @param step Distance between allowed values, from the start of the range. 0 means continuous.
 * @param valueLabel Formats a value for the handle and the screen reader. The default writes whole
 *   numbers for a wide range and the decimals a narrow one needs (a 0..1 range reads `0.40`, not
 *   `0`; a [step] with decimals sets them), so fractional ranges no longer round to 0 or 1.
 * @param gate If set, a locked attempt escorts the person to where this gate lives, once the gesture ends.
 * @param escortRegistry Where [gate] is resolved. Defaults to the ambient registry.
 * @param tell Whether the first-use Tell plays at all.
 * @param practiceKey What counts as the same gesture for practice. Sliders share one by default.
 * @param practiceRegistry Where practice is counted. Defaults to the ambient registry.
 * @param onLockedAttempt Called once each time a drag or key press reaches into a locked range, with that range. Run
 *   [ConveyStateController.refuse] here to play the refusal.
 * @param orientation The way the slider runs.
 * @param titleOrientation How the label is written on a vertical slider.
 * @param length The area's extent along the slider; unspecified fills what the parent offers.
 * @param size The handle's sizing, as a scrub field's.
 * @param shape The handle's shape, as a scrub field's.
 * @param colors The handle's colours, as a scrub field's.
 * @param titleColor The label's colour, drawn over whatever is behind the slider; defaults to the style palette's `onSurfaceVariant`.
 * @param onValueChangeFinished Called when a drag ends.
 * @param wiggle Whether the occasional idle wiggle plays at all.
 * @param wiggleRegistry Takes turns among sliders; defaults to the ambient registry.
 * @param jumpToTouch Whether a tap off the handle moves the handle to the touch point (on release).
 *   Nothing ever jumps on touch-down, and a drag that starts off the handle must travel along the
 *   slider to take it over; one that travels across it is left to the column that scrolls it. Pass
 *   false to make only the handle itself movable by touch.
 */
@Composable
fun ConveySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    valueRange: ClosedFloatingPointRange<Float> = 0f..100f,
    lockedRanges: List<ClosedFloatingPointRange<Float>> = emptyList(),
    step: Float = 0f,
    valueLabel: (Float) -> String = { conveySliderDefaultLabel(it, valueRange, step) },
    gate: ConveyGate? = null,
    escortRegistry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
    tell: Boolean = true,
    practiceKey: Any = "ConveySlider",
    practiceRegistry: ConveyPracticeRegistry = LocalConveyPracticeRegistry.current,
    onLockedAttempt: (ClosedFloatingPointRange<Float>) -> Unit = {},
    orientation: ConveySliderOrientation = ConveySliderOrientation.Horizontal,
    titleOrientation: ConveySliderTitle = ConveySliderTitle.Horizontal,
    length: Dp = Dp.Unspecified,
    size: ConveyScrubSize = ConveyScrubSize.Diameter(56.dp),
    shape: ConveyScrubShape = ConveyScrubShape.Circle,
    colors: ConveyScrubColors = ConveyScrubColors(
        text = style.tone.onAccent,
        fill = style.tone.accent,
        outline = style.tone.accent,
    ),
    titleColor: Color = LocalConveyStyle.current.palette.onSurfaceVariant,
    onValueChangeFinished: (() -> Unit)? = null,
    wiggle: Boolean = true,
    wiggleRegistry: ConveyWiggleRegistry = LocalConveyWiggleRegistry.current,
    jumpToTouch: Boolean = true,
) {
    val density = LocalDensity.current
    val palette = style.palette
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val metrics = remember(size, density) { conveyScrubMetrics(size, density) }
    val outlineShape = remember(shape, metrics.diameter) { conveyScrubOutlineShape(shape, metrics.diameter) }
    val vertical = orientation == ConveySliderOrientation.Vertical
    val titleAlong = vertical && titleOrientation == ConveySliderTitle.Vertical

    val accent = style.tone.accent
    val locks = remember(lockedRanges, valueRange) { conveySliderNormalizeLocks(lockedRanges, valueRange) }
    val fullyBlocked = conveySliderIsFullyBlocked(state, locks)
    val yielding = state == ConveyState.Yielding
    val current = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = conveySliderFraction(current, valueRange)
    val shown = valueLabel(current)

    var areaPx by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    var interacted by remember { mutableStateOf(false) }
    var elasticPx by remember { mutableFloatStateOf(0f) }

    val diameterPx = with(density) { metrics.diameter.toPx() }
    val insetPx = diameterPx / 2f
    val elasticMaxPx = with(density) { SliderElasticMax.toPx() }
    val tellTravelPx = with(density) { SliderTellTravel.toPx() }
    val lockBandPx = with(density) { SliderLockBand.toPx() }

    // Latest values for the long-lived gesture and key handlers.
    val latestValue by rememberUpdatedState(current)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnLockedAttempt by rememberUpdatedState(onLockedAttempt)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestJumpToTouch by rememberUpdatedState(jumpToTouch)
    val escort: () -> Unit = {
        gate?.let { g -> scope.launch { escortRegistry.escortTo(g.identity) } }
    }
    val latestEscort by rememberUpdatedState(escort)

    // The handle is held when a finger or key says so, or when the caller says Pressed.
    val held = dragging || state == ConveyState.Pressed
    val refused = state == ConveyState.Refused
    val blockedLook = state == ConveyState.Blocked || refused

    val handleScale by animateFloatAsState(if (held) 1.25f else 1f, grammar["confirm"], label = "ConveySlider.handle")
    val danger by animateFloatAsState(if (refused) 1f else 0f, grammar["morph"], label = "ConveySlider.danger")
    val lockAlpha by animateFloatAsState(if (blockedLook) 1f else 0.5f, grammar["morph"], label = "ConveySlider.lock")
    val lockPulse by rememberInputYieldPulse(state == ConveyState.Blocked, grammar)
    val elasticSpec: AnimationSpec<Float> = if (dragging) snap() else grammar["confirm"]
    val elasticAnimated by animateFloatAsState(elasticPx, elasticSpec, label = "ConveySlider.elastic")

    // The title: 0 at the maximum end, 1 at the minimum end; it slides across when the handle crosses half-way.
    val atMin = conveySliderTitleAtMinEnd(fraction)
    val slide = remember { Animatable(if (atMin) 1f else 0f) }
    LaunchedEffect(atMin) { slide.animateTo(if (atMin) 1f else 0f, grammar["navigate"]) }

    // Tell: nudge the handle toward the open side, shortening with practice, stopping at first use.
    val practiceCount = practiceRegistry.operationCount(practiceKey)
    val tellPlays = conveySliderTellPlays(tell, practiceCount) && !interacted && !yielding && !fullyBlocked
    val nudge = remember { Animatable(0f) }
    LaunchedEffect(tellPlays, grammar, practiceCount) {
        val spec = grammar["tell"]
        if (!tellPlays || spec is SnapSpec<*>) return@LaunchedEffect
        val leg = spec.decayed(conveyPracticeDecay(practiceCount) * 0.5f)
        delay(500)
        repeat(2) {
            nudge.animateTo(1f, leg)
            nudge.animateTo(0f, leg)
        }
    }
    val nudgeDirection = if (fraction <= 0.5f) 1f else -1f

    // Wiggle: an occasional idle shake along the slider's axis, taking turns with every other slider.
    val wiggleTravelPx = with(density) { SliderWiggleTravel.toPx() }
    val wiggleOffset = remember { Animatable(0f) }
    val wiggleWanted = wiggle && !held && !focused && !yielding && !blockedLook && !fullyBlocked && !tellPlays
    LaunchedEffect(wiggleWanted, grammar, wiggleRegistry) {
        val spec = grammar["tell"]
        if (!wiggleWanted || spec is SnapSpec<*>) return@LaunchedEffect
        val leg = spec.decayed(0.5f)
        val random = Random.Default
        while (true) {
            delay(conveyWiggleWaitMillis(random.nextFloat()))
            if (!wiggleRegistry.tryBegin()) continue
            try {
                wiggleOffset.animateTo(1f, leg)
                wiggleOffset.animateTo(-1f, leg)
                wiggleOffset.animateTo(0.5f, leg)
                wiggleOffset.animateTo(0f, leg)
            } finally {
                withContext(NonCancellable) { wiggleOffset.snapTo(0f) }
                wiggleRegistry.end()
            }
        }
    }

    fun commit(raw: Float, previous: Float): ConveySliderResolution {
        val r = conveySliderResolve(raw, previous, valueRange, locks, step)
        if (r.value != previous) latestOnValueChange(r.value)
        return r
    }

    val rootMotion = when {
        fullyBlocked -> ConveyState.Blocked
        state == ConveyState.Yielding || state == ConveyState.Settled -> state
        else -> ConveyState.Rest
    }

    val dangerMix = danger.coerceIn(0f, 1f)
    val handleFill = lerpColor(colors.fill, palette.error, dangerMix)
    val handleInk = lerpColor(colors.text, palette.onError, dangerMix)

    Column(
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Report, ConveyJob.Warn),
                derived = setOf(ConveyJob.Invite, ConveyJob.Locate),
                ambient = false,
            )
            .conveyStateMotion(
                state = rootMotion,
                lean = 8.dp,
                yieldFill = accent.copy(alpha = 0.18f),
                grammar = grammar,
            ),
    ) {
        Layout(
            content = {
                // The handle: the scrub field's field, carrying the value.
                Box(
                    modifier = Modifier
                        .conveyStateMotion(
                            state = if (refused) ConveyState.Refused else ConveyState.Rest,
                            grammar = grammar,
                        )
                        .graphicsLayer {
                            scaleX = handleScale
                            scaleY = handleScale
                        }
                        .defaultMinSize(minWidth = metrics.diameter)
                        .height(metrics.diameter)
                        .clip(outlineShape)
                        .then(if (colors.showFill) Modifier.background(handleFill, outlineShape) else Modifier)
                        .then(if (colors.showOutline) Modifier.border(metrics.line, lerpColor(colors.outline, palette.error, dangerMix), outlineShape) else Modifier)
                        .conveyFocusRing(outlineShape, handleInk, grammar)
                        .onKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                            val delta = when (event.key) {
                                Key.DirectionRight, Key.DirectionUp -> conveySliderKeyDelta(step, valueRange, false)
                                Key.DirectionLeft, Key.DirectionDown -> -conveySliderKeyDelta(step, valueRange, false)
                                Key.PageUp -> conveySliderKeyDelta(step, valueRange, true)
                                Key.PageDown -> -conveySliderKeyDelta(step, valueRange, true)
                                Key.MoveHome -> valueRange.start - latestValue
                                Key.MoveEnd -> valueRange.endInclusive - latestValue
                                else -> return@onKeyEvent false
                            }
                            interacted = true
                            when {
                                yielding -> Unit
                                fullyBlocked -> {
                                    latestOnLockedAttempt(valueRange)
                                    latestEscort()
                                }
                                else -> {
                                    val r = commit(latestValue + delta, latestValue)
                                    r.locked?.let {
                                        latestOnLockedAttempt(it)
                                        latestEscort()
                                    }
                                }
                            }
                            true
                        }
                        .focusRequester(focusRequester)
                        .onFocusChanged { focused = it.isFocused }
                        .focusable()
                        .semantics {
                            contentDescription = label
                            stateDescription = conveySliderStateDescription(shown, state, labels)
                            progressBarRangeInfo = ProgressBarRangeInfo(
                                current = current,
                                range = valueRange,
                                steps = conveySliderSteps(step, valueRange),
                            )
                            setProgress { target ->
                                when {
                                    yielding -> Unit
                                    fullyBlocked -> {
                                        latestOnLockedAttempt(valueRange)
                                        latestEscort()
                                    }
                                    else -> {
                                        val r = commit(target, latestValue)
                                        r.locked?.let {
                                            latestOnLockedAttempt(it)
                                            latestEscort()
                                        }
                                    }
                                }
                                true
                            }
                        }
                        .padding(horizontal = metrics.padding),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = shown,
                        style = TextStyle(
                            color = handleInk,
                            fontSize = metrics.fontSize,
                            lineHeight = metrics.fontSize * ConveyScrubLineHeight,
                            fontWeight = FontWeight.ExtraBold,
                            textAlign = TextAlign.Center,
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                // The title: the name of what the slider changes.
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
            modifier = Modifier
                .onSizeChanged { areaPx = it }
                .drawBehind {
                    // Only the locked stretches are drawn along the area: a hatched band (135 degrees, 3 on / 4 off).
                    val total = if (vertical) this.size.height else this.size.width
                    val usable = (total - diameterPx).coerceAtLeast(0f)
                    val hatch = palette.onSurfaceVariant.copy(alpha = (lockAlpha * lockPulse).coerceIn(0f, 1f))
                    val period = 7.dp.toPx()
                    val strokeW = 3.dp.toPx()
                    for (lock in locks) {
                        val a0 = insetPx + usable * conveySliderFraction(lock.start, valueRange)
                        val a1 = insetPx + usable * conveySliderFraction(lock.endInclusive, valueRange)
                        if (a1 <= a0) continue
                        val rect = if (vertical) {
                            Rect(this.size.width / 2f - lockBandPx / 2f, total - a1, this.size.width / 2f + lockBandPx / 2f, total - a0)
                        } else {
                            val (x0, x1) = if (rtl) (total - a1) to (total - a0) else a0 to a1
                            Rect(x0, this.size.height / 2f - lockBandPx / 2f, x1, this.size.height / 2f + lockBandPx / 2f)
                        }
                        val clip = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(lockBandPx / 2f))) }
                        clipPath(clip) {
                            var x = rect.left - rect.height
                            while (x < rect.right + rect.height) {
                                drawLine(
                                    color = hatch,
                                    start = Offset(x, rect.bottom),
                                    end = Offset(x + rect.height, rect.top),
                                    strokeWidth = strokeW,
                                )
                                x += period
                            }
                        }
                    }
                }
                .pointerInput(valueRange, locks, step, fullyBlocked, yielding, vertical, rtl, diameterPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        focusRequester.requestFocus()
                        if (yielding) {
                            waitForUpOrCancellation()
                            return@awaitEachGesture
                        }
                        if (fullyBlocked) {
                            latestOnLockedAttempt(valueRange)
                            waitForUpOrCancellation()
                            latestEscort()
                            return@awaitEachGesture
                        }
                        var last = latestValue
                        var reaching: ClosedFloatingPointRange<Float>? = null
                        var everLocked = false
                        val total = (if (vertical) areaPx.height else areaPx.width).toFloat()
                        val usable = (total - diameterPx).coerceAtLeast(0f)
                        fun move(at: Float) {
                            val raw = conveySliderValueAt(at, total, insetPx, valueRange)
                            val r = commit(raw, last)
                            last = r.value
                            val lock = r.locked
                            if (lock != null) {
                                everLocked = true
                                if (reaching == null) latestOnLockedAttempt(lock)
                            }
                            reaching = lock
                            elasticPx = conveySliderElasticPx(r.overshoot, valueRange, usable, elasticMaxPx)
                        }
                        fun begin() {
                            interacted = true
                            practiceRegistry.recordOperation(practiceKey)
                            dragging = true
                        }
                        fun finish() {
                            dragging = false
                            elasticPx = 0f
                            if (everLocked) latestEscort()
                            latestOnFinished?.invoke()
                        }
                        val handleCentre = conveySliderHandleCentre(conveySliderFraction(latestValue, valueRange), total, diameterPx)
                        val first = conveySliderAlong(down.position, total, vertical, rtl)
                        if (abs(first - handleCentre) <= diameterPx / 2f) {
                            // On the handle: it follows the finger from where it was held.
                            val grabbedAt = handleCentre - first
                            begin()
                            move(first + grabbedAt)
                            drag(down.id) { change ->
                                change.consume()
                                move(conveySliderAlong(change.position, total, vertical, rtl) + grabbedAt)
                            }
                            finish()
                            return@awaitEachGesture
                        }
                        // Off the handle nothing moves on touch-down, so a scroll that starts on the slider scrolls
                        // its column instead of throwing the handle. The platform's own slop helpers decide: they
                        // claim a drag only along the slider's axis and give up when something else (a scrolling
                        // parent) consumes the gesture. A claimed drag takes the handle to the finger and follows;
                        // a gesture released without travelling is a tap, which moves the handle to the touch when
                        // [jumpToTouch] says so; anything else is left alone.
                        val onSlop = { change: PointerInputChange, _: Float -> change.consume() }
                        val claimed = if (vertical) {
                            awaitVerticalTouchSlopOrCancellation(down.id, onSlop)
                        } else {
                            awaitHorizontalTouchSlopOrCancellation(down.id, onSlop)
                        }
                        if (claimed != null) {
                            begin()
                            move(conveySliderAlong(claimed.position, total, vertical, rtl))
                            drag(down.id) { change ->
                                change.consume()
                                move(conveySliderAlong(change.position, total, vertical, rtl))
                            }
                            finish()
                        } else {
                            val last = currentEvent.changes.firstOrNull { it.id == down.id }
                            // A tap stays put: released, unconsumed, and never past the slop in any direction (a drag
                            // across the slider that nothing scrolled is not a tap either).
                            val tapped = last != null && !last.pressed && !last.isConsumed &&
                                (last.position - down.position).getDistance() <= viewConfiguration.touchSlop
                            if (tapped && latestJumpToTouch) {
                                begin()
                                move(first)
                                finish()
                            }
                        }
                    }
                },
        ) { measurables, constraints ->
            val handle = measurables[0].measure(Constraints())
            val titleItem = measurables[1].measure(Constraints())
            val boundedAlong = if (vertical) constraints.hasBoundedHeight else constraints.hasBoundedWidth
            val maxAlong = if (vertical) constraints.maxHeight else constraints.maxWidth
            val wanted = when {
                length != Dp.Unspecified -> length.roundToPx()
                boundedAlong -> maxAlong
                else -> SliderDefaultLength.roundToPx()
            }
            val along = (if (boundedAlong) min(wanted, maxAlong) else wanted).coerceAtLeast(diameterPx.roundToInt())
            // The title as it lies on the slider: across is its thickness, along its extent.
            val titleSideways = vertical && !titleAlong
            val titleExtent = if (titleSideways) titleItem.height else titleItem.width
            val titleThickness = if (titleSideways) titleItem.width else titleItem.height
            val handleThickness = if (vertical) handle.width else handle.height
            val across = max(handleThickness, titleThickness)
            val w = if (vertical) across else along
            val h = if (vertical) along else across
            layout(w, h) {
                // Positions are mirrored for right-to-left here, once, so they are placed as they are:
                // `placeRelative` would mirror them back and put the handle at the wrong end.
                val centre = conveySliderHandleCentre(fraction, along.toFloat(), diameterPx) +
                    elasticAnimated +
                    (if (tellPlays) nudge.value * tellTravelPx * nudgeDirection else 0f) +
                    wiggleOffset.value * wiggleTravelPx
                val hx = if (vertical) w / 2f else if (rtl) w - centre else centre
                val hy = if (vertical) h - centre else h / 2f
                handle.place((hx - handle.width / 2f).roundToInt(), (hy - handle.height / 2f).roundToInt())

                val titleCentre = conveySliderTitleCentre(slide.value, titleExtent.toFloat(), along.toFloat())
                val tx = if (vertical) w / 2f else if (rtl) w - titleCentre else titleCentre
                val ty = if (vertical) h - titleCentre else h / 2f
                // A title written along the slider is placed by its own centre; its rotation turns it about that centre.
                titleItem.place((tx - titleItem.width / 2f).roundToInt(), (ty - titleItem.height / 2f).roundToInt())
            }
        }

        val reason = conveyInPlaceReason(state, labels)
        if (reason != null) {
            Text(
                text = reason,
                color = palette.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
