package compose.conveyance.foundation

import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Consequence
import com.hereliesaz.conveyance.Reversal
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.forAct
import compose.conveyance.tokens.ConveyShape
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The framework's replacement for confirmation dialogs, undo snackbars, and trash/archive
 * round-trips.
 *
 * A destroyed subject does not vanish behind a modal, and its undo does not live in a bar at
 * the bottom of the screen that steals the space and then leaves. It collapses in place into a
 * compact, reversible residue — occupying the space it held, in the position it held, for a
 * window. Tapping the residue restores the subject. Letting the window elapse lets it go.
 *
 * The reversal is located in the world, which is where a person's hand already is — not in a
 * modal before the fact, and not in an orphaned report after it.
 *
 * Not named `ConveyGhost`: "Ghost" in the Conveyance framework means exactly this, the reversible
 * residue of a destroyed subject, and the library no longer has a weight tier of that name, so
 * the word is free for the one concept. The type is named for what it does instead.
 *
 * Elapsed windows commit to the caller through [onCommit]: [items] is this state's own copy, so
 * without the callback nothing outside it would ever learn that a deletion became final.
 *
 * ```kotlin
 * val state = rememberConveyReversalState(
 *     initial = messages,
 *     onCommit = { repository.delete(it) },
 * )
 *
 * LazyColumn {
 *     items(state.items, key = { it.id }) { message ->
 *         ConveyReversal(item = message, state = state) {
 *             MessageRow(message, onDelete = { state.destroy(message) })
 *         }
 *     }
 * }
 * ```
 *
 * The window is timed by the state, on the scope [rememberConveyReversalState] gives it, so it
 * still runs when the pending row scrolls out of a lazy list. A state built with the constructor
 * and no [scope] has no clock of its own: [ConveyReversal] times the window instead, which only
 * works while the pending row stays composed.
 *
 * @param initial The items to start with.
 * @param windowMillis The default length of a reversal window; [destroy] can override it per
 *   call. The framework's guidance is that this scales with the weight of what was destroyed: a
 *   single message is quick to reconsider, a whole conversation deserves longer.
 * @param scope The scope that times windows, or null for none (see above).
 * @param onCommit Called with each item whose window elapsed (or that [commit] finalised), after
 *   it left [items]. Not called for a restored item.
 */
@Stable
class ConveyReversalState<T>(
    initial: List<T> = emptyList(),
    val windowMillis: Long = DEFAULT_WINDOW_MILLIS,
    scope: CoroutineScope? = null,
    private val onCommit: (T) -> Unit = {},
) {
    var items: List<T> by mutableStateOf(initial)
        private set

    var pending: T? by mutableStateOf(null)
        private set

    private var scope: CoroutineScope? = scope
    private var timer: Job? = null
    private var pendingWindowMillis: Long = windowMillis

    /** Whether this state times its own windows, so [ConveyReversal] need not. */
    internal val timesItself: Boolean get() = scope != null

    /**
     * Marks [item] for destruction: it starts showing its residue instead of its ordinary
     * content. Only one reversal window is open at a time — a prior pending item commits
     * immediately first. Destroying the item that is already pending does nothing: its window
     * keeps running rather than being committed and reopened without a clock.
     *
     * @param windowMillis How long [item] stays reversible.
     */
    fun destroy(item: T, windowMillis: Long = this.windowMillis) {
        if (pending == item) return
        commit()
        pending = item
        pendingWindowMillis = windowMillis
        startTimer()
    }

    /** Cancels the pending destruction. [pending] returns to ordinary display. */
    fun restore() {
        timer?.cancel()
        timer = null
        pending = null
    }

    /**
     * Commits the pending destruction immediately, removing it from [items] and reporting it to
     * `onCommit`. Called automatically when a window elapses; safe to call when nothing is
     * pending.
     */
    fun commit() {
        val toRemove = pending ?: return
        timer?.cancel()
        timer = null
        items = items - toRemove
        pending = null
        onCommit(toRemove)
    }

    /** Gives this state a clock. A window already open starts timing again from its full length. */
    internal fun attach(scope: CoroutineScope) {
        this.scope = scope
        if (pending != null) startTimer()
    }

    /** Takes the clock away if it is [scope]'s; an open window then waits for [attach] or [commit]. */
    internal fun detach(scope: CoroutineScope) {
        if (this.scope === scope) {
            timer?.cancel()
            timer = null
            this.scope = null
        }
    }

    /** Restores a saved pending item without opening a window; [attach] opens one. */
    internal fun restorePending(item: T) {
        pending = item
    }

    private fun startTimer() {
        timer?.cancel()
        val clock = scope ?: return
        val millis = pendingWindowMillis
        timer = clock.launch {
            delay(millis)
            commit()
        }
    }

    companion object {
        const val DEFAULT_WINDOW_MILLIS = 4000L
    }
}

