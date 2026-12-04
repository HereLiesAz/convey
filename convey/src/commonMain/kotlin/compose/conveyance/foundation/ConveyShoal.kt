package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Consequence
import com.hereliesaz.conveyance.Reversal
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * The framework's replacement for checkboxes and bulk-confirm dialogs, built first in convey-web
 * (`<convey-shoal>`) and ported here at parity: the same lean, the same Ghost thickness, the same
 * gestures and words.
 */

/** The jobs a shoal does (`employment.jobs`): the mass, selected from not, the shared acts, the count, the Ghost. */
val ConveyShoalJobs: Set<ConveyJob> =
    setOf(ConveyJob.Group, ConveyJob.Identify, ConveyJob.Invite, ConveyJob.Report, ConveyJob.Receive)

/** Why a shoal asked for a new selection. */
enum class ConveyShoalReason { Toggle, Range, All, Clear, Destroy, Restore }

/**
 * A shoal's request for a new selection: every id it wants selected, in the order of the shoal's
 * ids, why, and the item the gesture was on when there was one. The shoal changes nothing until
 * the caller passes the selection back.
 */
data class ConveyShoalSelect(val selected: List<String>, val reason: ConveyShoalReason, val id: String? = null)

/** How far one selected item leans: a translation in px and a tilt in degrees (clockwise). */
data class ConveyShoalLean(val dx: Float, val dy: Float, val tilt: Float)

/**
 * How each of the selected [boxes] leans toward the selection's centroid: by [pull] of its
 * distance from it, never more than [maxPx], tilted by up to [maxTilt] degrees in proportion to
 * how much of that lean is sideways (an item left of the centroid tilts clockwise, its top toward
 * the mass). A box at the centroid (a selection of one, the middle of three in a row) does not
 * lean. The same function as convey-web's `shoalLean`.
 */
fun conveyShoalLean(
    boxes: List<Rect>,
    pull: Float = 0.2f,
    maxPx: Float = 10f,
    maxTilt: Float = 1.5f,
): List<ConveyShoalLean> {
    if (boxes.isEmpty()) return emptyList()
    val cx = boxes.sumOf { it.center.x.toDouble() }.toFloat() / boxes.size
    val cy = boxes.sumOf { it.center.y.toDouble() }.toFloat() / boxes.size
    return boxes.map { b ->
        val vx = cx - b.center.x
        val vy = cy - b.center.y
        val d = hypot(vx, vy)
        if (d < 1e-6f) {
            ConveyShoalLean(0f, 0f, 0f)
        } else {
            val m = min(d * pull, maxPx)
            val dx = vx / d * m
            val dy = vy / d * m
            ConveyShoalLean(dx, dy, if (maxPx > 0f) dx / maxPx * maxTilt else 0f)
        }
    }
}

/**
 * The Ghost's thickness for [count] destroyed items: [base] for one, plus [step] for each further
 * item, up to [maxStrata] further items (100 dp at most by default). Linear because a person reads
 * a stack of layers by counting; capped because a residue that grows without bound pushes the rest
 * of the collection off the screen to say "many". [base] is [ConveyReversal]'s residue height.
 */
fun conveyGhostThickness(count: Int, base: Dp = 40.dp, step: Dp = 4.dp, maxStrata: Int = 15): Dp {
    val n = count.coerceAtLeast(1)
    return base + step * min(n - 1, maxStrata)
}

/** [current] with [id] toggled, in [order]. */
internal fun conveyShoalToggle(order: List<String>, current: Set<String>, id: String): List<String> {
    val next = if (id in current) current - id else current + id
    return order.filter { it in next }
}

/** [current] plus every id of [order] from [anchor] to [id] inclusive (just [id] if either is not in [order]). */
internal fun conveyShoalExtend(order: List<String>, current: Set<String>, anchor: String?, id: String): List<String> {
    val a = order.indexOf(anchor ?: id)
    val b = order.indexOf(id)
    val next = current.toMutableSet()
    if (a >= 0 && b >= 0) next += order.subList(min(a, b), maxOf(a, b) + 1) else next += id
    return order.filter { it in next }
}

