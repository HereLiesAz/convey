package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Verb
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.forAct
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/*
 * The framework's replacement for offline banners and retry toasts. Built first in convey-web
 * (`<convey-tether>`) and ported here: the same rules, distances and words.
 *
 * A banner says "You are offline" somewhere else on the screen, about everything at once; a toast
 * says "Couldn't send. Retry?" and leaves. Neither is drawn on the thing that did not arrive. In a
 * tether a network Act is still accepted while offline, and each sent item shows, on itself, how
 * far it got (`one-element.per-element`):
 *
 * - Offline, it hangs: the item leaves its place toward its destination and stops short, on a
 *   slack line drawn from the item to the destination (`reveal`). The slack is the whole offline
 *   message: nothing else says "offline", and nothing is greyed.
 * - Online again, the lines tighten (`morph`) and each flight goes on: `onSend` is the caller's
 *   signal to perform the real send. The tether never sends. Sending while online skips the hang.
 * - The caller reports the outcome: `land(id)` draws the line into the destination and settles
 *   the item (`confirm`); `refuse(id, reason)` runs the line back into the item, which returns and
 *   resists once (`refuse`), and the reason stays under the item, in words, until it is sent again
 *   or cleared.
 * - Pull it back to cancel: while it hangs the item is a control. A tap, Enter or Space, the
 *   accessibility click, or dragging it back away from the destination past 40 dp takes it back
 *   (`navigate`, the `return` verb's meaning) and calls `onCancel`. The tap or drag does not also
 *   reach a control inside the item.
 */

/** Where a tethered item is: at rest, hanging offline, flying online, or home again with a refusal. */
enum class ConveyTetherPhase { Idle, Hanging, Flying, Refused }

/** The jobs a tether does (`employment.jobs`); [ConveyJob.Receive] (a refusal comes home) is credited as derived. */
val ConveyTetherJobs: Set<ConveyJob> =
    setOf(ConveyJob.Progress, ConveyJob.Warn, ConveyJob.Interrupt, ConveyJob.Report, ConveyJob.Receive)

private val ConveyTetherDeclaredJobs: Set<ConveyJob> = ConveyTetherJobs - ConveyJob.Receive

/** How far a hanging item may be dragged back, away from its destination, before it is taken back. */
val ConveyTetherPullBack = 40.dp

/** The most an item hangs toward its destination, and the fraction of the gap between their centres. */
internal val ConveyTetherHangMax = 16.dp
internal const val CONVEY_TETHER_HANG_FRACTION = 0.15f

/** The most a slack line sags, and the fraction of its length. */
internal val ConveyTetherSagMax = 48.dp
internal const val CONVEY_TETHER_SAG_FRACTION = 0.3f

/** Movement under this is a tap, not a drag. */
private val ConveyTetherDragSlop = 4.dp

/**
 * The line and the hang for an item at rest in [item] going to [destination], in one coordinate
 * space. [offset] is how far the item hangs toward the destination (a 15 % share of the gap between
 * their centres, at most [hangMaxPx]); the line runs from [from] (the item's edge where the line
 * between the centres crosses it, moved by the hang) to [to] (the destination's edge, likewise).
 * Taut, it is a straight line; slack, a quadratic through [slackControl].
 */
data class ConveyTetherGeometry(
    val offset: Offset,
    val from: Offset,
    val to: Offset,
    val slackControl: Offset,
)

/** [ConveyTetherGeometry] for [item] going to [destination]; pure, distances in px. */
fun conveyTetherGeometry(item: Rect, destination: Rect, hangMaxPx: Float = 16f, sagMaxPx: Float = 48f): ConveyTetherGeometry {
    val ci = item.center
    val cd = destination.center
    val dx = cd.x - ci.x
    val dy = cd.y - ci.y
    val d = sqrt(dx * dx + dy * dy)
    val ux = if (d == 0f) 0f else dx / d
    val uy = if (d == 0f) 0f else dy / d
    val hang = min(hangMaxPx, d * CONVEY_TETHER_HANG_FRACTION)
    val offset = Offset(ux * hang, uy * hang)
    val from = edgeToward(item, dx, dy) + offset
    val to = edgeToward(destination, -dx, -dy)
    return ConveyTetherGeometry(offset, from, to, conveyTetherSlackControl(from, to, 1f, sagMaxPx))
}

