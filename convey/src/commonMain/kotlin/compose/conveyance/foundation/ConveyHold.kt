package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyPress
import compose.conveyance.tokens.ConveySize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A destructive (or otherwise weighty) act that you confirm by *holding* the button, instead of
 * answering a confirm dialog. It replaces the "Are you sure?" modal and the confirm step that
 * trains people to tap through it: the cost of confirming is time spent holding, not a second
 * decision in a second place.
 *
 * - **Holding** fills the button left to right over [holdMillis] while it squeezes under the
 *   finger (the `yield` meaning's fill, driven by the real elapsed time so it is determinate;
 *   [ConveyState.Pressed] is what the squeeze renders).
 * - **Releasing early** springs the fill back (`confirm`) and calls [onCancel]. Nothing happened.
 * - **Becoming unavailable** mid-hold (the caller moves [state] to one that takes no act) ends the
 *   hold the same way, finger down or not: a blocked act is never confirmed.
 * - **Completing** calls [onConfirm] once. The caller answers with [ConveyState.Settled]: the
 *   button shrinks to a check (`morph`, then `confirm`), and then [ConveyState.Residue]: it
 *   collapses away (`dismiss`) and, if [onUndo] is given, leaves an "Undo" behind in its place
 *   (`reveal`). Undoing is the caller's job, typically by returning to [ConveyState.Rest]; this is
 *   the same idea as [ConveyReversal], rendered inside the control that did the deed.
 *
 * The hold itself is internal to the element (a pointer or key is down for some time); the *state*
 * is not. The caller owns [state] and answers [onConfirm] with it, like every other Convey element.
 * A press while [ConveyState.Blocked] does not start a hold: it calls [onRefused] so the caller can
 * show [ConveyState.Refused] and say why. Presses in any other non-acting state are ignored.
 *
 * ```kotlin
 * var state by remember { mutableStateOf(ConveyState.Rest) }
 *
 * ConveyHold(
 *     state = state,
 *     labels = ConveyLabels(rest = "Hold to delete", settled = "Deleted", residue = "Deleted. Undo"),
 *     onConfirm = { state = ConveyState.Settled; scope.launch { delete(); delay(900); state = ConveyState.Residue } },
 *     onUndo = { restore(); state = ConveyState.Rest },
 * )
 * ```
 *
 * The hold progress logic is pure and unit-tested (`ConveyHoldTimer`, `holdProgress`,
 * `holdPressDecision`).
 *
 * **Input and accessibility.** Pointer: press and hold; moving off the button or a cancelled
 * gesture counts as a release. Keyboard: hold Enter or Space (key repeat is ignored); losing focus
 * with the key down is a release too. A screen reader or switch cannot "hold", so the node also
 * exposes a long-click action named [confirmActionLabel] that starts the hold, which then runs by
 * itself for the same [holdMillis]; while it runs the action is named [stopActionLabel] and lets go.
 * Whoever is asking gets the same time to change their mind, as with [ConveySeal]. The node is a
 * [Role.Button] whose `stateDescription` carries the Blocked/Refused reason, "Holding" while a hold
 * runs, or "Done" once settled, as a polite live region. The Undo button is its own node with a live
 * region.
 *
 * **Verification.** The pure logic is unit-tested and the pointer, key and accessibility paths are
 * driven headlessly on desktop (`ConveyHoldDesktopTest`). The motion has not been looked at on a
 * screen, nor the semantics tried with a real screen reader.
 *
 * @param onConfirm Called once when a hold completes, however it was started.
 * @param modifier Applied to the row that holds the button and its Undo.
 * @param state The state to render. Rest/Focused/Selected accept a hold; Blocked refuses; Yielding,
 *   Refused and Settled ignore presses; Residue shows the Undo.
 * @param labels Words per state. `rest` is the act ("Confirm" if null), `blocked`/`refused`
 *   say why in place, `settled` is the check's spoken name ("Done" if null), `residue` is the Undo
 *   text ("Done. Undo" if null).
 * @param style Tone (used when [destructive] is false), shape of the control and density (button height).
 * @param grammar Motion vocabulary: `confirm` for the spring back and the check, `morph` for the
 *   shrink, `dismiss` for the collapse and the label fade, `reveal` for the Undo.
 * @param holdMillis How long the hold takes. A safety duration, not an animation, so it is not scaled
 *   by the style's motion speed or reduced motion. Must be positive.
 * @param width The button's width at rest.
 * @param destructive If true (the default) the button is drawn in the error container colours; if
 *   false it takes the style's tone.
 * @param onCancel Called when a hold is released before it completes.
 * @param onRefused Called when the button is pressed while [ConveyState.Blocked].
 * @param onUndo If set, an Undo is offered while the state is [ConveyState.Residue] and this is called
 *   when it is pressed.
 * @param confirmActionLabel The accessibility name of the action that starts a hold without a finger or key.
 * @param stopActionLabel The accessibility name of the action that lets go of a hold in progress.
 */