/** What the live region says for a selection count. */
internal fun conveyShoalCountText(count: Int): String = if (count == 0) "None selected" else "$count selected"

/** How a Ghost's batch ended. */
internal enum class ConveyShoalBatchEnd { Commit, Restore }

/**
 * The Ghost of a [ConveyShoal]: the one batch of destroyed ids that is still reversible, held the
 * way [ConveyReversalState] holds one item, and the ids already committed, which stay hidden
 * until the caller removes them from the shoal. [rememberConveyShoalState] gives it a clock that
 * outlives the element; leaving composition with a batch pending commits it.
 *
 * @param windowMillis How long a Ghost stays reversible by default: a collection's window (30 s),
 *   `behavior.ghost-window`. [destroy] can say otherwise per batch.
 * @param onCommit Called with a batch whose window passed: the caller's signal to delete them for real.
 */
@Stable
class ConveyShoalState(
    val windowMillis: Long = Reversal.Windows.Default.collection,
    private val onCommit: (List<String>) -> Unit = {},
) {
    /** The batch the Ghost stands for, or null. */
    var ghosted: List<String>? by mutableStateOf(null)
        private set

    private val committed = mutableStateMapOf<String, Boolean>()
    private var scope: CoroutineScope? = null
    private var timer: Job? = null
    private var pendingWindow: Long = windowMillis
    private var held = false
    internal var listener: ((batch: List<String>, end: ConveyShoalBatchEnd?) -> Unit)? = null

    /** True when [id] is not shown: in the Ghost's batch, or committed and not yet removed by the caller. */
    fun isHidden(id: String): Boolean = ghosted?.contains(id) == true || committed[id] == true

    /**
     * Collapses [ids] into one Ghost. A batch already pending commits first. Does nothing for no
     * ids. [windowMillis] defaults to the state's; `destroyFor(act)` takes it from an act.
     */
    fun destroy(ids: List<String>, windowMillis: Long = this.windowMillis) {
        if (ids.isEmpty() || ids == ghosted) return
        commit()
        ghosted = ids.toList()
        pendingWindow = windowMillis
        listener?.invoke(ids, null)
        startTimer()
    }

    /** [destroy] with the window core gives [act]'s scope ([Reversal.windowMillis]); [act] must be a reversible destruction. */
    fun destroyFor(act: Act, ids: List<String>) {
        require(act.consequence is Consequence.Destroy && act.inverse != null) {
            "ConveyShoalState.destroyFor(${act.id}): only a reversible destruction (Act.destroy) leaves a Ghost; " +
                "${act.id} is a ${act.verb}${if (act.inverse == null) " with no inverse" else ""}."
        }
        destroy(ids, Reversal.windowMillis(act))
    }

    /** Brings the Ghost's items back, selected again. */
    fun restore() {
        val batch = ghosted ?: return
        stopTimer()
        ghosted = null
        listener?.invoke(batch, ConveyShoalBatchEnd.Restore)
    }

    /** Commits the Ghost's batch now. Its items stay hidden until the caller removes them. */
    fun commit() {
        val batch = ghosted ?: return
        stopTimer()
        ghosted = null
        for (id in batch) committed[id] = true
        listener?.invoke(batch, ConveyShoalBatchEnd.Commit)
        onCommit(batch)
    }

    /** Forgets committed ids that are no longer among [ids]: the caller removed them. */
    internal fun forgetRemoved(ids: Collection<String>) {
        val present = ids.toSet()
        committed.keys.filter { it !in present }.forEach { committed.remove(it) }
    }

    internal fun hold(held: Boolean) {
        if (this.held == held) return
        this.held = held
        if (held) stopTimer() else startTimer()
    }

    internal fun attach(scope: CoroutineScope) {
        this.scope = scope
        startTimer()
    }

    internal fun detach(scope: CoroutineScope) {
        if (this.scope !== scope) return
        stopTimer()
        this.scope = null
    }

    private fun stopTimer() {
        timer?.cancel()
        timer = null
    }

    private fun startTimer() {
        stopTimer()
        val s = scope ?: return
        if (ghosted == null || held) return
        val window = pendingWindow
        timer = s.launch {
            delay(window)
            commit()
        }
    }
}