/**
 * The control point of a quadratic from [from] to [to] that sags by [amount] (1 = fully slack) of
 * 30 % of its length, at most [sagMaxPx], across the line on its lower side (the right of a
 * vertical line, which cannot hang down without folding onto itself). A quadratic's midpoint sits
 * halfway to its control, so the control is twice the sag out.
 */
fun conveyTetherSlackControl(from: Offset, to: Offset, amount: Float, sagMaxPx: Float = 48f): Offset {
    val lx = to.x - from.x
    val ly = to.y - from.y
    val length = sqrt(lx * lx + ly * ly)
    val sag = min(sagMaxPx, length * CONVEY_TETHER_SAG_FRACTION) * amount.coerceIn(0f, 1f)
    var nx = if (length == 0f) 0f else -ly / length
    var ny = if (length == 0f) 0f else lx / length
    if (ny < 0f || (ny == 0f && nx < 0f)) {
        nx = -nx
        ny = -ny
    }
    return Offset((from.x + to.x) / 2f + nx * sag * 2f, (from.y + to.y) / 2f + ny * sag * 2f)
}

private fun edgeToward(b: Rect, dx: Float, dy: Float): Offset {
    val c = b.center
    val tx = if (dx == 0f) Float.POSITIVE_INFINITY else b.width / 2f / kotlin.math.abs(dx)
    val ty = if (dy == 0f) Float.POSITIVE_INFINITY else b.height / 2f / kotlin.math.abs(dy)
    val t = min(tx, ty)
    return if (t.isFinite()) Offset(c.x + dx * t, c.y + dy * t) else c
}

/** How a tether words an act's verb: "Sending" / "sent". convey-web's table. */
internal fun conveyTetherPhrase(verb: Verb?): ConveyVerbPhrase = when (verb) {
    Verb.Create -> ConveyVerbPhrase("Creating", "created", "not created")
    Verb.Alter -> ConveyVerbPhrase("Saving", "saved", "not saved")
    Verb.Destroy -> ConveyVerbPhrase("Deleting", "deleted", "not deleted")
    else -> ConveyVerbPhrase("Sending", "sent", "not sent")
}

/** What the tether asks its items to show, in order. */
internal enum class ConveyTetherEvent { Hang, Fly, Tighten, Land, Refuse, Cancel }

/** One item's flight. */
@Stable
internal class ConveyTetherFlight(val id: String, act: Act?, val seq: Long) {
    var act: Act? by mutableStateOf(act)
    var phase: ConveyTetherPhase by mutableStateOf(ConveyTetherPhase.Idle)
    var reason: String? by mutableStateOf(null)
    var event: ConveyTetherEvent by mutableStateOf(ConveyTetherEvent.Hang)
    var events: Int by mutableIntStateOf(0)

    fun emit(e: ConveyTetherEvent) {
        event = e
        events++
    }
}

/**
 * The flights of one [ConveyTether]: which items hang, fly or came home refused, and the
 * connection. The caller owns the work and reports it: [send] starts a flight, [onSend] is the
 * signal to do the real send (at once when [online], else when it comes back), and [land] /
 * [refuse] report how it went.
 *
 * Compose has no portable network signal, so [online] is the caller's to keep true (Android's
 * `ConnectivityManager`, a failing health check, anything that knows better); setting it back to
 * true tightens every hanging line and flies each one, in the order they were sent.
 *
 * @param onSend The real send of an item should happen now. Called once per flight.
 * @param onHang An item was accepted while offline and hangs.
 * @param onCancel A hanging item was taken back; the caller decides where its draft goes.
 */
