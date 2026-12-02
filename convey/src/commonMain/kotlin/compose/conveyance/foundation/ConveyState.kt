package compose.conveyance.foundation

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import compose.conveyance.ConveyGrammar
import compose.conveyance.LocalConveyGrammar
import kotlinx.coroutines.delay

/**
 * The one vocabulary of states every Convey element speaks. An element declares which of these
 * it can be in; the rest of the library (motion, labels, tests) reads the same nine words.
 *
 * Nothing here is "disabled". A control that cannot act is [Blocked], which leans toward its
 * gate and refuses when pressed; a control that is working is [Yielding], which deforms in place.
 */
enum class ConveyState {
    /** Waiting, and obviously so. Nothing moves. */
    Rest,

    /** Under the finger. Squeezes, springs back on release. */
    Pressed,

    /** Keyboard or switch focus. A ring breathes out from the element. */
    Focused,

    /** Chosen. The fill morphs to the tone; no second highlight appears. */
    Selected,

    /** Cannot act yet. Leans toward its gate; never greyed out. */
    Blocked,

    /** Working. Compresses and fills in place; no spinner. */
    Yielding,

    /** Done. One spring overshoot, then rest. */
    Settled,

    /** Was pressed while [Blocked], or the work failed. Shakes once and says why, in place. */
    Refused,

    /** Was removed. A flat, recoverable trace remains, with undo in it. */
    Residue;

    /** States an element passes through on its own and does not stay in. */
    val isTransient: Boolean get() = this == Pressed || this == Refused || this == Settled

    /** Whether a press does the element's act (as opposed to refusing, resisting, or being done). */
    val acceptsAct: Boolean get() = this == Rest || this == Focused || this == Selected || this == Pressed
}

/**
 * The words an element shows in each state. Labels name the consequence — "Send", never
 * "Continue" — so every state carries its own. A null label means "keep showing whatever the
 * element shows at rest".
 */
@Stable
data class ConveyLabels(
    val rest: String? = null,
    val selected: String? = null,
    val blocked: String? = null,
    val yielding: String? = null,
    val settled: String? = null,
    val refused: String? = null,
    val residue: String? = null,
) {
    /** The label for [state], falling back to [rest]. [ConveyState.Pressed] and [ConveyState.Focused] read as [rest]. */
    fun forState(state: ConveyState): String? = when (state) {
        ConveyState.Rest, ConveyState.Pressed, ConveyState.Focused -> rest
        ConveyState.Selected -> selected ?: rest
        ConveyState.Blocked -> blocked ?: rest
        ConveyState.Yielding -> yielding ?: rest
        ConveyState.Settled -> settled ?: rest
        ConveyState.Refused -> refused ?: blocked ?: rest
        ConveyState.Residue -> residue ?: rest
    }
}

/**
 * Drives the transient parts of the state vocabulary so an app does not hand-write the timers.
 *
 * It owns one [state] and three moves, each of which is a suspending call (launch it from the
 * element's own scope; cancelling it leaves the state where it is):
 * - [refuse]: show [ConveyState.Refused] for the grammar's `refuse` duration, then return to
 *   where the element was.
 * - [yieldWhile]: show [ConveyState.Yielding] while the work runs, then [ConveyState.Settled] for
 *   `settle` and back to [ConveyState.Rest] on success, or refuse on failure.
 *
 * ```kotlin
 * val send = rememberConveyStateController()
 * val scope = rememberCoroutineScope()
 * ConveyField(state = send.state, onSubmit = { scope.launch { send.yieldWhile { api.send() } } })
 * ```
 */
@Stable
class ConveyStateController(
    initial: ConveyState = ConveyState.Rest,
    private val refuseMillis: Long = 260L,
    private val settleMillis: Long = 500L,
) {
    var state: ConveyState by mutableStateOf(initial)
        private set

    /** Sets [state] directly. For states the caller owns (Selected, Blocked, Residue). */
    fun set(next: ConveyState) {
        state = next
    }

    /** Shows [ConveyState.Refused], then [returnTo] (default: where it was, or [ConveyState.Blocked] if it was already refused). */
    suspend fun refuse(returnTo: ConveyState = state.takeUnless { it == ConveyState.Refused } ?: ConveyState.Blocked) {
        state = ConveyState.Refused
        delay(refuseMillis)
        state = returnTo
    }

    /**
     * Runs [work] as [ConveyState.Yielding]. A `true` result settles then rests; `false` refuses
     * (ending at [failedTo]). Returns [work]'s result.
     */
    suspend fun yieldWhile(failedTo: ConveyState = ConveyState.Rest, work: suspend () -> Boolean): Boolean {
        state = ConveyState.Yielding
        val ok = work()
        if (ok) {
            state = ConveyState.Settled
            delay(settleMillis)
            state = ConveyState.Rest
        } else {
            refuse(returnTo = failedTo)
        }
        return ok
    }
}

/** A [ConveyStateController] whose durations come from [grammar]'s `refuse` meaning (and the library's settle time). */
@Composable
fun rememberConveyStateController(
    initial: ConveyState = ConveyState.Rest,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
): ConveyStateController = remember(initial, grammar) {
    ConveyStateController(initial = initial, refuseMillis = grammar.refuseMillis())
}

/** The duration of this grammar's `refuse` motion in milliseconds. A snap (reduced motion) is 0. */
internal fun ConveyGrammar.refuseMillis(): Long = when (val spec = this["refuse"]) {
    is TweenSpec -> spec.durationMillis.toLong()
    is SnapSpec -> 0L
    else -> 260L
}
