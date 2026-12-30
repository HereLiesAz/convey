package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Consequence
import com.hereliesaz.conveyance.Reversal
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.forAct
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive

/*
 * The framework's replacement for confirm-before-send dialogs and "undo" snackbars, for an Act
 * that cannot be taken back once it reaches the world but whose real commit can be held for a
 * moment: a send, a post, an account deletion. Built first in convey-web (`<convey-fuse>`) and
 * ported here at parity: the same rules, lengths and words.
 *
 * ConveyReversal needs an inverse, and an irreversible act has none
 * (`reversibility.irreversible-opt-out`). A dialog before the fact is the friction the framework
 * refuses to make the default, and a snackbar is a report about elsewhere. The fuse is the honest
 * friction: the act settles on screen at once (the caller draws it), while the external commit is
 * held back and a fuse burns along the element's own edge, the remaining time drawn on the thing
 * it is about (`one-element.per-element`), never as a separate progress bar (`behavior.yield`).
 */

/** Where a fuse is: [Idle] before it is lit, [Burning] while the commit is held, then [Committed] or [Reverted]. */
enum class ConveyFusePhase { Idle, Burning, Committed, Reverted }

/** The jobs a fuse does (`employment.jobs`): the burn, touch to revert, the coming commit, the seal, time left. */
val ConveyFuseJobs: Set<ConveyJob> =
    setOf(ConveyJob.Progress, ConveyJob.Interrupt, ConveyJob.Warn, ConveyJob.Confirm, ConveyJob.Report)

/**
 * How long a fuse burns for [act]: the residue-window table (`behavior.ghost-window`, core's
 * [Reversal.Windows]) by the act's scope, whether or not the act has an inverse. 4 s for a detail,
 * 10 s for an item, 30 s for a collection, 60 s for everything by default.
 *
 * [Reversal.windowMillis] returns 0 for an act with no inverse ("nothing to hold open"), which is
 * true of a residue and false of a fuse: what a fuse holds open is the commit, and the stakes
 * scale with scope the same way. The table is judgement, as canon says of it.
 *
 * @throws IllegalArgumentException for a reversible destruction (`Act.destroy`), which leaves a
 *   residue in [ConveyReversal] instead and needs no fuse.
 */
fun conveyFuseLengthMillis(act: Act, windows: Reversal.Windows = Reversal.Windows.Default): Long {
    requireFuseable(act)
    return windows.of(act.scope)
}

private fun requireFuseable(act: Act) {
    require(!(act.consequence is Consequence.Destroy && act.inverse != null)) {
        "\"${act.id}\" is a reversible destruction: it leaves a residue in ConveyReversal (behavior.ghost) and " +
            "needs no fuse. A fuse holds back the commit of an act the world cannot take back " +
            "(Act.destroyIrreversibly, Act.send, ...)."
    }
}

/**
 * The state of one [ConveyFuse]: which act it holds, how much of it has burnt, and how it ended.
 * Owned by the caller, like [ConveyReversalState]; [rememberConveyFuseState] gives it a clock that
 * outlives the element (so the burn still runs when a lazy row scrolls away) and commits it when
 * the state itself leaves composition, since leaving is not taking the act back.
 *
 * @param lengthMillis Overrides the derived length ([conveyFuseLengthMillis]) when positive.
 * @param onCommit Called with the act when the fuse burns out: the caller's signal to do the real
 *   work. The fuse never does it.
 * @param onRevert Called with the act when the person touches the burning fuse: the caller sends
 *   the consequence back. No commit happens.
 * @param onStart Called with the act and the length when the fuse is lit.
 */
