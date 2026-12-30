package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Consequence
import com.hereliesaz.conveyance.Reversal
import com.hereliesaz.conveyance.Verb
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.LocalConveyViolationHandler
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.forAct
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The framework's replacement for "Discard unsaved changes?". Built first in convey-web
 * (`<convey-dog-ear>`) and ported here at parity: the same size, tear distance, window, words and
 * jobs. Differences are listed on [ConveyDogEar].
 *
 * The dialog stops a person on their way out and makes them decide, about work they cannot see,
 * before they may leave. A dog-ear lets them leave. The edits are kept, by value, and the row they
 * came from shows it on itself: its corner is folded, like a page marked to come back to
 * (`one-element.per-element`). Nothing else on the page says "unsaved".
 */

/** The jobs a dog-ear does (`employment.jobs`): the unsaved work, where it is, pressing it flat, the edits' landing. */
val ConveyDogEarJobs: Set<ConveyJob> = setOf(ConveyJob.Report, ConveyJob.Locate, ConveyJob.Confirm, ConveyJob.Receive)

/** Where a row's draft is: [Flat] when it has none. */
enum class ConveyDogEarPhase { Flat, Folded, Torn }

/** How far a fold must be dragged before letting go tears it off. */
val ConveyDogEarTear: Dp = 40.dp

/**
 * The fold's side in dp for a row of [widthDp] by [heightDp]: 30 % of its shorter side, from 12 to
 * 28, rounded to a whole dp. The same function as convey-web's `dogEarSize`.
 */
fun conveyDogEarSize(widthDp: Float, heightDp: Float): Float {
    val side = min(widthDp, heightDp) * 0.3f
    return max(12f, min(28f, side)).roundToInt().toFloat()
}

/** Whether letting go of a drag of ([dx], [dy]) tears the fold off: it travelled at least [thresholdPx]. */
fun conveyDogEarTears(dx: Float, dy: Float, thresholdPx: Float): Boolean = hypot(dx, dy) >= thresholdPx

/**
 * Why [act] cannot be what pressing a draft flat performs, or null when it can: an `alter`,
 * `create` or `send`. A destruction is refused (committing a draft keeps it; tearing the fold off
 * is the discard), as is any other verb.
 */
internal fun conveyDogEarActProblem(act: Act): String? {
    if (act.consequence is Consequence.Destroy) {
        return "\"${act.id.value}\" destroys: pressing a draft flat keeps it. Tearing the fold off is the discard."
    }
    return when (act.verb) {
        Verb.Alter, Verb.Create, Verb.Send -> null
        else -> "\"${act.id.value}\" is a ${act.verb}: pressing a draft flat saves, creates or sends it."
    }
}

/** What the live region says once the draft is pressed flat: "saved" unless the act says "created" or "sent". */
internal fun conveyDogEarDoneWord(act: Act?): String = when (act?.verb) {
    Verb.Create -> "created"
    Verb.Send -> "sent"
    else -> "saved"
}

/** What a draft is called, capitalised: [label] trimmed, else "Draft". */
internal fun conveyDogEarNoun(label: String?): String {
    val l = label?.trim().orEmpty()
    return if (l.isEmpty()) "Draft" else l.replaceFirstChar { it.uppercaseChar() }
}

/** The row named in words: `“Groceries”` (whitespace collapsed), or [id] when it has no name. */
internal fun conveyDogEarQuoted(name: String?, id: String): String {
    val text = name.orEmpty().replace(Regex("\\s+"), " ").trim()
    return if (text.isEmpty()) id else "“$text”"
}

/** A fold button's accessible name. */
internal fun conveyDogEarFoldLabel(noun: String, quoted: String, torn: Boolean): String =
    if (torn) "$noun for $quoted discarded. Press to undo" else "$noun kept for $quoted. Press to save it, Delete to discard it"

