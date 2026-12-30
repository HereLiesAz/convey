package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Anchor
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Signature
import com.hereliesaz.conveyance.Verb
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyPracticeRegistry
import compose.conveyance.LocalConveyStyle
import compose.conveyance.forAct
import compose.conveyance.rememberConveyMotionPolicy
import compose.conveyance.signatureUnder
import compose.conveyance.timingOf
import kotlinx.coroutines.delay

/** How far a target swells when something lands on it, before the grammar's `confirm` brings it back. */
private const val LandingSwell = 1.04f

/**
 * Whether [signature] carries its subject across the surface to another element: a send to its
 * destination, a creation into its collection. An `enter` travels too, but it is the destination that
 * grows, which is `ConveyEnter(act = ...)`'s to play.
 */
internal fun conveyFlies(signature: Signature): Boolean =
    signature.translates && !signature.morphs && (signature.to == Anchor.Destination || signature.to == Anchor.Collection)

/** Whether an act of [verb] shows at its target when it succeeds: something arrived there, or it changed. */
internal fun conveyLands(verb: Verb): Boolean = verb == Verb.Send || verb == Verb.Create || verb == Verb.Alter

/** Where the travelling subject is, [t] of the way from [from] to [to]: centre to centre, shrinking only as far as it must to fit. */
internal fun conveyFlightRect(from: Rect, to: Rect, t: Float): Rect {
    val fit = minOf(1f, to.width / from.width.coerceAtLeast(1f), to.height / from.height.coerceAtLeast(1f))
    val p = t.coerceIn(0f, 1f)
    val scale = 1f + (fit - 1f) * p
    val center = from.center + (to.center - from.center) * t
    val size = Size(from.width * scale, from.height * scale)
    return Rect(center - Offset(size.width / 2f, size.height / 2f), size)
}

/** What was sent is gone from here once it is there, so it fades into its destination; what was created stays whole until it lands. */
internal fun conveyFlightAlpha(verb: Verb, t: Float): Float {
    val p = t.coerceIn(0f, 1f)
    return if (verb == Verb.Send) 1f - p * p else 1f
}

/**
 * Where a surface's acts land. Every [compose.conveyance.ConveySystem] has one. Elements marked
 * [Modifier.conveyActTarget] are its targets, `ConveyOffer(act = ...)` tells it when an act has
 * succeeded, and a [ConveyActStage] draws what travels between them.
 */
@Stable
class ConveyActStageState {
    internal class Flight(val id: Int, val act: Act, val from: Rect, val shape: Shape, val color: Color)

    private var nextId = 0
    internal val flights = mutableStateListOf<Flight>()
    internal val targets = mutableStateMapOf<String, Rect>()
    private val marked = mutableMapOf<String, LinkedHashMap<Any, Rect>>()
    internal val landings = mutableStateMapOf<String, Pair<Int, Act>>()

    /** How many [ConveyActStage]s are composed: without one, nothing can be drawn between two elements. */
    internal var stages by mutableIntStateOf(0)

    /**
     * Puts [owner]'s [target] at [bounds]. Where several elements carry a name, as in a crossfade, it belongs to
     * the latest of them that can be seen, however often an earlier one is laid out again.
     */
    internal fun placeTarget(target: String, owner: Any, bounds: Rect) {
        marked.getOrPut(target) { LinkedHashMap() }[owner] = bounds
        settle(target)
    }

    /** Forgets [owner]'s [target]. The name goes back to an element that still carries it, if there is one. */
    internal fun removeTarget(target: String, owner: Any) {
        marked[target]?.remove(owner)
        settle(target)
    }

    private fun settle(target: String) {
        val all = marked[target]?.values.orEmpty()
        val bounds = all.lastOrNull { !it.isEmpty } ?: all.lastOrNull()
        if (bounds != null) {
            targets[target] = bounds
        } else {
            marked.remove(target)
            targets.remove(target)
        }
    }

    /** Whether an act is on its way to its target. */
    val inFlight: Boolean get() = flights.isNotEmpty()

    /** The on-screen bounds, in the root, of the element marked as [target], or null when none is composed. */
    fun boundsOf(target: ElementId): Rect? = targets[target.value]

    /**
     * Plays what [act] did, now that it has done it: carries it from [from] to its target if its
     * signature travels, there is a stage to draw it and nothing forbids the movement, and shows it at
     * the target either way. An act whose target is not on screen shows nothing: there is nowhere true to point.
     */
    fun play(act: Act, from: Rect?, shape: Shape, color: Color, policy: ConveyMotionPolicy) {
        val target = act.consequence.target?.value ?: return
        // Scrolled out of sight, a target is still composed, with nothing of it left to land on.
        if (!conveyLands(act.verb) || targets[target]?.isEmpty != false) return
        if (from != null && !from.isEmpty && stages > 0 && conveyFlies(act.signatureUnder(policy))) {
            flights += Flight(nextId++, act, from, shape, color)
        } else {
            land(act)
        }
    }