@Stable
class ConveyTetherState(
    online: Boolean = true,
    private val onSend: (id: String, act: Act?) -> Unit = { _, _ -> },
    private val onHang: (id: String, act: Act?) -> Unit = { _, _ -> },
    private val onCancel: (id: String, act: Act?) -> Unit = { _, _ -> },
) {
    private val flights = mutableStateMapOf<String, ConveyTetherFlight>()
    private var nextSeq = 0L
    private var onlineState by mutableStateOf(online)

    /** What the item is called in announcements ("Message"); set by [ConveyTether]'s `label`. */
    internal var label: String? = null

    /** The latest announcement, published in a polite live region. */
    var announcement: String by mutableStateOf("")
        private set

    /** Whether the network is reachable. Becoming true flies every hanging item, in sending order. */
    var online: Boolean
        get() = onlineState
        set(value) {
            if (value == onlineState) return
            onlineState = value
            if (value) flyHanging()
        }

    /** Where the item [id] is in its flight. */
    fun phaseOf(id: String): ConveyTetherPhase = flights[id]?.phase ?: ConveyTetherPhase.Idle

    /** The reason a refused item came home with, or null. */
    fun reasonOf(id: String): String? = flights[id]?.takeIf { it.phase == ConveyTetherPhase.Refused }?.reason

    internal fun flightOf(id: String): ConveyTetherFlight? = flights[id]

    /**
     * Sends the item [id]: flies it now when [online], hangs it when not. [act], when given, must
     * cross the network (core's `Act.crossesNetwork`: true for a `send` unless declared otherwise,
     * and for any act declared so), or this throws: there is nothing for the line to hang from.
     * Sending an item that already hangs or flies only re-reads the connection; sending a refused
     * item forgets its reason and tries again.
     */
    fun send(id: String, act: Act? = null) {
        require(id.isNotBlank()) { "A tethered item needs an id." }
        if (act != null) {
            require(act.crossesNetwork) {
                "\"${act.id.value}\" does not cross the network: a tether holds an act that needs a remote party."
            }
        }
        val existing = flights[id]
        if (existing != null && (existing.phase == ConveyTetherPhase.Hanging || existing.phase == ConveyTetherPhase.Flying)) {
            if (act != null) existing.act = act
            if (existing.phase == ConveyTetherPhase.Hanging && onlineState) fly(existing, tighten = true)
            return
        }
        val flight = ConveyTetherFlight(id, act, nextSeq++)
        flights[id] = flight
        if (onlineState) fly(flight, tighten = false) else hang(flight)
    }

    /** The caller's report that the real send of [id] succeeded: the line goes in and the item settles. */
    fun land(id: String) {
        val f = flights[id] ?: return
        if (f.phase != ConveyTetherPhase.Flying && f.phase != ConveyTetherPhase.Hanging) return
        f.phase = ConveyTetherPhase.Idle
        f.emit(ConveyTetherEvent.Land)
        announcement = "${subject()} ${phrase(f).done}"
    }

    /**
     * The caller's report that [id] was refused: the line runs back into the item, which returns
     * and resists once, and [reason] stays under it until it is sent again or [clear]ed.
     */
    fun refuse(id: String, reason: String) {
        val f = flights[id] ?: return
        if (f.phase != ConveyTetherPhase.Flying && f.phase != ConveyTetherPhase.Hanging) return
        val text = reason.trim()
        val words = phrase(f)
        f.phase = ConveyTetherPhase.Refused
        f.reason = text.ifEmpty { words.undone.replaceFirstChar { it.uppercaseChar() } }
        f.emit(ConveyTetherEvent.Refuse)
        announcement = "${subject()} ${words.undone}${if (text.isEmpty()) "" else ": $text"}"
    }

    /** Takes a hanging item back: the line returns into the item and [onCancel] is called. */
    fun cancel(id: String) {
        val f = flights[id] ?: return
        if (f.phase != ConveyTetherPhase.Hanging) return
        f.phase = ConveyTetherPhase.Idle
        f.emit(ConveyTetherEvent.Cancel)
        announcement = "${subject()} taken back"
        onCancel(id, f.act)
    }

    /** Forgets a refused item's reason (the caller dismissed it, or removed the item). */
    fun clear(id: String) {
        if (flights[id]?.phase == ConveyTetherPhase.Refused) flights.remove(id)
    }

    /** A finished flight's item has settled: forget it. */
    internal fun settled(id: String, flight: ConveyTetherFlight) {
        if (flights[id] === flight && flight.phase == ConveyTetherPhase.Idle) flights.remove(id)
    }

    private fun hang(f: ConveyTetherFlight) {
        f.phase = ConveyTetherPhase.Hanging
        f.emit(ConveyTetherEvent.Hang)
        announcement = "${subject()} waiting for a connection"
        onHang(f.id, f.act)
    }

    private fun fly(f: ConveyTetherFlight, tighten: Boolean) {
        val wasHanging = tighten && f.phase == ConveyTetherPhase.Hanging
        f.phase = ConveyTetherPhase.Flying
        f.emit(if (wasHanging) ConveyTetherEvent.Tighten else ConveyTetherEvent.Fly)
        if (!wasHanging) announcement = "${phrase(f).doing} ${subject().lowercase()}"
        onSend(f.id, f.act)
    }

    private fun flyHanging() {
        val hanging = flights.values.filter { it.phase == ConveyTetherPhase.Hanging }.sortedBy { it.seq }
        if (hanging.isEmpty()) return
        announcement = "Back online, ${phrase(hanging.first()).doing.lowercase()} ${hanging.size}"
        for (f in hanging) fly(f, tighten = true)
    }

    private fun phrase(f: ConveyTetherFlight): ConveyVerbPhrase = conveyTetherPhrase(f.act?.verb)

    private fun subject(): String = conveySubject(label, "Item")
}