/** A kept draft. Immutable, replaced on every change so a snapshot read sees it. */
internal data class ConveyDogEarFold<T>(
    val draft: T,
    val act: Act?,
    val phase: ConveyDogEarPhase,
    /** Counts the times the fold should fold in. */
    val appear: Int,
    /** Counts the times the fold was torn off, and the direction of the last. */
    val tears: Int,
    val tearDx: Float,
    val tearDy: Float,
)

/**
 * The drafts of one [ConveyDogEar]: the ones folded onto their rows, and the torn ones that are
 * still a Ghost. Owned by the caller; [rememberConveyDogEarState] gives it a clock that outlives
 * the rows.
 *
 * Drafts are kept **by value**: [T] should be an immutable value (a data class, a string), since a
 * draft the editor goes on mutating would change under the fold. convey-web clones the draft with
 * `structuredClone` and refuses what cannot be cloned; Kotlin has no general clone, so the
 * immutability is the caller's.
 *
 * @param windowMillis How long a torn corner stays a Ghost: the item scope's window (10 s),
 *   `behavior.ghost-window`.
 * @param onCommit The fold was pressed flat: the caller's signal to save the draft for real.
 * @param onDiscard The Ghost's window passed: the draft is gone.
 * @param onChange The kept drafts (folded ones, not torn) changed: for an app's own persistence.
 */