    internal fun land(act: Act) {
        val target = act.consequence.target?.value ?: return
        landings[target] = nextId++ to act
    }
}

/** The [ConveyActStageState] of the nearest [compose.conveyance.ConveySystem], or null outside one. */
val LocalConveyActStage = staticCompositionLocalOf<ConveyActStageState?> { null }

/**
 * Marks this element as the one an act names as its target: `Act.send(to = ElementId("sent"))`,
 * `Act.create(into = ElementId("list"))`, `Act.alter(target = ElementId("title"))`.
 *
 * When such an act succeeds, its offer sends its subject here (see [ConveyActStage]) and this element
 * takes it: it swells slightly and settles on the act's own `confirm`, heavier for a heavier act.
 * Where nothing may move it is outlined for a moment instead. Outside a
 * [compose.conveyance.ConveySystem] it does nothing.
 */
fun Modifier.conveyActTarget(
    id: ElementId,
    grammar: ConveyGrammar? = null,
): Modifier = composed {
    val stage = LocalConveyActStage.current ?: return@composed Modifier
    val base = grammar ?: LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val outline = LocalConveyStyle.current.palette.primary
    val swell = remember { Animatable(1f) }
    var held by remember { mutableStateOf(false) }
    val landing = stage.landings[id.value]
    // A target that enters after something landed under its name was not there to take it.
    val seen = remember(id) { landing?.first }

    val owner = remember { Any() }

    DisposableEffect(stage, id) {
        onDispose {
            stage.removeTarget(id.value, owner)
        }
    }
    LaunchedEffect(landing) {
        if (landing == null || landing.first == seen) return@LaunchedEffect
        val spec = base.forAct(landing.second)["confirm"]
        if (policy.allowsMotion && spec !is SnapSpec) {
            swell.snapTo(LandingSwell)
            swell.animateTo(1f, spec)
        } else {
            held = true
            try {
                delay(REFUSAL_STILL_MILLIS)
            } finally {
                held = false
            }
        }
    }

    Modifier
        .onGloballyPositioned { stage.placeTarget(id.value, owner, it.boundsInRoot()) }
        .graphicsLayer {
            scaleX = swell.value
            scaleY = swell.value
        }
        .drawWithContent {
            drawContent()
            if (held) drawRect(outline, style = Stroke(2.dp.toPx()))
        }
}

/**
 * The surface acts travel across. Put it once around a screen, inside its `ConveySystem`:
 *
 * ```kotlin
 * ConveySystem {
 *     ConveyActStage(Modifier.fillMaxSize()) {
 *         MessageList(Modifier.conveyActTarget(ElementId("outbox")))
 *         ConveyOffer(act = send, purpose = "Send", phase = phase, onInvoke = { ... }) { ... }
 *     }
 * }
 * ```
 *
 * When an offer's act succeeds (its phase becomes [ConveyOfferPhase.Success]) the act's own
 * [Signature] decides what is seen. A `send` leaves the offer and fades into its destination; a
 * `create` arrives whole in its collection; an `alter` goes nowhere and shows where it changed. The
 * timing is the grammar's ([timingOf]) at the act's own weight and practice ([forAct]). The target is
 * followed while it moves, so what flies lands where the target is and not where it was. Nothing is played for an act
 * that has not succeeded, and it takes no input.
 */
@Composable
fun ConveyActStage(
    modifier: Modifier = Modifier,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val stage = LocalConveyActStage.current
    val practice = LocalConveyPracticeRegistry.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(modifier.onGloballyPositioned { origin = it.positionInRoot() }) {
        content()
        if (stage != null) {
            DisposableEffect(stage) {
                stage.stages++
                onDispose { stage.stages-- }
            }
            stage.flights.forEach { flight ->
                key(flight.id) {
                    val progress = remember { Animatable(0f) }
                    val target = flight.act.consequence.target?.value
                    var lastSeen by remember { mutableStateOf(stage.targets[target] ?: flight.from) }
                    stage.targets[target]?.takeUnless { it.isEmpty }?.let { lastSeen = it }
                    LaunchedEffect(Unit) {
                        val spoken = grammar.forAct(flight.act, practice.operationCount(flight.act.id))
                        try {
                            progress.animateTo(1f, spoken.timingOf(flight.act.verb))
                            stage.land(flight.act)
                        } finally {
                            stage.flights.remove(flight)
                        }
                    }
                    Box(
                        Modifier.fillMaxSize().drawBehind {
                            val at = conveyFlightRect(flight.from, lastSeen, progress.value)
                            translate(at.left - origin.x, at.top - origin.y) {
                                drawOutline(
                                    outline = flight.shape.createOutline(at.size, layoutDirection, this),
                                    color = flight.color,
                                    alpha = conveyFlightAlpha(flight.act.verb, progress.value),
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