/** Remembers a [ConveyShoalState] with a clock; a pending Ghost commits when it leaves composition. */
@Composable
fun rememberConveyShoalState(
    windowMillis: Long = Reversal.Windows.Default.collection,
    onCommit: (List<String>) -> Unit = {},
): ConveyShoalState {
    val scope = rememberCoroutineScope()
    val commit by rememberUpdatedState(onCommit)
    val state = remember(windowMillis) { ConveyShoalState(windowMillis) { commit(it) } }
    DisposableEffect(state, scope) {
        state.attach(scope)
        onDispose {
            state.detach(scope)
            state.commit()
        }
    }
    return state
}

/** What [ConveyShoal]'s acts see: the selection they act on, and the bulk destroy. */
@Stable
class ConveyShoalActsScope internal constructor(
    /** The selection, in the shoal's order. */
    val selection: List<String>,
    private val state: ConveyShoalState,
) {
    /** Collapses the selection into one Ghost, held for the state's window. */
    fun destroySelection() = state.destroy(selection)

    /** Collapses the selection into one Ghost, held for core's window for [act]'s scope. */
    fun destroySelection(act: Act) = state.destroyFor(act, selection)
}

/** The press time after which a touch on an item starts a selection: `conveyLongPress`'s default. */
private const val LONG_PRESS_MILLIS = 600L

/** The gap between the mass's bottom edge and the acts that grow from it. */
private val ACTS_GAP = 8.dp

/**
 * The framework's replacement for checkboxes and bulk-confirm dialogs. A checkbox is a second
 * control beside every row, there only to say "this one too", and the bulk act it feeds usually
 * ends in "Delete 12 items?". In a shoal the rows themselves are the selection, and a selection is
 * a thing you can see:
 *
 * - **Selected items lean into one mass.** Each selected item moves a little toward the centroid
 *   of the selection, and tilts toward it when it sits beside it ([conveyShoalLean]), so the
 *   selection reads as one body without a mark on every row (`one-element.identity`). The move is
 *   the grammar's `morph`. A selected item also carries a 1 dp outline, so a selection of one is
 *   still visible; no colour marks it.
 * - **Shared acts grow from the mass's edge.** [acts] exist only while something is selected,
 *   placed 8 dp below the mass's bottom edge at its leading side, entering on `reveal` and leaving
 *   on `dismiss` (`continuity.antecedent`). They overlay what is below the shoal.
 * - **Bulk destroy leaves one Ghost whose thickness is the count.** `destroySelection(act)` in
 *   [acts] collapses the selection into one residue where the first of them was,
 *   [conveyGhostThickness] tall and drawing one hairline per item ("Undo · 3"). Restoring it
 *   brings every item back, selected again; letting the window pass calls [state]'s `onCommit`
 *   with the ids. The window holds while the Ghost has focus. The Ghost takes focus only after a
 *   keyboard delete (a key was the last input, and focus was in a destroyed item or in [acts]);
 *   after a pointer delete focus is left alone and the window runs out on its own, even though the
 *   press may have focused the act it pressed. A reversible destroy offered from
 *   [acts] with `ConveyOffer(act = ...)` is inside this reversal, so it is not reported.
 *
 * **Selection without checkboxes.** A long press (600 ms) or a Ctrl/Cmd-click on an item starts a
 * selection with it. Once something is selected, a tap toggles an item (and does not reach the
 * item's own click), and Shift-click extends from the last item touched. With nothing selected, a
 * tap is the item's own. Keyboard: the items take focus one at a time (one tab stop, roving), the
 * arrows move, Space toggles, Shift+arrow extends, Ctrl/Cmd+A selects all, Home/End jump, Escape
 * clears. Each item publishes `selected` and its place in the collection, and offers Select or
 * Deselect as an accessibility action; a polite live region says how many are selected and what
 * the Ghost did.
 *
 * The caller owns the selection: every gesture calls [onSelect] and changes nothing until
 * [selected] comes back changed, as [ConveyChip] and [ConveySwitch] do.
 *
 * ```kotlin
 * var selected by remember { mutableStateOf(emptySet<String>()) }
 * val ghost = rememberConveyShoalState(onCommit = { ids -> repository.delete(ids) })
 * ConveyShoal(
 *     ids = messages.map { it.id },
 *     selected = selected,
 *     onSelect = { selected = it.selected.toSet() },
 *     state = ghost,
 *     label = "Messages",
 *     acts = {
 *         ConveyOffer(act = deleteSelected, purpose = "Delete selected", phase = ConveyOfferPhase.Invite,
 *             onInvoke = { destroySelection(it) }) { Text("Delete") }
 *     },
 * ) { id, isSelected -> MessageRow(messages.first { it.id == id }) }
 * ```
 *
 * Jobs ([ConveyShoalJobs]): Group, Identify, Invite, Report, Receive.
 *
 * @param ids The items, in order. Committed ids stay hidden until they leave this list.
 * @param selected The selected ids, owned by the caller.
 * @param label The collection's accessible name.
 * @param spacing The gap between items.
 */