@Stable
class ConveyDogEarState<T : Any>(
    windowMillis: Long = Reversal.Windows.Default.item,
    private val onCommit: (id: String, draft: T, act: Act?) -> Unit = { _, _, _ -> },
    private val onDiscard: (id: String, draft: T, act: Act?) -> Unit = { _, _, _ -> },
    private val onChange: (drafts: Map<String, T>) -> Unit = {},
) {
    /** How long a torn corner stays a Ghost. */
    val windowMillis: Long = if (windowMillis > 0L) windowMillis else Reversal.Windows.Default.item

    private val folds = mutableStateMapOf<String, ConveyDogEarFold<T>>()
    private val names = mutableStateMapOf<String, String>()
    private val exits = mutableStateMapOf<String, String>()
    private val focusRequests = mutableStateMapOf<String, Int>()
    private val focused = mutableSetOf<String>()
    private val timers = mutableMapOf<String, Job>()
    private var scope: CoroutineScope? = null

    /** The row whose fold a finger is dragging, or null. Other fingers are refused until it lifts. */
    internal var dragging: String? = null

    /** What a draft is called in announcements ("Draft"); set by [ConveyDogEar]'s `label`. */
    internal var label: String? = null

    /** The latest announcement, published in a polite live region. */
    var announcement: String by mutableStateOf("")
        private set

    /** Every kept draft (folded, not torn). */
    val drafts: Map<String, T>
        get() = folds.filterValues { it.phase == ConveyDogEarPhase.Folded }.mapValues { it.value.draft }

    /** Where the row [id]'s draft is. */
    fun stateOf(id: String): ConveyDogEarPhase = folds[id]?.phase ?: ConveyDogEarPhase.Flat

    /** The draft kept for [id] (folded or torn), or null. Leaves it kept. */
    fun draftOf(id: String): T? = folds[id]?.draft

    /** Folds each of [saved] quietly, without announcing: restoring persisted drafts. */
    fun setDrafts(saved: Map<String, T>) {
        for ((id, draft) in saved) fold(id, draft, quiet = true)
    }

    /**
     * Keeps [draft] for the row [id] and folds its corner. Folding a row that is already folded
     * replaces the draft; folding a torn one puts the fold back with the new draft. [act], when
     * given, only words it ("Draft sent"): an `alter`, `create` or `send`. [quiet] folds without
     * announcing or folding in.
     *
     * @throws IllegalArgumentException for a blank [id] or an [act] that is a destruction or another verb.
     */
    fun fold(id: String, draft: T, act: Act? = null, quiet: Boolean = false) {
        require(id.isNotBlank()) { "ConveyDogEarState.fold needs a row id." }
        if (act != null) conveyDogEarActProblem(act)?.let { throw IllegalArgumentException(it) }
        val existing = folds[id]
        val bump = when {
            existing == null -> !quiet
            existing.phase == ConveyDogEarPhase.Torn -> true
            else -> false
        }
        stopTimer(id)
        exits.remove(id)
        folds[id] = ConveyDogEarFold(
            draft = draft,
            act = act,
            phase = ConveyDogEarPhase.Folded,
            appear = (existing?.appear ?: 0) + if (bump) 1 else 0,
            tears = existing?.tears ?: 0,
            tearDx = 1f,
            tearDy = -1f,
        )
        if (!quiet) announcement = "${noun()} kept for ${quoted(id)}"
        changed()
    }

    /**
     * The person re-entered the row [id]: hands its draft back and opens the fold (`navigate`).
     * Returns null when nothing is folded there; a torn draft's discard stands and it is gone.
     */
    fun resume(id: String): T? {
        val fold = folds[id] ?: return null
        if (fold.phase == ConveyDogEarPhase.Torn) {
            discard(id)
            return null
        }
        stopTimer(id)
        folds.remove(id)
        exits[id] = "navigate"
        changed()
        return fold.draft
    }

    /** Presses the fold flat (`confirm`): calls `onCommit` with the draft and forgets it. */
    fun commit(id: String) {
        val fold = folds[id]?.takeIf { it.phase == ConveyDogEarPhase.Folded } ?: return
        stopTimer(id)
        folds.remove(id)
        exits[id] = "confirm"
        if (id in focused) requestRowFocus(id)
        announcement = "${noun()} ${conveyDogEarDoneWord(fold.act)}"
        onCommit(id, fold.draft, fold.act)
        changed()
    }

    /**
     * Tears the fold off (`dismiss`): the corner is the Ghost for [windowMillis], the flap falling
     * away toward ([dx], [dy]). The draft is discarded once the window passes.
     */
    fun tear(id: String, dx: Float = 1f, dy: Float = -1f) {
        val fold = folds[id]?.takeIf { it.phase == ConveyDogEarPhase.Folded } ?: return
        folds[id] = fold.copy(phase = ConveyDogEarPhase.Torn, tears = fold.tears + 1, tearDx = dx, tearDy = dy)
        announcement = "${noun()} discarded"
        startTimer(id)
        changed()
    }

    /** Puts a torn fold back, with its draft. */
    fun restore(id: String) {
        val fold = folds[id]?.takeIf { it.phase == ConveyDogEarPhase.Torn } ?: return
        stopTimer(id)
        folds[id] = fold.copy(phase = ConveyDogEarPhase.Folded, appear = fold.appear + 1)
        announcement = "${noun()} back"
        changed()
    }

    /** Lets every torn corner's discard stand now (the state is leaving composition). */
    fun discardTorn() {
        for (id in folds.filterValues { it.phase == ConveyDogEarPhase.Torn }.keys.toList()) discard(id)
    }

    private fun discard(id: String) {
        val fold = folds[id]?.takeIf { it.phase == ConveyDogEarPhase.Torn } ?: return
        stopTimer(id)
        folds.remove(id)
        if (focused.remove(id)) requestRowFocus(id)
        onDiscard(id, fold.draft, fold.act)
    }

    // ── What the composables read ─────────────────────────────────────────────

    internal fun foldOf(id: String): ConveyDogEarFold<T>? = folds[id]
    internal fun exitOf(id: String): String? = exits[id]
    internal fun clearExit(id: String) {
        exits.remove(id)
    }

    internal fun focusRequestOf(id: String): Int = focusRequests[id] ?: 0

    internal fun rename(id: String, name: String?) {
        if (name.isNullOrBlank()) names.remove(id) else names[id] = name
    }

    internal fun nameOf(id: String): String? = names[id]

    /** The fold button of [id] gained or lost focus. A torn corner's window does not pass while it has focus. */
    internal fun hold(id: String, has: Boolean) {
        if (has) focused += id else focused -= id
        if (folds[id]?.phase != ConveyDogEarPhase.Torn) return
        if (has) stopTimer(id) else startTimer(id)
    }

    internal fun noun(): String = conveyDogEarNoun(label)

    internal fun quoted(id: String): String = conveyDogEarQuoted(names[id], id)

    private fun requestRowFocus(id: String) {
        focusRequests[id] = (focusRequests[id] ?: 0) + 1
    }

    private fun changed() {
        onChange(drafts)
    }

    internal fun attach(scope: CoroutineScope) {
        this.scope = scope
        for (id in folds.filterValues { it.phase == ConveyDogEarPhase.Torn }.keys.toList()) startTimer(id)
    }

    internal fun detach(scope: CoroutineScope) {
        if (this.scope !== scope) return
        timers.values.forEach { it.cancel() }
        timers.clear()
        this.scope = null
    }

    private fun stopTimer(id: String) {
        timers.remove(id)?.cancel()
    }

    private fun startTimer(id: String) {
        stopTimer(id)
        val s = scope ?: return
        if (folds[id]?.phase != ConveyDogEarPhase.Torn || id in focused) return
        timers[id] = s.launch {
            delay(windowMillis)
            discard(id)
        }
    }
}