@Stable
class ConveyFuseState(
    val lengthMillis: Long? = null,
    private val onCommit: (Act?) -> Unit = {},
    private val onRevert: (Act?) -> Unit = {},
    private val onStart: (Act?, Long) -> Unit = { _, _ -> },
) {
    /** The act whose commit the fuse holds, or null for a fuse lit without one. */
    var act: Act? by mutableStateOf(null)
        private set

    var phase: ConveyFusePhase by mutableStateOf(ConveyFusePhase.Idle)
        private set

    /** The length of the current (or last) burn. */
    var totalMillis: Long by mutableLongStateOf(0L)
        private set

    /** How much of it has burnt. */
    var burntMillis: Long by mutableLongStateOf(0L)
        private set

    /** The burnt fraction at the moment the fuse was reverted, so its unburnt length can travel back. */
    internal var revertedAtFraction: Float = 0f
        private set

    /** True while the burning element holds focus: a timer the person did not choose does not run out under their hand. */
    internal var held: Boolean by mutableStateOf(false)
        private set

    /** True to burn by the frame (`Full` motion); false to step once a second. Set by [ConveyFuse]. */
    internal var smooth: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            restartClock()
        }

    private var scope: CoroutineScope? = null
    private var clock: Job? = null

    /** What the next burn would last: [lengthMillis] when positive, else [conveyFuseLengthMillis] of [act], else the item window. */
    fun lengthFor(act: Act?): Long {
        val override = lengthMillis
        if (override != null && override > 0L) return override
        return if (act != null) conveyFuseLengthMillis(act) else Reversal.Windows.Default.item
    }

    /** What is left, in milliseconds: the whole length before it starts, 0 once it commits. */
    val remainingMillis: Long
        get() = when (phase) {
            ConveyFusePhase.Idle, ConveyFusePhase.Reverted -> lengthFor(act)
            ConveyFusePhase.Committed -> 0L
            ConveyFusePhase.Burning -> (totalMillis - burntMillis).coerceAtLeast(0L)
        }

    /** The burnt fraction, 0 to 1. */
    val burntFraction: Float
        get() = if (totalMillis <= 0L) 0f else (burntMillis.toFloat() / totalMillis).coerceIn(0f, 1f)

    /**
     * Lights the fuse: the act has settled on screen (the caller has drawn it) and its commit is
     * held for [lengthFor]. [act], when given, becomes the fuse's act first. Starting a fuse that is
     * burning or has committed does nothing; a reverted one can be lit again.
     *
     * @throws IllegalArgumentException for a reversible destruction (see [conveyFuseLengthMillis]).
     */
    fun start(act: Act? = this.act) {
        if (act != null) requireFuseable(act)
        if (phase == ConveyFusePhase.Burning || phase == ConveyFusePhase.Committed) return
        this.act = act
        totalMillis = lengthFor(act)
        burntMillis = 0L
        phase = ConveyFusePhase.Burning
        onStart(act, totalMillis)
        restartClock()
    }

    /** Puts the fire out: no commit will happen, and `onRevert` sends the consequence back. Only while burning. */
    fun revert() {
        if (phase != ConveyFusePhase.Burning) return
        stopClock()
        revertedAtFraction = burntFraction
        phase = ConveyFusePhase.Reverted
        onRevert(act)
    }

    /** Burns [millis] more of the fuse, committing when it runs out. The clock calls this; tests may too. */
    internal fun burn(millis: Long) {
        if (phase != ConveyFusePhase.Burning || millis <= 0L) return
        burntMillis = (burntMillis + millis).coerceAtMost(totalMillis)
        if (burntMillis >= totalMillis) commit()
    }

    /** Commits at once: the clock ran out, or the state left composition while burning. */
    internal fun commit() {
        if (phase != ConveyFusePhase.Burning) return
        stopClock()
        burntMillis = totalMillis
        phase = ConveyFusePhase.Committed
        onCommit(act)
    }

    internal fun hold(held: Boolean) {
        if (this.held == held) return
        this.held = held
        if (held) stopClock() else restartClock()
    }

    internal fun attach(scope: CoroutineScope) {
        this.scope = scope
        restartClock()
    }

    internal fun detach(scope: CoroutineScope) {
        if (this.scope !== scope) return
        stopClock()
        this.scope = null
    }

    private fun stopClock() {
        clock?.cancel()
        clock = null
    }

    private fun restartClock() {
        stopClock()
        val s = scope ?: return
        if (phase != ConveyFusePhase.Burning || held) return
        clock = s.launch {
            if (smooth) {
                // A clock, not a gesture: linear, by the frame, never shortened by practice.
                var last = withFrameMillis { it }
                while (isActive && phase == ConveyFusePhase.Burning) {
                    val now = withFrameMillis { it }
                    burn(now - last)
                    last = now
                }
            } else {
                // Stepped once a second: under Economy halved durations would make the edge lie
                // about the commit, and under Rest nothing may travel (grammar.reduced).
                while (isActive && phase == ConveyFusePhase.Burning) {
                    val step = conveyFuseNextStepMillis(burntMillis, totalMillis)
                    delay(step)
                    burn(step)
                }
            }
        }
    }
}

/** How long a stepped fuse waits before its next tick: to the next whole second left, or to the end. */
internal fun conveyFuseNextStepMillis(burntMillis: Long, totalMillis: Long): Long {
    val remaining = (totalMillis - burntMillis).coerceAtLeast(0L)
    val intoSecond = remaining % 1000L
    return when {
        remaining == 0L -> 1L
        intoSecond == 0L -> minOf(1000L, remaining)
        else -> intoSecond
    }
}

/**
 * Whether the burn moves by the frame: only under [ConveyMotionPolicy.Full] and when the
 * surface's [compose.conveyance.ConveyStyle.reduceMotion] is off. Otherwise it steps once a second,
 * so the edge still tells the time left without travelling.
 */