/**
 * Saves a [ConveyReversalState]'s items and its pending item across process and configuration
 * changes (rotation), so a deletion the person already made, or has not yet committed, is not
 * resurrected. [itemSaver] saves one item. A pending item is restored as pending and gets a full
 * window again once the state is given a clock ([rememberConveyReversalState] does).
 *
 * If an item cannot be saved nothing is saved.
 */
fun <T : Any> conveyReversalStateSaver(
    itemSaver: Saver<T, Any>,
    windowMillis: Long = ConveyReversalState.DEFAULT_WINDOW_MILLIS,
    onCommit: (T) -> Unit = {},
): Saver<ConveyReversalState<T>, Any> = Saver(
    save = { state ->
        val saved = ArrayList<Any>()
        for (item in state.items) {
            saved += with(itemSaver) { save(item) } ?: return@Saver null
        }
        val pendingIndex = state.pending?.let { state.items.indexOf(it) } ?: -1
        arrayListOf(saved, pendingIndex)
    },
    restore = { value ->
        val parts = value as List<*>
        val items = (parts[0] as List<*>).map { itemSaver.restore(it as Any) ?: return@Saver null }
        val pendingIndex = parts[1] as Int
        ConveyReversalState(items, windowMillis, scope = null, onCommit = onCommit).also { state ->
            if (pendingIndex in items.indices) state.restorePending(items[pendingIndex])
        }
    },
)

/**
 * Remembers a [ConveyReversalState] that times its own windows on a scope that outlives the rows
 * it serves. Pass [itemSaver] to keep the items and the pending deletion across rotation.
 *
 * @param itemSaver Saves one item; null keeps the state in memory only.
 * @param onCommit Called with each item whose window elapsed. The latest lambda is used, so it
 *   may capture changing values.
 */
@Composable
fun <T : Any> rememberConveyReversalState(
    initial: List<T> = emptyList(),
    windowMillis: Long = ConveyReversalState.DEFAULT_WINDOW_MILLIS,
    itemSaver: Saver<T, Any>? = null,
    onCommit: (T) -> Unit = {},
): ConveyReversalState<T> {
    val scope = rememberCoroutineScope()
    val latestOnCommit = rememberUpdatedState(onCommit)
    val commit: (T) -> Unit = remember { { item -> latestOnCommit.value(item) } }
    val state = if (itemSaver != null) {
        rememberSaveable(saver = conveyReversalStateSaver(itemSaver, windowMillis, commit)) {
            ConveyReversalState(initial, windowMillis, scope = null, onCommit = commit)
        }
    } else {
        remember { ConveyReversalState(initial, windowMillis, scope = null, onCommit = commit) }
    }
    DisposableEffect(state, scope) {
        state.attach(scope)
        onDispose { state.detach(scope) }
    }
    return state
}

/**
 * Wraps a single item's display. When [item] is [ConveyReversalState.pending] in [state], this
 * collapses to [residueContent] (a compact, tappable "undo" residue) until the window elapses and
 * the state commits the destruction via [ConveyReversalState.commit]. Tapping the residue
 * restores the item via [ConveyReversalState.restore].
 *
 * Only the residue is interactive: an ordinary row carries no click handling from here, so its
 * own controls (a delete button) stay reachable, to touch and to assistive technology. The residue
 * is a [Role.Button] labelled [undoLabel] and a polite live region, so the deletion and the way
 * back from it are announced where focus already is.
 *
 * @param windowMillis How long the residue stays reversible when this composable has to time the
 *   window itself (a [state] with no scope); null uses the state's own length. A state that times
 *   itself uses the length given to its constructor or to [ConveyReversalState.destroy]. For a
 *   destruction declared as a conveyance-core `Act`, the overload taking `act` defaults this to
 *   core's window for the act's scope instead.
 * @param residueHeight The collapsed height while showing [residueContent].
 * @param residueShape The collapsed shape while showing [residueContent].
 * @param undoLabel The action label of the residue and the text of the default residue. Reword
 *   or translate it here.
 */
@Composable
fun <T> ConveyReversal(
    item: T,
    state: ConveyReversalState<T>,
    windowMillis: Long? = null,
    residueHeight: Dp = 40.dp,
    residueShape: Shape = ConveyShape.Small,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    undoLabel: String = "Undo",
    residueContent: @Composable () -> Unit = { androidx.compose.material3.Text(undoLabel) },
    content: @Composable () -> Unit,
) {
    ConveyReversalHost(
        item, state, windowMillis, residueHeight, residueShape, grammar, modifier,
        context = ConveyReversalContext(act = null),
        undoLabel = undoLabel,
        residueContent = residueContent,
        content = content,
    )
}