/**
 * Remembers a [ConveyDogEarState] with a clock; a torn corner's discard stands when the state
 * leaves composition. The latest callbacks are used.
 */
@Composable
fun <T : Any> rememberConveyDogEarState(
    windowMillis: Long = Reversal.Windows.Default.item,
    onCommit: (id: String, draft: T, act: Act?) -> Unit = { _, _, _ -> },
    onDiscard: (id: String, draft: T, act: Act?) -> Unit = { _, _, _ -> },
    onChange: (drafts: Map<String, T>) -> Unit = {},
): ConveyDogEarState<T> {
    val scope = rememberCoroutineScope()
    val commit by rememberUpdatedState(onCommit)
    val discard by rememberUpdatedState(onDiscard)
    val change by rememberUpdatedState(onChange)
    val state = remember(windowMillis) {
        ConveyDogEarState<T>(
            windowMillis,
            { id, draft, act -> commit(id, draft, act) },
            { id, draft, act -> discard(id, draft, act) },
            { change(it) },
        )
    }
    DisposableEffect(state, scope) {
        state.attach(scope)
        onDispose {
            state.detach(scope)
            state.discardTorn()
        }
    }
    return state
}

/** What [ConveyDogEar]'s content declares: its rows. */
@Stable
class ConveyDogEarScope<T : Any> internal constructor(internal val state: ConveyDogEarState<T>) {
    internal var grammar: ConveyGrammar = ConveyGrammar.Default
    internal var rest: Boolean = false
    internal var ground: Color = Color.Unspecified
    internal var flap: Color = Color.Unspecified
    internal var ink: Color = Color.Unspecified