internal fun conveyFuseSmooth(policy: ConveyMotionPolicy, reduceMotion: Boolean): Boolean =
    policy == ConveyMotionPolicy.Full && !reduceMotion

/** The burnt fraction a stepped edge shows: the one at the last whole second left. */
internal fun conveyFuseSteppedFraction(burntMillis: Long, totalMillis: Long): Float {
    if (totalMillis <= 0L) return 0f
    val remaining = (totalMillis - burntMillis).coerceAtLeast(0L)
    val shown = minOf(totalMillis, ((remaining + 999L) / 1000L) * 1000L)
    return ((totalMillis - shown).toFloat() / totalMillis).coerceIn(0f, 1f)
}

/** What the live region says at each moment of a fuse, worded by the act's verb and [label]. */
internal fun conveyFuseStatus(phase: ConveyFusePhase, act: Act?, label: String?, totalMillis: Long): String {
    val phrase = conveyVerbPhrase(act?.verb)
    return when (phase) {
        ConveyFusePhase.Idle -> ""
        ConveyFusePhase.Burning -> "${phrase.doing}${conveyObjectText(label)} in ${conveySecondsText(totalMillis)}"
        ConveyFusePhase.Committed -> "${conveySubject(label, "Action")} ${phrase.done}"
        ConveyFusePhase.Reverted -> "${conveySubject(label, "Action")} ${phrase.undone}"
    }
}

/** The burning element's click label: "Cancel sending message". */
internal fun conveyFuseCancelLabel(act: Act?, label: String?): String =
    "Cancel ${conveyVerbPhrase(act?.verb).doing.lowercase()}${conveyObjectText(label)}"

/**
 * Remembers a [ConveyFuseState] that burns on a clock outliving the element it draws on, and that
 * commits when it leaves composition while burning. The latest callbacks are used.
 */
@Composable
fun rememberConveyFuseState(
    lengthMillis: Long? = null,
    onCommit: (Act?) -> Unit = {},
    onRevert: (Act?) -> Unit = {},
    onStart: (Act?, Long) -> Unit = { _, _ -> },
): ConveyFuseState {
    val scope = rememberCoroutineScope()
    val commit by rememberUpdatedState(onCommit)
    val revert by rememberUpdatedState(onRevert)
    val start by rememberUpdatedState(onStart)
    val state = remember(lengthMillis) {
        ConveyFuseState(lengthMillis, { commit(it) }, { revert(it) }, { a, l -> start(a, l) })
    }
    DisposableEffect(state, scope) {
        state.attach(scope)
        onDispose {
            state.detach(scope)
            state.commit()
        }
    }
    return state
}

/**
 * Wraps the element an irreversible act has already settled into (a sent message in its thread,
 * the account panel that now reads as deleted) and burns [state]'s fuse along its own edge while
 * the commit is held.
 *
 * - **Touch it while it burns** (a tap anywhere on it, Enter, Space or Escape, or the
 *   accessibility click) and it reverts: `onRevert` fires and the unburnt length of the fuse runs
 *   back to whole on the grammar's `navigate` meaning (the `return` verb's) before it goes. The
 *   tap does not also reach a control inside the element.
 * - **Let it burn out** and `onCommit` fires at the true commit, not at the tap. A short confirm
 *   haptic is the commit voice (`haptics.voices`) unless the motion policy is
 *   [ConveyMotionPolicy.Rest]. The edge seals into one closed hairline, drawn closing on
 *   `confirm`, and the element is honestly dead (`gate.gated-vs-dead`): no role, no focus, nothing
 *   greyed (dead is not greyed), its content left readable to everyone. That is the fuse's own
 *   control; controls the caller put in the content are the caller's to keep or drop once it
 *   commits, as in convey-web's `<convey-fuse>`.
 *
 * **How the burn is drawn.** The unburnt part of the perimeter, starting at the top-left and
 * running clockwise, stroked 2 dp in [color]; the burn point is its leading end. Under
 * [ConveyMotionPolicy.Full] it moves by the frame; under `Economy` and `Rest`, and inside a
 * [compose.conveyance.ConveySystem] whose style has `reduceMotion`, it steps once a second, so the
 * edge still says how much time is left without traversal (`grammar.reduced`) and never lies
 * about the commit. No colour carries meaning.
 *
 * **Words.** While burning, the element is a [Role.Button] whose click label is "Cancel sending
 * message" and whose state is the whole seconds left ("7 seconds left"), refreshed each second;
 * a polite live region announces the start ("Sending message in 10 seconds"), the revert
 * ("Message not sent") and the commit ("Message sent"). While the element holds focus the burn
 * pauses, and it resumes when focus leaves.
 *
 * ```kotlin
 * val fuse = rememberConveyFuseState(
 *     onCommit = { api.send(draft) },
 *     onRevert = { returnToComposer(draft) },
 * )
 * ConveyFuse(fuse, label = "Message", shape = ConveyShape.Medium) { Bubble("See you at six") }
 * // when the person sends:
 * fuse.start(Act.send("message.send", SubjectId("message.42"), ElementId("thread")))
 * ```
 *
 * An offer can light it from its `onInvoke`: `ConveyOffer(act = send, onInvoke = { fuse.start(it) })`.
 * The offer does not start it: the caller owns the work.
 *
 * Jobs ([ConveyFuseJobs]): Progress, Interrupt, Warn, Confirm, Report.
 *
 * @param label What the act is about ("Message"); worded into the announcements.
 * @param shape The element's shape, so the fuse follows its corners.
 * @param color The fuse's colour; defaults to the content colour.
 */