/** Remembers a [ConveyTetherState]; the callbacks are read fresh on every call. */
@Composable
fun rememberConveyTetherState(
    online: Boolean = true,
    onSend: (id: String, act: Act?) -> Unit = { _, _ -> },
    onHang: (id: String, act: Act?) -> Unit = { _, _ -> },
    onCancel: (id: String, act: Act?) -> Unit = { _, _ -> },
): ConveyTetherState {
    val send by rememberUpdatedState(onSend)
    val hang by rememberUpdatedState(onHang)
    val cancel by rememberUpdatedState(onCancel)
    return remember {
        ConveyTetherState(
            online = online,
            onSend = { id, act -> send(id, act) },
            onHang = { id, act -> hang(id, act) },
            onCancel = { id, act -> cancel(id, act) },
        )
    }
}

/** A line as one item draws it: a quadratic in root coordinates, showing the part `[start, end]`. */
internal class ConveyTetherLine(val from: Offset, val to: Offset, val control: Offset, val start: Float, val end: Float)

/** What [ConveyTether]'s content declares: its destinations and its items. */
@Stable
class ConveyTetherScope internal constructor(internal val state: ConveyTetherState) {
    internal var origin by mutableStateOf(Offset.Zero)
    internal val destinations = mutableStateMapOf<String, Rect>()
    internal val destinationOrder = mutableStateListOf<String>()
    internal val lines = mutableStateMapOf<String, () -> ConveyTetherLine?>()
    internal var grammar: ConveyGrammar = ConveyGrammar.Default
    internal var rest: Boolean = false

    /**
     * Marks where items fly to. An item goes to the destination named by its act's consequence
     * target (a send's `to`), else to the first destination marked.
     */
    fun Modifier.tetherDestination(name: String): Modifier = composed {
        DisposableEffect(name) {
            if (name !in destinationOrder) destinationOrder += name
            onDispose {
                destinationOrder -= name
                destinations.remove(name)
            }
        }
        onGloballyPositioned { destinations[name] = it.boundsInRoot() }
    }

    internal fun destinationFor(act: Act?): Rect? {
        val named = act?.consequence?.target?.value
        if (named != null) destinations[named]?.let { return it }
        return destinationOrder.firstOrNull()?.let { destinations[it] }
    }