@Composable
fun ConveyShoal(
    ids: List<String>,
    selected: Set<String>,
    onSelect: (ConveyShoalSelect) -> Unit,
    modifier: Modifier = Modifier,
    state: ConveyShoalState = rememberConveyShoalState(),
    label: String? = null,
    spacing: Dp = 0.dp,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    acts: (@Composable ConveyShoalActsScope.() -> Unit)? = null,
    item: @Composable (id: String, selected: Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val live = ids.filter { !state.isHidden(it) }
    val selection = live.filter { it in selected }
    val chosen = selection.toSet()
    val latestSelection by rememberUpdatedState(selection)
    val latestLive by rememberUpdatedState(live)
    val latestOnSelect by rememberUpdatedState(onSelect)

    var anchor by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf<String?>(null) }
    var focusTarget by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("") }
    var announcedCount by remember { mutableStateOf<Int?>(null) }
    val boxes = remember { mutableStateMapOf<String, Rect>() }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val ghostFocus = remember { FocusRequester() }
    var ghostWanted by remember { mutableStateOf(false) }
    var ghostHasFocus by remember { mutableStateOf(false) }
    // Where focus is when a batch is destroyed: in one of its items, or in the acts slot, and
    // whether the last input inside the shoal was a key. Only a keyboard delete moves focus to the
    // Ghost. A press focuses a clickable on desktop (and a tabindex element in a browser), so focus
    // alone does not say the person is on the keyboard, and a Ghost focused after a pointer delete
    // would hold its window open forever, since focus holds it.
    val itemsWithFocus = remember { mutableSetOf<String>() }
    var actsHaveFocus by remember { mutableStateOf(false) }
    val lastInputWasKey = remember { booleanArrayOf(true) }

    fun request(ids: List<String>, reason: ConveyShoalReason, id: String? = null) {
        latestOnSelect(ConveyShoalSelect(ids, reason, id))
    }

    fun toggle(id: String) {
        anchor = id
        request(conveyShoalToggle(latestLive, latestSelection.toSet(), id), ConveyShoalReason.Toggle, id)
    }

    fun extend(id: String, from: String? = anchor) {
        request(conveyShoalExtend(latestLive, latestSelection.toSet(), from, id), ConveyShoalReason.Range, id)
    }

    val tabStop = active?.takeIf { it in live } ?: live.firstOrNull()

    // The Ghost reports its batch: the destroyed leave the selection, the restored come back to it.
    SideEffect {
        state.listener = { batch, end ->
            val count = batch.size
            when (end) {
                null -> {
                    status = "$count removed. Undo available."
                    val remaining = latestSelection.filter { it !in batch }
                    announcedCount = remaining.size
                    ghostWanted = lastInputWasKey[0] && (actsHaveFocus || batch.any { it in itemsWithFocus })
                    itemsWithFocus.removeAll(batch.toSet())
                    request(remaining, ConveyShoalReason.Destroy)
                }
                ConveyShoalBatchEnd.Restore -> {
                    status = "$count restored"
                    val back = ids.filter { it in latestSelection || it in batch }
                    announcedCount = back.size
                    request(back, ConveyShoalReason.Restore)
                    // Focus follows the subject: a restore from the focused Ghost focuses the first item back.
                    if (ghostHasFocus) {
                        active = batch.firstOrNull()
                        focusTarget = batch.firstOrNull()
                    }
                }
                ConveyShoalBatchEnd.Commit -> status = ""
            }
        }
    }
    LaunchedEffect(ids) { state.forgetRemoved(ids) }
    LaunchedEffect(selection.size) {
        val previous = announcedCount
        announcedCount = selection.size
        if (previous != null && previous != selection.size) status = conveyShoalCountText(selection.size)
    }
    LaunchedEffect(focusTarget) {
        val target = focusTarget ?: return@LaunchedEffect
        active = target
        requesters[target]?.requestFocus()
        focusTarget = null
    }
    LaunchedEffect(ghostWanted, state.ghosted) {
        if (ghostWanted && state.ghosted != null) ghostFocus.requestFocus()
        ghostWanted = false
    }

    // The lean, from the untransformed boxes of the selected items.
    val members = selection.filter { boxes[it] != null }
    val maxLeanPx = with(density) { 10.dp.toPx() }
    val leans = conveyShoalLean(members.map { boxes.getValue(it) }, maxPx = maxLeanPx).let { list ->
        members.zip(list).toMap()
    }
    val mass: Rect? = members.mapNotNull { boxes[it] }.takeIf { it.isNotEmpty() }?.let { r ->
        Rect(r.minOf { it.left }, r.minOf { it.top }, r.maxOf { it.right }, r.maxOf { it.bottom })
    }

    val ghost = state.ghosted
    val ghostAt = ghost?.let { batch -> ids.indexOfFirst { it in batch } } ?: -1
    val ink = LocalContentColor.current

    Box(
        // Invite (the shared acts), Identify (selected from not) and Receive (the Ghost) are derived
        // jobs: the shoal can show each of them, so it credits them rather than declaring them.
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Group, ConveyJob.Report),
                derived = setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Receive),
                ambient = false,
            )
            .shoalInputModality { lastInputWasKey[0] = it },
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(spacing),
            modifier = Modifier.semantics {
                collectionInfo = CollectionInfo(rowCount = live.size, columnCount = 1)
                if (!label.isNullOrBlank()) contentDescription = label
            },
        ) {
            ids.forEachIndexed { index, id ->
                if (index == ghostAt && ghost != null) {
                    ShoalGhost(
                        count = ghost.size,
                        focusRequester = ghostFocus,
                        onRestore = { state.restore() },
                        onHold = {
                            ghostHasFocus = it
                            state.hold(it)
                        },
                        ink = ink,
                    )
                }
                if (state.isHidden(id)) return@forEachIndexed
                key(id) {
                    val isSelected = id in chosen
                    val lean = leans[id] ?: ConveyShoalLean(0f, 0f, 0f)
                    val dx by animateFloatAsState(lean.dx, grammar["morph"], label = "ConveyShoalDx")
                    val dy by animateFloatAsState(lean.dy, grammar["morph"], label = "ConveyShoalDy")
                    val tilt by animateFloatAsState(lean.tilt, grammar["morph"], label = "ConveyShoalTilt")
                    val requester = requesters.getOrPut(id) { FocusRequester() }
                    val position = live.indexOf(id)
                    ShoalItem(
                        id = id,
                        selected = isSelected,
                        isTabStop = id == tabStop,
                        requester = requester,
                        onPlaced = { boxes[id] = it },
                        dx = { dx }, dy = { dy }, tilt = { tilt },
                        position = position,
                        selecting = { latestSelection.isNotEmpty() },
                        hasAnchor = { anchor != null },
                        onToggle = { toggle(id) },
                        onExtend = { extend(id) },
                        onFocused = { active = id },
                        onFocusWithin = { has -> if (has) itemsWithFocus.add(id) else itemsWithFocus.remove(id) },
                        onKey = { keyAction ->
                            val order = latestLive
                            val at = order.indexOf(id)
                            fun move(to: Int): String? {
                                val next = order.getOrNull(to.coerceIn(0, (order.size - 1).coerceAtLeast(0))) ?: return null
                                active = next
                                focusTarget = next
                                return next
                            }
                            when (keyAction) {
                                ShoalKey.Next, ShoalKey.Previous -> {
                                    move(at + if (keyAction == ShoalKey.Next) 1 else -1)
                                }
                                ShoalKey.ExtendNext, ShoalKey.ExtendPrevious -> {
                                    val from = anchor ?: id
                                    val next = move(at + if (keyAction == ShoalKey.ExtendNext) 1 else -1)
                                    if (next != null) extend(next, from)
                                    next
                                }
                                ShoalKey.First -> move(0)
                                ShoalKey.Last -> move(order.size - 1)
                                ShoalKey.Toggle -> toggle(id).let { null }
                                ShoalKey.Clear -> {
                                    if (latestSelection.isNotEmpty()) request(emptyList(), ConveyShoalReason.Clear)
                                    null
                                }
                                ShoalKey.All -> {
                                    request(order, ConveyShoalReason.All)
                                    null
                                }
                            }
                        },
                        clearAvailable = { latestSelection.isNotEmpty() },
                        content = { item(id, isSelected) },
                    )
                }
            }
        }

        if (acts != null) {
            ShoalActs(
                visible = selection.isNotEmpty() && mass != null,
                at = mass?.let { IntOffset(it.left.roundToInt(), (it.bottom + with(density) { ACTS_GAP.toPx() }).roundToInt()) },
                grammar = grammar,
            ) {
                val scope = remember(selection, state) { ConveyShoalActsScope(selection, state) }
                CompositionLocalProvider(LocalConveyReversalContext provides ConveyReversalContext(act = null)) {
                    Box(
                        Modifier
                            .shoalInputModality { lastInputWasKey[0] = it }
                            .onFocusChanged { actsHaveFocus = it.hasFocus },
                    ) { acts(scope) }
                }
            }
        }

        // The polite live region: the count, and what the Ghost did.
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