@Composable
fun ConveyFuse(
    state: ConveyFuseState,
    modifier: Modifier = Modifier,
    label: String? = null,
    shape: Shape = RectangleShape,
    color: Color = Color.Unspecified,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    content: @Composable () -> Unit,
) {
    val policy = rememberConveyMotionPolicy()
    val reduceMotion = LocalConveyStyle.current.reduceMotion
    SideEffect { state.smooth = conveyFuseSmooth(policy, reduceMotion) }
    val ink = if (color == Color.Unspecified) LocalContentColor.current else color
    val haptics = LocalHapticFeedback.current
    val phase = state.phase
    val burning = phase == ConveyFusePhase.Burning
    val spoken = state.act?.let { grammar.forAct(it) } ?: grammar

    // The reverted fuse's unburnt length travelling back, and the seal drawing closed.
    val back = remember { Animatable(0f) }
    val seal = remember { Animatable(0f) }
    var shownAfterRevert by remember { mutableStateOf(false) }
    LaunchedEffect(phase) {
        when (phase) {
            ConveyFusePhase.Reverted -> {
                shownAfterRevert = true
                back.snapTo(state.revertedAtFraction)
                back.animateTo(0f, spoken["navigate"])
                shownAfterRevert = false
            }
            ConveyFusePhase.Committed -> {
                if (policy != ConveyMotionPolicy.Rest) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                seal.snapTo(0f)
                seal.animateTo(1f, spoken["confirm"])
            }
            else -> {
                seal.snapTo(0f)
                shownAfterRevert = false
            }
        }
    }

    val status = conveyFuseStatus(phase, state.act, label, state.totalMillis)
    // Whole seconds only, so the words (and this composable) change once a second, not per frame.
    val left by remember(state) { derivedStateOf { "${conveySecondsText(state.remainingMillis)} left" } }
    val cancelLabel = conveyFuseCancelLabel(state.act, label)

    val interaction = if (burning) {
        Modifier
            .pointerInput(state) {
                awaitEachGesture {
                    // Initial pass: the touch reverts and does not also reach a control inside.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                    if (up != null) {
                        up.consume()
                        state.revert()
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Enter || event.key == Key.Spacebar || event.key == Key.Escape)
                ) {
                    state.revert()
                    true
                } else {
                    false
                }
            }
            .onFocusChanged { state.hold(it.hasFocus) }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = left
                onClick(label = cancelLabel) {
                    state.revert()
                    true
                }
            }
            .focusable()
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .conveyEmploymentOf(declared = ConveyFuseJobs, derived = emptySet(), ambient = false)
            .then(interaction)
            .drawWithContent {
                drawContent()
                val outline = shape.createOutline(size, layoutDirection, this)
                val perimeter = conveyPerimeterPath(outline)
                when (phase) {
                    ConveyFusePhase.Burning -> {
                        val burnt = if (state.smooth) state.burntFraction else conveyFuseSteppedFraction(state.burntMillis, state.totalMillis)
                        conveyPerimeterSegment(perimeter, burnt, 1f)?.let {
                            drawPath(it, ink, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                    ConveyFusePhase.Reverted -> if (shownAfterRevert) {
                        conveyPerimeterSegment(perimeter, back.value, 1f)?.let {
                            drawPath(it, ink, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                    ConveyFusePhase.Committed -> conveyPerimeterSegment(perimeter, 0f, seal.value)?.let {
                        drawPath(it, ink, style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Butt))
                    }
                    ConveyFusePhase.Idle -> Unit
                }
            },
    ) {
        content()
        // The polite live region: start, revert and commit, in words.
        Box(
            Modifier
                .size(1.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = status
                },
        )
    }

}