    /**
     * An item the tether can send by [id]. Its place is measured at rest; while it hangs it
     * becomes a button that takes it back; a refusal's reason is laid out under it.
     */
    @Composable
    fun TetherItem(id: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val density = LocalDensity.current
        val hangMaxPx = with(density) { ConveyTetherHangMax.toPx() }
        val sagMaxPx = with(density) { ConveyTetherSagMax.toPx() }
        val pullBackPx = with(density) { ConveyTetherPullBack.toPx() }
        val slopPx = with(density) { ConveyTetherDragSlop.toPx() }
        val flight = state.flightOf(id)
        val phase = flight?.phase ?: ConveyTetherPhase.Idle
        val grammar = grammar
        val rest = rest

        var home by remember { mutableStateOf<Rect?>(null) }
        val destination = destinationFor(flight?.act)
        val geometry = home?.let { h -> destination?.let { conveyTetherGeometry(h, it, hangMaxPx, sagMaxPx) } }
        val currentGeometry = rememberUpdatedState(geometry)

        val hang = remember { Animatable(0f) }
        val pull = remember { Animatable(0f) }
        val start = remember { Animatable(0f) }
        val end = remember { Animatable(0f) }
        val slack = remember { Animatable(1f) }
        val shake = remember { Animatable(0f) }
        var lineShown by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        suspend fun Animatable<Float, AnimationVector1D>.go(target: Float, meaning: String) {
            val spoken = flight?.act?.let { grammar.forAct(it) } ?: grammar
            if (rest) snapTo(target) else animateTo(target, spoken[meaning])
        }

        LaunchedEffect(flight, flight?.events) {
            val f = flight ?: return@LaunchedEffect
            if (f.events == 0) return@LaunchedEffect
            val event = f.event
            coroutineScope {
                when (event) {
                    ConveyTetherEvent.Hang, ConveyTetherEvent.Fly -> {
                        lineShown = true
                        slack.snapTo(if (event == ConveyTetherEvent.Hang) 1f else 0f)
                        start.snapTo(0f)
                        end.snapTo(0f)
                        launch { end.go(1f, "reveal") }
                        launch { hang.go(1f, "reveal") }
                    }
                    ConveyTetherEvent.Tighten -> {
                        lineShown = true
                        start.snapTo(0f)
                        end.snapTo(1f)
                        launch { slack.go(0f, "morph") }
                        launch { hang.go(1f, "morph") }
                        launch { pull.go(0f, "morph") }
                    }
                    ConveyTetherEvent.Land -> {
                        launch { start.go(1f, "confirm") }
                        launch { hang.go(0f, "confirm") }
                        launch { pull.go(0f, "confirm") }
                    }
                    ConveyTetherEvent.Refuse -> {
                        launch { end.go(0f, "refuse") }
                        launch { pull.go(0f, "refuse") }
                        launch {
                            hang.go(0f, "refuse")
                            if (!rest) shake.playRefuseShake(grammar)
                        }
                    }
                    ConveyTetherEvent.Cancel -> {
                        launch { end.go(0f, "navigate") }
                        launch { hang.go(0f, "navigate") }
                        launch { pull.go(0f, "navigate") }
                    }
                }
            }
            if (event == ConveyTetherEvent.Land || event == ConveyTetherEvent.Refuse || event == ConveyTetherEvent.Cancel) {
                lineShown = false
                state.settled(id, f)
            }
        }

        // The line, read in the tether's draw phase so it redraws per frame without recomposing.
        DisposableEffect(id) {
            lines[id] = line@{
                val g = currentGeometry.value
                if (!lineShown || g == null) return@line null
                val away = awayFrom(g.offset)
                val p = pull.value
                val rest0 = g.from - g.offset
                val from = rest0 + g.offset * hang.value + away * p
                val amount = slack.value * (1f - p / pullBackPx).coerceIn(0f, 1f)
                ConveyTetherLine(from, g.to, conveyTetherSlackControl(from, g.to, amount, sagMaxPx), start.value, end.value)
            }
            onDispose { lines.remove(id) }
        }

        val hanging = phase == ConveyTetherPhase.Hanging
        val takeBack = if (hanging) {
            Modifier
                .pointerInput(id) {
                    awaitEachGesture {
                        // Initial pass, as ConveyFuse does: a tap on a hanging item takes it back and
                        // does not also reach a control inside it, which sees the press only after this.
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        down.consume()
                        var moved = false
                        var released = false
                        var p = 0f
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                released = true
                                change.consume()
                                break
                            }
                            val v = change.position - down.position
                            if (!moved && v.getDistance() < slopPx) continue
                            moved = true
                            change.consume()
                            val g = currentGeometry.value ?: continue
                            val away = awayFrom(g.offset)
                            // Only motion away from the destination counts: the line is pulled back.
                            p = max(-g.offset.getDistance(), v.x * away.x + v.y * away.y)
                            val target = p
                            scope.launch { pull.snapTo(target) }
                        }
                        when {
                            !released -> scope.launch { pull.go(0f, "morph") }
                            !moved || p >= pullBackPx -> state.cancel(id)
                            // Let go short of the mark: it swings back to where it hangs.
                            else -> scope.launch { pull.go(0f, "morph") }
                        }
                    }
                }
                .onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.Spacebar)) {
                        state.cancel(id)
                        true
                    } else {
                        false
                    }
                }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    stateDescription = "Waiting for a connection"
                    onClick(label = "Take back") {
                        state.cancel(id)
                        true
                    }
                }
                .focusable()
        } else {
            Modifier
        }

        val reason = if (phase == ConveyTetherPhase.Refused) flight?.reason else null
        val shakePx = with(density) { 6.dp.toPx() }
        Column(modifier) {
            // The outer box stays in place, so it measures the item at rest and takes the gestures
            // in fixed coordinates; the inner one carries the hang.
            Box(
                Modifier
                    .onGloballyPositioned { home = it.boundsInRoot() }
                    .then(takeBack),
            ) {
                Box(
                    Modifier.graphicsLayer {
                        val o = currentGeometry.value?.offset ?: Offset.Zero
                        val away = awayFrom(o)
                        translationX = o.x * hang.value + away.x * pull.value + conveyRefuseShakeOffset(shake.value, shakePx)
                        translationY = o.y * hang.value + away.y * pull.value
                    },
                ) { content() }
            }
            if (reason != null) {
                Text(reason, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

private fun awayFrom(offset: Offset): Offset {
    val len = offset.getDistance()
    return if (len == 0f) Offset.Zero else Offset(-offset.x / len, -offset.y / len)
}

/**
 * A surface whose network Acts hang where they are while offline, on a slack line toward where
 * they are going, instead of an offline banner or a retry toast. Mark destinations with
 * [ConveyTetherScope.tetherDestination] and items with [ConveyTetherScope.TetherItem]:
 *
 * ```
 * val tether = rememberConveyTetherState(
 *     online = connected,
 *     onSend = { id, _ -> api.send(id) { ok -> if (ok) tether.land(id) else tether.refuse(id, "Ada blocked new messages") } },
 *     onCancel = { id, _ -> returnToComposer(id) },
 * )
 * LaunchedEffect(connected) { tether.online = connected }
 * ConveyTether(tether, label = "Message") {
 *     Column {
 *         Text("Ada", Modifier.tetherDestination("thread"))
 *         TetherItem("m1") { Bubble("See you at six") }
 *     }
 * }
 * // when the person sends:
 * tether.send("m1", Act.send("message.send", SubjectId("m1"), ElementId("thread")))
 * ```
 *
 * Reduced motion ([ConveyMotionPolicy.Rest]): nothing travels. The hang and the slack are drawn
 * where they are, and tightening, landing and returning happen at once. The words do not change: a
 * polite live region says "Message waiting for a connection", "Back online, sending 2", "Message
 * sent", "Message not sent: <reason>" and "Message taken back"; a hanging item is a button whose
 * click label is "Take back".
 *
 * Jobs ([ConveyTetherJobs]): Progress, Warn, Interrupt, Report, and Receive (derived).
 *
 * @param label What the items are ("Message"); worded into the announcements.
 * @param color The line's colour; defaults to the content colour.
 */
@Composable
fun ConveyTether(
    state: ConveyTetherState,
    modifier: Modifier = Modifier,
    label: String? = null,
    color: Color = Color.Unspecified,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    content: @Composable ConveyTetherScope.() -> Unit,
) {
    SideEffect { state.label = label }
    val rest = rememberConveyMotionPolicy() == ConveyMotionPolicy.Rest
    val ink = if (color == Color.Unspecified) LocalContentColor.current else color
    val scope = remember(state) { ConveyTetherScope(state) }
    scope.grammar = grammar
    scope.rest = rest
    Box(
        modifier
            .conveyEmploymentOf(declared = ConveyTetherDeclaredJobs, derived = setOf(ConveyJob.Receive), ambient = false)
            .onGloballyPositioned { scope.origin = it.positionInRoot() }
            .drawWithContent {
                drawContent()
                val origin = scope.origin
                for (source in scope.lines.values) {
                    val line = source() ?: continue
                    val path = Path().apply {
                        moveTo(line.from.x - origin.x, line.from.y - origin.y)
                        quadraticTo(
                            line.control.x - origin.x, line.control.y - origin.y,
                            line.to.x - origin.x, line.to.y - origin.y,
                        )
                    }
                    conveyPerimeterSegment(path, line.start, line.end, closed = false)?.let {
                        drawPath(it, ink, style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
                    }
                }
            },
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