/**
 * Reports each input inside: true for a key pressed while focus is inside, false for a pointer
 * press. Both only observe; nothing is consumed. The acts slot carries its own, since it is drawn
 * below the shoal's bounds.
 */
private fun Modifier.shoalInputModality(onInput: (keyboard: Boolean) -> Unit): Modifier = this
    .pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onInput(false)
        }
    }
    .onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown) onInput(true)
        false
    }

internal enum class ShoalKey { Next, Previous, ExtendNext, ExtendPrevious, First, Last, Toggle, Clear, All }

@Composable
private fun ShoalItem(
    id: String,
    selected: Boolean,
    isTabStop: Boolean,
    requester: FocusRequester,
    onPlaced: (Rect) -> Unit,
    dx: () -> Float,
    dy: () -> Float,
    tilt: () -> Float,
    position: Int,
    selecting: () -> Boolean,
    hasAnchor: () -> Boolean,
    onToggle: () -> Unit,
    onExtend: () -> Unit,
    onFocused: () -> Unit,
    onFocusWithin: (Boolean) -> Unit,
    onKey: (ShoalKey) -> String?,
    clearAvailable: () -> Boolean,
    content: @Composable () -> Unit,
) {
    val slop = LocalViewConfiguration.current.touchSlop
    val ink = LocalContentColor.current
    Box(
        modifier = Modifier
            // Before the lean's layer, so the box is the item's untransformed place.
            .onPlaced { onPlaced(Rect(it.positionInParent(), it.size.toSize())) }
            .graphicsLayer {
                translationX = dx()
                translationY = dy()
                rotationZ = tilt()
            }
            .then(if (selected) Modifier.border(1.dp, ink) else Modifier)
            .pointerInput(id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val mods = currentEvent.keyboardModifiers
                    val shift = mods.isShiftPressed
                    val command = mods.isCtrlPressed || mods.isMetaPressed
                    if ((shift && (selecting() || hasAnchor())) || command || selecting()) {
                        // Selecting: this tap is the shoal's, not the item's.
                        down.consume()
                        val up = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                        if (up != null) {
                            up.consume()
                            if (shift && (selecting() || hasAnchor())) onExtend() else onToggle()
                        }
                        return@awaitEachGesture
                    }
                    // Nothing selected: a long press starts a selection; a shorter touch is the item's own.
                    val ended = withTimeoutOrNull(LONG_PRESS_MILLIS) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                            if (!change.pressed) return@withTimeoutOrNull true
                            if ((change.position - down.position).getDistance() > slop) return@withTimeoutOrNull true
                        }
                        @Suppress("UNREACHABLE_CODE")
                        true
                    }
                    if (ended == null) {
                        onToggle()
                        // Swallow the rest of this press, so the release does not also click the item.
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                            if (event.changes.none { it.pressed }) break
                        }
                    }
                }
            }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val action = when (event.key) {
                    Key.DirectionDown, Key.DirectionRight ->
                        if (event.isShiftPressed) ShoalKey.ExtendNext else ShoalKey.Next
                    Key.DirectionUp, Key.DirectionLeft ->
                        if (event.isShiftPressed) ShoalKey.ExtendPrevious else ShoalKey.Previous
                    Key.MoveHome -> ShoalKey.First
                    Key.MoveEnd -> ShoalKey.Last
                    Key.Spacebar -> ShoalKey.Toggle
                    Key.Escape -> if (clearAvailable()) ShoalKey.Clear else null
                    Key.A -> if (event.isCtrlPressed || event.isMetaPressed) ShoalKey.All else null
                    else -> null
                } ?: return@onKeyEvent false
                onKey(action)
                true
            }
            .focusRequester(requester)
            // One tab stop for the whole collection (roving); the arrows move it.
            .focusProperties { canFocus = isTabStop }
            .onFocusChanged {
                if (it.isFocused) onFocused()
                onFocusWithin(it.hasFocus)
            }
            .semantics {
                this.selected = selected
                collectionItemInfo = CollectionItemInfo(rowIndex = position, rowSpan = 1, columnIndex = 0, columnSpan = 1)
                customActions = listOf(
                    CustomAccessibilityAction(if (selected) "Deselect" else "Select") {
                        onToggle()
                        true
                    },
                )
            }
            .focusable(),
    ) {
        content()
    }
}