@Composable
fun ConveyHold(
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    holdMillis: Long = 1200L,
    width: Dp = 220.dp,
    destructive: Boolean = true,
    onCancel: () -> Unit = {},
    onRefused: () -> Unit = {},
    onUndo: (() -> Unit)? = null,
    confirmActionLabel: String = "Confirm",
    stopActionLabel: String = "Stop",
) {
    require(holdMillis > 0L) { "ConveyHold: holdMillis must be positive, was $holdMillis." }

    val shape = style.shape.control
    val height = style.density.controlHeight
    val container = if (destructive) style.palette.errorContainer else style.tone.accent
    val content = if (destructive) style.palette.onErrorContainer else style.tone.onAccent

    val scope = rememberCoroutineScope()
    val fill = remember { Animatable(0f) }
    val runner = remember { HoldRunner(scope, fill) }

    val stateNow by rememberUpdatedState(state)
    val holdMillisNow by rememberUpdatedState(holdMillis)
    val confirmNow by rememberUpdatedState(onConfirm)
    val cancelNow by rememberUpdatedState(onCancel)
    val refusedNow by rememberUpdatedState(onRefused)
    val springBackNow by rememberUpdatedState(grammar["confirm"])

    fun press() {
        when (holdPressDecision(stateNow)) {
            HoldPress.Begin -> runner.begin(
                holdMillisNow,
                springBackNow,
                stillAccepts = { stateNow.acceptsAct },
                onConfirm = { confirmNow() },
                onCancel = { cancelNow() },
            )
            HoldPress.Refuse -> refusedNow()
            HoldPress.Ignore -> Unit
        }
    }

    // An act that stops being available while it is held (its gate closes, the caller starts working)
    // ends the hold there: the finger may still be down, but it is no longer confirming anything.
    LaunchedEffect(state.acceptsAct) {
        if (!state.acceptsAct) runner.abandon()
    }

    // What the element looks like: held means pressed, but only while it is actually accepting a hold.
    val shown = if (runner.holding && state.acceptsAct) ConveyState.Pressed else state
    val settledOrGone = state == ConveyState.Settled || state == ConveyState.Residue

    val shrink by animateFloatAsState(if (settledOrGone) 1f else 0f, grammar["morph"], label = "ConveyHold.shrink")
    val gone by animateFloatAsState(if (state == ConveyState.Residue) 1f else 0f, grammar["dismiss"], label = "ConveyHold.gone")
    val check by animateFloatAsState(if (state == ConveyState.Settled) 1f else 0f, grammar["confirm"], label = "ConveyHold.check")
    val faceAlpha by animateFloatAsState(if (settledOrGone) 0f else 1f, grammar["dismiss"], label = "ConveyHold.face")
    val undoReveal by animateFloatAsState(
        if (state == ConveyState.Residue && onUndo != null) 1f else 0f,
        grammar["reveal"],
        label = "ConveyHold.undo",
    )

    val buttonWidth = (lerp(width.value, height.value, shrink) * (1f - gone.coerceIn(0f, 1f))).coerceAtLeast(0f)
    val actionName = holdActionName(labels)
    val holding = shown == ConveyState.Pressed
    val status = if (holding) HOLDING else holdStatus(state, labels)

    Row(
        modifier = modifier.conveyEmploymentOf(
            declared = setOf(ConveyJob.Warn, ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Interrupt),
            derived = setOf(ConveyJob.Invite),
            ambient = false,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (gone < 1f) {
            Box(
                modifier = Modifier
                    .conveyStateMotion(shown, lean = 8.dp, grammar = grammar)
                    .width(buttonWidth.dp)
                    .defaultMinSize(minHeight = ConveySize.Component.MinTouchTarget)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                press()
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    runner.release()
                                }
                            },
                        )
                    }
                    .onKeyEvent { event ->
                        val holds = event.key == Key.Spacebar || event.key == Key.Enter || event.key == Key.NumPadEnter
                        when {
                            !holds -> false
                            event.type == KeyEventType.KeyDown -> {
                                if (!runner.keyHeld) {
                                    runner.keyHeld = true
                                    press()
                                }
                                true
                            }
                            event.type == KeyEventType.KeyUp -> {
                                runner.keyHeld = false
                                runner.release()
                                true
                            }
                            else -> false
                        }
                    }
                    .onFocusChanged {
                        // The key's release goes wherever focus went, so a hold must not run on without it.
                        if (!it.isFocused && runner.keyHeld) {
                            runner.keyHeld = false
                            runner.release()
                        }
                    }
                    .conveyFocusRing(shape, style.palette.onSurface, grammar)
                    .focusable()
                    .clearAndSetSemantics {
                        role = Role.Button
                        contentDescription = actionName
                        if (status != null) stateDescription = status
                        liveRegion = LiveRegionMode.Polite
                        onLongClick(label = if (holding) stopActionLabel else confirmActionLabel) {
                            when {
                                holding -> runner.release()
                                holdPressDecision(state) == HoldPress.Ignore -> return@onLongClick false
                                else -> press()
                            }
                            true
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(height)
                        .clip(shape)
                        .background(container)
                        .drawBehind {
                            val fraction = fill.value.coerceIn(0f, 1f)
                            if (fraction > 0f) {
                                drawRect(
                                    color = style.palette.scrim.copy(alpha = 0.45f),
                                    size = Size(size.width * fraction, size.height),
                                )
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = holdFaceLabel(state, labels),
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.09.em),
                        color = content,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.graphicsLayer { alpha = faceAlpha.coerceIn(0f, 1f) },
                    )
                    HoldCheck(progress = check, color = content)
                }
            }
        }
        if (onUndo != null && (state == ConveyState.Residue || undoReveal > 0f)) {
            HoldUndo(
                text = holdUndoLabel(labels),
                reveal = undoReveal,
                shape = shape,
                onUndo = onUndo,
                grammar = grammar,
                ink = style.palette.onSurface,
            )
        }
    }
}