    /**
     * A row the dog-ear can fold, by [id]. Its top-right corner shows its draft: folded, the flap
     * over the cut corner; torn, a dashed torn edge. [name] is what the row is called in words
     * ("Groceries"): the dog-ear cannot read it off the content, as convey-web reads the row's
     * text, so the id stands in when it is left out.
     */
    @Composable
    fun Item(id: String, modifier: Modifier = Modifier, name: String? = null, content: @Composable () -> Unit) {
        if (id.isBlank()) {
            LocalConveyViolationHandler.current("ConveyDogEar.Item needs a non-blank id: a draft is kept for a row by its id.")
            Box(modifier) { content() }
            return
        }
        val state = state
        val rest = rest
        val density = LocalDensity.current
        val teardownPx = with(density) { ConveyDogEarTear.toPx() }
        val scope = rememberCoroutineScope()

        DisposableEffect(id, name) {
            state.rename(id, name)
            onDispose { state.rename(id, null) }
        }

        val fold = state.foldOf(id)
        val exit = state.exitOf(id)
        val last = remember { arrayOfNulls<ConveyDogEarFold<T>>(1) }
        if (fold != null) last[0] = fold
        val shown = fold ?: if (exit != null) last[0] else null
        // The corner holds an act back, so it moves at that act's weight.
        val grammar = remember(this.grammar, shown?.act) { shown?.act?.let(this.grammar::forAct) ?: this.grammar }

        var rowPx by remember { mutableStateOf(IntSize.Zero) }
        val scale = remember { Animatable(1f) }
        val fall = remember { Animatable(0f) }
        val settle = remember { Animatable(0f) }
        var falling by remember { mutableStateOf(false) }
        var fallFrom by remember { mutableStateOf(Offset.Zero) }
        var dragPx by remember { mutableStateOf(Offset.Zero) }
        var playedAppear by remember { mutableIntStateOf(fold?.appear ?: 0) }
        var playedTears by remember { mutableIntStateOf(fold?.tears ?: 0) }

        // Folding in: the corner grows from its own point (`reveal`).
        LaunchedEffect(fold?.appear) {
            val a = fold?.appear ?: return@LaunchedEffect
            if (a > playedAppear) {
                playedAppear = a
                if (rest) {
                    scale.snapTo(1f)
                } else {
                    scale.snapTo(0f)
                    scale.animateTo(1f, grammar["reveal"])
                }
            }
        }
        // Leaving: pressed flat (`confirm`) or opened (`navigate`), then gone.
        LaunchedEffect(exit) {
            val meaning = exit ?: return@LaunchedEffect
            if (rest) scale.snapTo(0f) else scale.animateTo(0f, grammar[meaning])
            state.clearExit(id)
            scale.snapTo(1f)
        }
        // Tearing: a copy of the flap falls away (`dismiss`); the corner shows the tear at once.
        LaunchedEffect(fold?.tears) {
            val f = fold ?: return@LaunchedEffect
            if (f.tears > playedTears) {
                playedTears = f.tears
                fallFrom = dragPx * settle.value
                dragPx = Offset.Zero
                settle.snapTo(0f)
                if (!rest) {
                    falling = true
                    fall.snapTo(0f)
                    fall.animateTo(1f, grammar["dismiss"])
                    falling = false
                }
            }
        }
        // Focus back on the row, once its fold has gone.
        val rowFocus = remember { FocusRequester() }
        var rowFocusable by remember { mutableStateOf(false) }
        val focusRequest = state.focusRequestOf(id)
        LaunchedEffect(focusRequest) {
            if (focusRequest == 0) return@LaunchedEffect
            rowFocusable = true
            runCatching { rowFocus.requestFocus() }
        }

        Box(
            modifier
                .onSizeChanged { rowPx = it }
                .focusRequester(rowFocus)
                .focusProperties { canFocus = rowFocusable }
                .onFocusChanged { if (!it.hasFocus) rowFocusable = false }
                .focusable(),
        ) {
            content()
            if (shown != null) {
                val torn = shown.phase == ConveyDogEarPhase.Torn
                val sideDp = with(density) { conveyDogEarSize(rowPx.width.toDp().value, rowPx.height.toDp().value) }
                val pending = fold != null && fold.appear > playedAppear
                val s = if (pending) 0f else scale.value
                val groundColor = ground.takeOrElse { LocalConveyStyle.current.palette.surface }
                val flapColor = flap.takeOrElse { groundColor }
                val inkColor = ink.takeOrElse { LocalContentColor.current }
                val dirLen = hypot(shown.tearDx, shown.tearDy).let { if (it == 0f) 1f else it }
                val label = conveyDogEarFoldLabel(state.noun(), state.quoted(id), torn)

                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(sideDp.dp)
                        .graphicsLayer {
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(1f, 0f)
                        }
                        .onFocusChanged { state.hold(id, it.isFocused) }
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && !torn &&
                                (event.key == Key.Delete || event.key == Key.Backspace)
                            ) {
                                state.tear(id)
                                true
                            } else {
                                false
                            }
                        }
                        .pointerInput(id, torn) {
                            if (torn) return@pointerInput
                            // Whether this fold holds the dog-ear's one drag; a second finger's drag never does.
                            var mine = false
                            fun release() {
                                if (mine) state.dragging = null
                                mine = false
                            }
                            try {
                                detectDragGestures(
                                    onDragStart = {
                                        mine = state.dragging == null
                                        if (mine) {
                                            state.dragging = id
                                            dragPx = Offset.Zero
                                            scope.launch { settle.snapTo(1f) }
                                        }
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        if (mine) dragPx += amount
                                    },
                                    onDragEnd = end@{
                                        if (!mine) return@end
                                        release()
                                        val at = dragPx
                                        if (conveyDogEarTears(at.x, at.y, teardownPx)) {
                                            state.tear(id, at.x, at.y)
                                        } else {
                                            // Let go short of the mark: the flap settles back onto the corner.
                                            scope.launch {
                                                if (rest) settle.snapTo(0f) else settle.animateTo(0f, grammar["morph"])
                                                dragPx = Offset.Zero
                                            }
                                        }
                                    },
                                    onDragCancel = cancel@{
                                        if (!mine) return@cancel
                                        release()
                                        scope.launch {
                                            if (rest) settle.snapTo(0f) else settle.animateTo(0f, grammar["morph"])
                                            dragPx = Offset.Zero
                                        }
                                    },
                                )
                            } finally {
                                release()
                            }
                        }
                        .clickable(onClickLabel = if (torn) "Undo" else "Save", role = Role.Button) {
                            // A press while a finger is dragging a fold is a second finger: refused.
                            if (state.dragging == null) {
                                if (torn) state.restore(id) else state.commit(id)
                            }
                        }
                        .semantics(mergeDescendants = true) { contentDescription = label },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        // The cut corner: the row's own corner, painted over with the ground.
                        drawPath(
                            Path().apply {
                                moveTo(0f, 0f)
                                lineTo(w, 0f)
                                lineTo(w, h)
                                close()
                            },
                            groundColor,
                        )
                        if (torn) {
                            val edge = Path().apply {
                                moveTo(0f, 0f)
                                lineTo(0.22f * w, 0.14f * h)
                                lineTo(0.3f * w, 0.33f * h)
                                lineTo(0.52f * w, 0.44f * h)
                                lineTo(0.6f * w, 0.66f * h)
                                lineTo(0.82f * w, 0.75f * h)
                                lineTo(w, h)
                            }
                            val dash = 2.dp.toPx()
                            drawPath(
                                edge,
                                inkColor,
                                style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                            )
                        }
                        if (!torn || falling) {
                            val f = fall.value
                            val offset = if (falling) {
                                val away = Offset(shown.tearDx / dirLen, shown.tearDy / dirLen) * (teardownPx * 1.5f)
                                fallFrom + (away - fallFrom) * f
                            } else {
                                dragPx * settle.value
                            }
                            val degrees = if (falling) (if (shown.tearDx >= 0f) 24f else -24f) * f else 0f
                            val alpha = if (falling) 1f - f else 1f
                            translate(offset.x, offset.y) {
                                rotate(degrees, pivot = Offset(w / 2f, h / 2f)) {
                                    // The corner folded over its diagonal: its point lands at the bottom-left.
                                    val flapPath = Path().apply {
                                        moveTo(0f, 0f)
                                        lineTo(w, h)
                                        lineTo(0f, h)
                                        close()
                                    }
                                    drawPath(flapPath, flapColor.copy(alpha = alpha * flapColor.alpha))
                                    drawPath(
                                        flapPath,
                                        inkColor.copy(alpha = alpha * inkColor.alpha),
                                        style = Stroke(width = 1.dp.toPx()),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private inline fun Color.takeOrElse(default: () -> Color): Color = if (this == Color.Unspecified) default() else this

/**
 * The framework's replacement for "Discard unsaved changes?". The dialog stops a person on their
 * way out and makes them decide, about work they cannot see, before they may leave. A dog-ear lets
 * them leave: the edits are kept, by value, and the row they came from shows it on itself, its
 * corner folded like a page marked to come back to. Nothing else says "unsaved".
 *
 * - **Leave with edits:** the caller calls `state.fold(id, draft)`. The top-right corner of the
 *   [ConveyDogEarScope.Item] with that id folds over (`reveal`).
 * - **Re-enter to resume:** the caller opens the row as it always does and calls
 *   `state.resume(id)`, which hands the draft back and opens the fold (`navigate`, the `return`
 *   verb's meaning).
 * - **Press it flat to commit:** a tap, Enter or Space on the fold presses it flat (`confirm`) and
 *   calls `onCommit` with the draft: the caller's signal to save it for real. The act given to
 *   `fold` (an `alter`, `create` or `send`) only words it ("Draft sent").
 * - **Tear it off to discard:** dragging the fold away past [ConveyDogEarTear] (40 dp), or
 *   Delete/Backspace on it, tears it off (`dismiss`). What is left is a Ghost: the row's corner,
 *   torn, with a dashed torn edge, for the state's window (10 s). Pressing it restores the fold,
 *   focus on it holds the window, and its end calls `onDiscard`. Resuming a torn draft lets the
 *   discard stand.
 *
 * ```kotlin
 * val drafts = rememberConveyDogEarState<Note>(onCommit = { id, note, _ -> store.save(id, note) })
 * ConveyDogEar(drafts, label = "Draft") {
 *     notes.forEach { n -> Item(n.id, name = n.title) { NoteRow(n) } }
 * }
 * editor.onLeave = { id, edits -> if (edits != null) drafts.fold(id, edits) }
 * editor.onOpen = { id -> editor.load(drafts.resume(id) ?: store.get(id)) }
 * ```
 *
 * Each fold is a button ("Draft kept for “Groceries”. Press to save it, Delete to discard it";
 * torn, "Draft for “Groceries” discarded. Press to undo") and a polite live region says "Draft
 * kept for …", "Draft saved", "Draft discarded" and "Draft back". Focus returns to the row when
 * the fold it held goes.
 *
 * **Reduced motion** ([ConveyMotionPolicy.Rest]): nothing moves. The fold appears and goes at
 * once, a torn flap is simply gone, and dragging a fold still follows the finger.
 *
 * Differences from convey-web: the draft is an immutable value of [T] rather than a structured
 * clone; the row's name is the `name` argument rather than its text; a draft is kept in the state
 * and drawn when its `Item` is composed, so a row that is not composed (a lazy list's, off
 * screen) keeps its draft, as one not in the DOM does there; and the fold's hit area is its own
 * size.
 *
 * While one finger drags a fold, another finger's drag or press on any fold of the same dog-ear is
 * refused. Each fold comes right after its row's content in the Tab order.
 *
 * Jobs ([ConveyDogEarJobs]): Report (there is unsaved work), Confirm (pressing it flat), and the
 * derived Locate (on the row it belongs to) and Receive (the row receives the edits its editor
 * could not keep).
 *
 * @param label What a draft is called ("Draft"); worded into the announcements.
 * @param ground The colour behind the rows, which paints the cut corner; defaults to the theme's surface.
 * @param flap The folded flap's colour; defaults to [ground].
 * @param color The flap's outline and the torn edge; defaults to the content colour.
 */
@Composable
fun <T : Any> ConveyDogEar(
    state: ConveyDogEarState<T>,
    modifier: Modifier = Modifier,
    label: String? = null,
    ground: Color = Color.Unspecified,
    flap: Color = Color.Unspecified,
    color: Color = Color.Unspecified,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    content: @Composable ConveyDogEarScope<T>.() -> Unit,
) {
    SideEffect { state.label = label }
    val rest = rememberConveyMotionPolicy() == ConveyMotionPolicy.Rest
    val scope = remember(state) { ConveyDogEarScope(state) }
    scope.grammar = grammar
    scope.rest = rest
    scope.ground = ground
    scope.flap = flap
    scope.ink = color
    Box(
        modifier.conveyEmploymentOf(
            declared = setOf(ConveyJob.Report, ConveyJob.Confirm),
            derived = setOf(ConveyJob.Locate, ConveyJob.Receive),
            ambient = false,
        ),
    ) {
        scope.content()
        Box(
            Modifier
                .size(1.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = state.announcement
                },
        )
    }
}