@Composable
private fun ShoalGhost(
    count: Int,
    focusRequester: FocusRequester,
    onRestore: () -> Unit,
    onHold: (Boolean) -> Unit,
    ink: androidx.compose.ui.graphics.Color,
) {
    val thickness = conveyGhostThickness(count)
    val strataHeight = thickness - conveyGhostThickness(1) + 4.dp
    val lines = min(count, 16)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(thickness)
            .focusRequester(focusRequester)
            .onFocusChanged { onHold(it.hasFocus) }
            .clickable(onClickLabel = "Restore", role = Role.Button) { onRestore() }
            .semantics { contentDescription = "Restore $count ${if (count == 1) "item" else "items"}" }
            .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
            Text("Undo · $count")
        }
        // One hairline per item, as many as the thickness has room for: the count, drawn.
        Canvas(Modifier.fillMaxWidth().height(strataHeight)) {
            val step = 4.dp.toPx()
            val hair = 1.dp.toPx()
            for (i in 0 until lines) {
                val y = i * step
                if (y + hair > size.height) break
                drawRect(ink, topLeft = Offset(0f, y), size = androidx.compose.ui.geometry.Size(size.width, hair))
            }
        }
    }
}

@Composable
private fun ShoalActs(
    visible: Boolean,
    at: IntOffset?,
    grammar: ConveyGrammar,
    content: @Composable () -> Unit,
) {
    val shown = remember { Animatable(0f) }
    var present by remember { mutableStateOf(false) }
    var lastAt by remember { mutableStateOf(IntOffset.Zero) }
    if (at != null) lastAt = at
    LaunchedEffect(visible) {
        if (visible) {
            present = true
            shown.animateTo(1f, grammar["reveal"])
        } else if (present) {
            shown.animateTo(0f, grammar["dismiss"])
            present = false
        }
    }
    if (!present && !visible) return
    Box(
        Modifier
            .offset { lastAt }
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                val s = 0.85f + 0.15f * shown.value
                scaleX = s
                scaleY = s
                alpha = shown.value.coerceIn(0f, 1f)
            },
    ) {
        content()
    }
}