// -- Pure logic ---------------------------------------------------------------------------------

/** What pressing the hold button does, given the state it is rendering. */
internal enum class HoldPress {
    /** Start the hold. */
    Begin,

    /** Do not start; tell the caller it was refused (the element is Blocked). */
    Refuse,

    /** Nothing: the element is working, finished, or already refusing. */
    Ignore,
}

internal fun holdPressDecision(state: ConveyState): HoldPress = when {
    state.acceptsAct -> HoldPress.Begin
    state == ConveyState.Blocked -> HoldPress.Refuse
    else -> HoldPress.Ignore
}

/** How far a hold of [holdMillis] has got after [elapsedMillis], from 0 (not started) to 1 (done). */
internal fun holdProgress(elapsedMillis: Long, holdMillis: Long): Float {
    require(holdMillis > 0L) { "holdMillis must be positive, was $holdMillis." }
    return when {
        elapsedMillis <= 0L -> 0f
        elapsedMillis >= holdMillis -> 1f
        else -> elapsedMillis.toFloat() / holdMillis.toFloat()
    }
}

/** Where a hold stands. */
internal enum class ConveyHoldOutcome {
    /** No hold is running (never started, or already finished). */
    Idle,

    /** A hold is running and has not reached its time. */
    Holding,

    /** The hold reached its time. Reported once; the timer then stops. */
    Completed,

    /** The hold was released before its time. Reported once; the timer then stops. */
    Cancelled,
}