/**
 * [ConveyReversal] for a destruction declared as a conveyance-core [Act]: the residue that
 * renders [act]'s inverse, held for core's recovery window for the act's scope
 * ([Reversal.windowMillis]: 4 s for a detail, 10 s for an item, 30 s for a collection, 60 s for
 * everything) unless [windowMillis] says otherwise.
 *
 * [act] must be a reversible destruction, made by `Act.destroy` (which always carries an
 * inverse). An irreversible one (`Act.destroyIrreversibly`) has nothing to restore and no
 * window, so it is refused here with an [IllegalArgumentException]; offer it without a reversal.
 * Offer the act itself from [content] with `ConveyOffer(act = act, ...)`, whose `onInvoke` calls
 * [ConveyReversalState.destroy]:
 *
 * ```kotlin
 * ConveyReversal(item = message, state = reversalState, act = deleteMessage) {
 *     ConveyOffer(
 *         act = deleteMessage,
 *         purpose = "Delete this message",
 *         phase = ConveyOfferPhase.Invite,
 *         onInvoke = { reversalState.destroy(message) },
 *     ) { Text("Delete") }
 * }
 * ```
 */
@Composable
fun <T> ConveyReversal(
    item: T,
    state: ConveyReversalState<T>,
    act: Act,
    windowMillis: Long = Reversal.windowMillis(act),
    residueHeight: Dp = 40.dp,
    residueShape: Shape = ConveyShape.Small,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    undoLabel: String = "Undo",
    residueContent: @Composable () -> Unit = { androidx.compose.material3.Text(undoLabel) },
    content: @Composable () -> Unit,
) {
    require(act.consequence is Consequence.Destroy && act.inverse != null) {
        "ConveyReversal(act = ${act.id}): only a reversible destruction (Act.destroy) leaves a residue; " +
            "${act.id} is a ${act.verb}${if (act.inverse == null) " with no inverse" else ""}."
    }
    val spoken = remember(grammar, act.weight) { grammar.forAct(act) }
    ConveyReversalHost(
        item, state, windowMillis, residueHeight, residueShape, spoken, modifier,
        context = ConveyReversalContext(act = act),
        undoLabel = undoLabel,
        residueContent = residueContent,
        content = content,
    )
}

/** What a [ConveyReversal] tells the content it wraps: that it is inside one, and for which act, if any. */
internal class ConveyReversalContext(val act: Act?)

/** The nearest enclosing [ConveyReversal]'s context, or null outside one. Read by `ConveyOffer(act = ...)`. */
internal val LocalConveyReversalContext = staticCompositionLocalOf<ConveyReversalContext?> { null }

@Composable
private fun <T> ConveyReversalHost(
    item: T,
    state: ConveyReversalState<T>,
    windowMillis: Long?,
    residueHeight: Dp,
    residueShape: Shape,
    grammar: ConveyGrammar,
    modifier: Modifier,
    context: ConveyReversalContext,
    undoLabel: String,
    residueContent: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val isPending = state.pending == item

    if (!state.timesItself) {
        LaunchedEffect(isPending, item) {
            if (isPending) {
                delay(windowMillis ?: state.windowMillis)
                state.commit()
            }
        }
    }

    ConveyStateHost(
        state = isPending,
        targetShape = if (isPending) residueShape else ConveyShape.None,
        targetHeight = if (isPending) residueHeight else null,
        grammar = grammar,
        modifier = modifier,
        // Inside the clip, so the press indication follows the residue's shape; absent entirely
        // on an ordinary row, which must not be marked disabled and swallow its own controls.
        contentModifier = if (isPending) {
            Modifier
                .conveyEmploymentOf(
                    declared = setOf(ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Interrupt),
                    derived = setOf(ConveyJob.Invite, ConveyJob.Receive),
                    ambient = false,
                )
                // The residue is the destruction's confirmation, and pressing it takes it back.
                .conveyJobEvidence(setOf(ConveyJob.Confirm, ConveyJob.Interrupt))
                .clickable(onClickLabel = undoLabel, role = Role.Button) { state.restore() }
                .semantics { liveRegion = LiveRegionMode.Polite }
        } else {
            Modifier
        },
    ) { pending ->
        if (pending) {
            residueContent()
        } else {
            CompositionLocalProvider(LocalConveyReversalContext provides context) { content() }
        }
    }
}