/**
 * The clock of one hold, with no clock of its own: it is told what time it is. [advance] is called
 * as frames arrive and [release] when the pointer or key lets go. Each hold ends exactly once, as
 * [ConveyHoldOutcome.Completed] or [ConveyHoldOutcome.Cancelled]; after that the timer is
 * [ConveyHoldOutcome.Idle] until [start] is called again.
 */
internal class ConveyHoldTimer(val holdMillis: Long) {
    init {
        require(holdMillis > 0L) { "holdMillis must be positive, was $holdMillis." }
    }

    private var startedAt: Long = 0L
    private var started = false

    /** True between [start] and the hold's end. */
    var isRunning: Boolean = false
        private set

    fun start(nowMillis: Long) {
        startedAt = nowMillis
        started = true
        isRunning = true
    }

    /** Progress at [nowMillis], 0 before [start]. It keeps reporting where the last hold reached after it ends. */
    fun progress(nowMillis: Long): Float =
        if (started) holdProgress(nowMillis - startedAt, holdMillis) else 0f

    /** Reports [ConveyHoldOutcome.Completed] the first time [nowMillis] reaches the hold time. */
    fun advance(nowMillis: Long): ConveyHoldOutcome {
        if (!isRunning) return ConveyHoldOutcome.Idle
        if (nowMillis - startedAt >= holdMillis) {
            isRunning = false
            return ConveyHoldOutcome.Completed
        }
        return ConveyHoldOutcome.Holding
    }

    /** Ends the hold at [nowMillis]: completed if it had reached its time, otherwise cancelled. */
    fun release(nowMillis: Long): ConveyHoldOutcome {
        if (!isRunning) return ConveyHoldOutcome.Idle
        isRunning = false
        return if (nowMillis - startedAt >= holdMillis) ConveyHoldOutcome.Completed else ConveyHoldOutcome.Cancelled
    }
}

private const val DEFAULT_HOLD_ACT = "Confirm"
private const val DEFAULT_HOLD_SETTLED = "Done"
private const val DEFAULT_HOLD_UNDO = "Done. Undo"
private const val HOLDING = "Holding"

/** The act's name, for assistive technology. */
internal fun holdActionName(labels: ConveyLabels): String = labels.rest ?: DEFAULT_HOLD_ACT

/** The words on the button's face in [state]. */
internal fun holdFaceLabel(state: ConveyState, labels: ConveyLabels): String = when (state) {
    ConveyState.Settled -> labels.settled ?: DEFAULT_HOLD_SETTLED
    else -> labels.forState(state) ?: DEFAULT_HOLD_ACT
}

/** The Undo's text. */
internal fun holdUndoLabel(labels: ConveyLabels): String = labels.residue ?: DEFAULT_HOLD_UNDO

/** The `stateDescription` of the button: why it will not act, what it is doing, or that it is done. Null at rest. */
internal fun holdStatus(state: ConveyState, labels: ConveyLabels): String? = when (state) {
    ConveyState.Blocked -> labels.blocked
    ConveyState.Refused -> labels.refused ?: labels.blocked
    ConveyState.Yielding -> labels.yielding
    ConveyState.Settled -> labels.settled ?: DEFAULT_HOLD_SETTLED
    ConveyState.Residue -> labels.residue ?: DEFAULT_HOLD_UNDO
    else -> null
}?.takeIf { it.isNotBlank() }

// -- Pieces -------------------------------------------------------------------------------------

/**
 * Runs one hold at a time against frame time. All of it runs on the composition's main dispatcher,
 * so [holding] being true means the timer is either waiting for its first frame or running.
 */
@Stable
private class HoldRunner(
    private val scope: CoroutineScope,
    private val fill: Animatable<Float, AnimationVector1D>,
) {
    /** Whether a hold is in progress. Read in composition so the squeeze follows it. */
    var holding by mutableStateOf(false)
        private set

    /** Whether the activation key is currently down, so key repeat does not start a second hold. */
    var keyHeld = false

    private var timer: ConveyHoldTimer? = null
    private var job: Job? = null
    private var lastFrame = 0L
    private var springBack: AnimationSpec<Float>? = null
    private var stillAccepts: () -> Boolean = { true }
    private var onConfirm: () -> Unit = {}
    private var onCancel: () -> Unit = {}

    fun begin(
        holdMillis: Long,
        springBack: AnimationSpec<Float>,
        stillAccepts: () -> Boolean,
        onConfirm: () -> Unit,
        onCancel: () -> Unit,
    ) {
        if (holding) return
        holding = true
        this.springBack = springBack
        this.stillAccepts = stillAccepts
        this.onConfirm = onConfirm
        this.onCancel = onCancel
        val t = ConveyHoldTimer(holdMillis)
        timer = t
        job?.cancel()
        job = scope.launch {
            val start = withFrameMillis { it }
            lastFrame = start
            t.start(start)
            while (true) {
                val now = withFrameMillis { it }
                lastFrame = now
                val outcome = t.advance(now)
                fill.snapTo(t.progress(now))
                if (outcome == ConveyHoldOutcome.Completed) {
                    complete()
                    return@launch
                }
            }
        }
    }

    /** The pointer or key let go. */
    fun release() {
        if (!holding) return
        val t = timer ?: return
        // A release before the first frame arrives finds a timer that never started: that is a cancel.
        val outcome = t.release(lastFrame).let { if (it == ConveyHoldOutcome.Idle) ConveyHoldOutcome.Cancelled else it }
        job?.cancel()
        when (outcome) {
            ConveyHoldOutcome.Completed -> complete()
            else -> cancel()
        }
    }

    /** The act stopped being available: the hold in progress is cancelled, wherever it had got to. */
    fun abandon() {
        if (!holding) return
        timer?.release(lastFrame)
        job?.cancel()
        cancel()
    }

    private fun cancel() {
        holding = false
        retract()
        onCancel()
    }

    private fun complete() {
        // The state can change in the same frame the hold completes, before [abandon] is told.
        if (!stillAccepts()) return cancel()
        holding = false
        onConfirm()
        retract()
    }

    private fun retract() {
        val spec = springBack ?: return
        scope.launch { fill.animateTo(0f, spec) }
    }
}

/** The tick, drawn on by its own length as [progress] goes 0 to 1. */
@Composable
private fun HoldCheck(progress: Float, color: Color) {
    Canvas(modifier = Modifier.size(26.dp)) {
        val t = progress.coerceIn(0f, 1f)
        if (t > 0f) {
            val unit = size.width / 26f
            val path = Path().apply {
                moveTo(5f * unit, 13f * unit)
                lineTo(10f * unit, 18f * unit)
                lineTo(21f * unit, 6f * unit)
            }
            val measure = PathMeasure()
            measure.setPath(path, false)
            val drawn = Path()
            measure.getSegment(0f, measure.length * t, drawn, true)
            drawPath(
                path = drawn,
                color = color,
                style = Stroke(width = 3f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** The words that take an act back, unfolding where it happened. [ConveySheet] leaves the same ones behind. */
@Composable
internal fun HoldUndo(
    text: String,
    reveal: Float,
    shape: Shape,
    onUndo: () -> Unit,
    grammar: ConveyGrammar,
    ink: Color,
) {
    Box(
        modifier = Modifier
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0))
                val shownWidth = (placeable.width * reveal.coerceAtLeast(0f)).roundToInt()
                layout(shownWidth, placeable.height) { placeable.placeRelative(0, 0) }
            }
            .clipToBounds()
            .graphicsLayer { alpha = reveal.coerceIn(0f, 1f) }
            .notATabStop().conveyPress(grammar = grammar, onClick = onUndo)
            .holdActivateOnKey(onUndo)
            .conveyFocusRing(shape, ink, grammar)
            .focusable()
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = text
                liveRegion = LiveRegionMode.Polite
                onClick(label = text) {
                    onUndo()
                    true
                }
            }
            .defaultMinSize(minHeight = ConveySize.Component.MinTouchTarget)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.06.em,
                textDecoration = TextDecoration.Underline,
            ),
            color = ink,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Enter, NumPadEnter and Space activate on key-up. */
private fun Modifier.holdActivateOnKey(onActivate: () -> Unit): Modifier = onKeyEvent { event ->
    val activates = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
    if (activates) {
        if (event.type == KeyEventType.KeyUp) onActivate()
        true
    } else {
        false
    }
}
