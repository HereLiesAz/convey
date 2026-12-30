package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * The framework's replacement for onboarding carousels and empty-state tours. Built first in
 * convey-web (`<convey-understudy>`) and ported here at parity: the same performance, the same
 * Ghost strip, window and words. Differences are listed on [ConveyUnderstudy].
 *
 * A carousel explains a collection before the person has one, in pages they swipe past. An
 * understudy shows it instead, in the collection itself: an empty collection holds one honest
 * example of the thing it will hold, and that example performs its own loop once, at Tell speed,
 * then rests, marked as an example, until the person makes their first real one. Then it leaves
 * as a Ghost they can bring back.
 */

/** What an understudy does (`employment.jobs`): Invite, Identify, Locate and Report. */
val ConveyUnderstudyJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Locate, ConveyJob.Report, ConveyJob.Group)

// Invite, Identify and Locate are derived, so a component credits them rather than declaring them.
private val ConveyUnderstudyDeclaredJobs: Set<ConveyJob> = setOf(ConveyJob.Report, ConveyJob.Group)
private val ConveyUnderstudyDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Locate)

/** Where the example is: not yet performed, performing, at rest, folded to a Ghost, or gone for good. */
enum class ConveyUnderstudyPhase { Waiting, Performing, Resting, Ghost, Gone }

/** The Ghost strip's height. The same 28 as convey-web's `UNDERSTUDY_GHOST_PX`. */
val ConveyUnderstudyGhostHeight: Dp = 28.dp

/** The example's ink at rest. */
const val ConveyUnderstudyRestAlpha: Float = 0.55f

/** How long the Ghost waits before the example leaves for good: core's item-scope reversal window. */
const val ConveyUnderstudyDefaultWindowMillis: Long = 10_000L

/** A box's scale and translation (in px, origin top-left) that puts it onto another's size and place. */
data class ConveyUnderstudyGrowth(val translationX: Float, val translationY: Float, val scaleX: Float, val scaleY: Float)

/**
 * The transform that puts a box of [to]'s size and place onto [from]'s (origin top-left): the
 * first frame of growing out of [from]. The same function as convey-web's `growFrom`.
 */
fun conveyUnderstudyGrowFrom(from: Rect, to: Rect): ConveyUnderstudyGrowth = ConveyUnderstudyGrowth(
    translationX = from.left - to.left,
    translationY = from.top - to.top,
    scaleX = if (to.width > 0f) from.width / to.width else 1f,
    scaleY = if (to.height > 0f) from.height / to.height else 1f,
)

/** What the live region reads for an example: its text and its steps ("Example note: Groceries. Swipe to archive"). */
fun conveyUnderstudyReading(label: String, text: String, steps: List<String>): String {
    val said = text.replace(Regex("\\s+"), " ").trim()
    val parts = mutableListOf("Example $label${if (said.isEmpty()) "" else ": $said"}")
    for (step in steps) {
        val s = step.trim()
        if (s.isNotEmpty()) parts += s.replaceFirstChar { it.uppercaseChar() }
    }
    return parts.joinToString(". ")
}

/**
 * An understudy's state: where the example is, and the rules between its phases. The composable
 * performs; this decides. Created by [rememberConveyUnderstudyState].
 */
@Stable
class ConveyUnderstudyState internal constructor(
    /** How long the Ghost waits before the example leaves for good. */
    val windowMillis: Long,
    private val onDismiss: () -> Unit,
) {
    /** What an item is called ("note"); worded into the announcements. Set by [ConveyUnderstudy]'s `label`. */
    var label: String = "item"
        internal set

    /** Where the example is. */
    var phase: ConveyUnderstudyPhase by mutableStateOf(ConveyUnderstudyPhase.Waiting)
        private set

    /** The latest announcement, published in a polite live region. */
    var announcement: String by mutableStateOf("")
        private set

    /** Whether focus is on the Ghost, which holds its window open. */
    var held: Boolean by mutableStateOf(false)
        internal set

    /** Counts performances; the composable plays the loop each time it changes. */
    internal var performs: Int by mutableIntStateOf(0)
        private set

    /** The collection now has [items] real items: perform when empty, fold when the first arrives. */
    fun update(items: Int) {
        when {
            phase == ConveyUnderstudyPhase.Waiting && items == 0 -> {
                phase = ConveyUnderstudyPhase.Performing
                performs++
            }
            // A collection that already has items never shows the example.
            phase == ConveyUnderstudyPhase.Waiting -> leave(announced = false)
            (phase == ConveyUnderstudyPhase.Resting || phase == ConveyUnderstudyPhase.Performing) && items > 0 -> toGhost()
        }
    }

    /** Plays the loop again (from rest). */
    fun replay() {
        if (phase != ConveyUnderstudyPhase.Resting && phase != ConveyUnderstudyPhase.Performing) return
        phase = ConveyUnderstudyPhase.Performing
        performs++
    }

    /** Brings a Ghost back as the example, at rest. */
    fun restore() {
        if (phase != ConveyUnderstudyPhase.Ghost) return
        held = false
        phase = ConveyUnderstudyPhase.Resting
        announcement = "Example $label back"
    }

    /** Removes the example for good, as the end of the Ghost's window does. */
    fun dismiss() {
        if (phase == ConveyUnderstudyPhase.Gone) return
        leave(announced = true)
    }

    internal fun say(text: String) {
        announcement = text
    }

    /** The loop [run] finished: the example rests (unless a later performance, or the Ghost, took over). */
    internal fun finishPerform(run: Int) {
        if (run == performs && phase == ConveyUnderstudyPhase.Performing) phase = ConveyUnderstudyPhase.Resting
    }

    private fun toGhost() {
        phase = ConveyUnderstudyPhase.Ghost
        announcement = "Example $label removed"
    }

    private fun leave(announced: Boolean) {
        held = false
        phase = ConveyUnderstudyPhase.Gone
        if (announced) onDismiss()
    }
}

/**
 * Remembers a [ConveyUnderstudyState].
 *
 * @param windowMillis How long the Ghost waits before the example leaves for good.
 * @param onDismiss Called once the example has left for good (the window passed, or [ConveyUnderstudyState.dismiss]).
 */
@Composable
fun rememberConveyUnderstudyState(
    windowMillis: Long = ConveyUnderstudyDefaultWindowMillis,
    onDismiss: () -> Unit = {},
): ConveyUnderstudyState {
    require(windowMillis > 0L) { "ConveyUnderstudy: windowMillis must be positive, was $windowMillis." }
    val dismissed by rememberUpdatedState(onDismiss)
    return remember(windowMillis) { ConveyUnderstudyState(windowMillis) { dismissed() } }
}

internal class ConveyUnderstudyStep(val text: String) {
    /** 0 at rest; one pulse runs 0 to 1. */
    val pulse = Animatable(0f)
}

/** What [ConveyUnderstudy]'s example declares: the parts that teach, in order. */
@Stable
class ConveyUnderstudyScope internal constructor() {
    internal val steps = mutableListOf<ConveyUnderstudyStep>()
    internal var ink: Color = Color.Unspecified

    /**
     * A part of the example that pulses once, in order, when it performs. [text] is what it
     * teaches ("swipe to archive"), read out by the live region.
     */
    @Composable
    fun Step(text: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        val step = remember(text) { ConveyUnderstudyStep(text) }
        DisposableEffect(step) {
            steps += step
            onDispose { steps -= step }
        }
        val ring = ink
        Box(
            modifier
                .graphicsLayer {
                    val s = 1f + 0.08f * sin(PI.toFloat() * step.pulse.value)
                    scaleX = s
                    scaleY = s
                }
                .drawWithContent {
                    drawContent()
                    val a = sin(PI.toFloat() * step.pulse.value)
                    if (a > 0f) {
                        drawRect(ring.copy(alpha = ring.alpha * a), style = Stroke(width = 1.dp.toPx()))
                    }
                },
        ) { content() }
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/**
 * The framework's replacement for onboarding carousels and empty-state tours. A collection that
 * starts empty shows one example of itself ([example]), performs it once, and rests; the first
 * real item folds it to a [ConveyUnderstudyGhostHeight] strip that can be brought back.
 *
 * - **The example** is [example]; real items are [items], counted by [itemCount]. The example shows
 *   only while there are none.
 * - **The loop** plays once, when the empty collection is first scrolled into view (any part of
 *   it unclipped in the window; until then it holds its space unseen): the example grows out of
 *   the element marked `Modifier.conveyOrigin(origin)` (the control that creates items) on `tell`,
 *   then each [ConveyUnderstudyScope.Step], in order, pulses once on `tell`. Then the example
 *   settles to rest: 55 % ink and a dashed 1 dp outline (`dismiss`). [ConveyUnderstudyState.replay]
 *   plays it again.
 * - **The example is not operable.** It swallows pointer input and is hidden from accessibility
 *   services: an example that did something would be a lie. The live region reads it once instead
 *   ("Example note: Groceries. Swipe to archive").
 * - **The first Create:** when [itemCount] becomes positive while the example shows, it collapses
 *   to the strip (`dismiss`) with a button laid over it: the Ghost, "Example note removed. Press
 *   to bring it back", for the state's window (10 s). Pressing it brings the example back at rest;
 *   letting the window pass removes it for good and calls `onDismiss`. Focus on the Ghost holds
 *   the window. A collection that already has items when it is first composed never shows the
 *   example, and an example dismissed for good does not return when the collection empties again:
 *   the person has been shown.
 *
 * The Ghost is 28 dp tall, under the touch target, and stays thin: Compose widens its pointer
 * target to the 48 dp minimum without growing the layout.
 *
 * **Reduced motion** ([ConveyMotionPolicy.Rest]): nothing moves. The example is at rest from the
 * start, the collapse is at once, and the live region still reads the example and its steps.
 *
 * Differences from convey-web: the example's text is the [name] argument rather than read off the
 * content; and the
 * example is made inert by consuming pointer input and clearing its semantics (Compose has no
 * `inert`).
 *
 * Jobs ([ConveyUnderstudyJobs]): Report (the collection is empty: this one is an example), Group (the items and their example), and the
 * derived Invite (it shows what to make), Identify (what the collection holds) and Locate (where
 * items will be).
 *
 * @param itemCount How many real items the collection has.
 * @param name What the example is ("Groceries"); read out with its steps.
 * @param label What an item is called ("note"); worded into the announcements.
 * @param origin The key of the `Modifier.conveyOrigin` element the example grows out of, if any.
 * @param items The real items.
 * @param example The example, with its [ConveyUnderstudyScope.Step]s.
 */
@Composable
fun ConveyUnderstudy(
    state: ConveyUnderstudyState,
    itemCount: Int,
    name: String,
    modifier: Modifier = Modifier,
    label: String = "item",
    origin: Any? = null,
    color: Color = Color.Unspecified,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    originRegistry: ConveyOriginRegistry = LocalConveyOriginRegistry.current,
    items: @Composable () -> Unit = {},
    example: @Composable ConveyUnderstudyScope.() -> Unit,
) {
    SideEffect { state.label = label }
    val rest = rememberConveyMotionPolicy() == ConveyMotionPolicy.Rest
    val ink = if (color == Color.Unspecified) LocalContentColor.current else color
    val scope = remember(state) { ConveyUnderstudyScope() }
    scope.ink = ink

    val entrance = remember { Animatable(0f) }
    val blend = remember { Animatable(0f) } // 0: performing, full ink; 1: resting
    val collapse = remember { Animatable(0f) }
    var ownBounds by remember { mutableStateOf<Rect?>(null) }
    var originBounds by remember { mutableStateOf<Rect?>(null) }
    var seen by remember(state) { mutableStateOf(false) } // Latched: scrolling away does not replay.

    LaunchedEffect(itemCount) { state.update(itemCount) }

    // The loop: grow out of the origin, pulse each step once, settle to rest.
    LaunchedEffect(state.performs, seen) {
        val mine = state.performs
        // Under Rest nothing moves, so there is nothing to hold back until it is seen.
        if (mine == 0 || (!seen && !rest)) return@LaunchedEffect
        state.say(conveyUnderstudyReading(label, name, scope.steps.map { it.text }))
        if (rest) {
            entrance.snapTo(1f)
            blend.snapTo(1f)
            state.finishPerform(mine)
            return@LaunchedEffect
        }
        blend.snapTo(0f)
        originBounds = origin?.let { originRegistry.boundsFor(it) }
        entrance.snapTo(0f)
        entrance.animateTo(1f, grammar["tell"])
        for (step in scope.steps.toList()) {
            if (state.performs != mine) return@LaunchedEffect
            step.pulse.snapTo(0f)
            step.pulse.animateTo(1f, grammar["tell"])
            step.pulse.snapTo(0f)
        }
        if (state.performs != mine || state.phase != ConveyUnderstudyPhase.Performing) return@LaunchedEffect
        blend.animateTo(1f, grammar["dismiss"])
        state.finishPerform(mine)
    }

    // The collapse to the Ghost strip, and back.
    LaunchedEffect(state.phase) {
        when (state.phase) {
            ConveyUnderstudyPhase.Ghost -> if (rest) collapse.snapTo(1f) else collapse.animateTo(1f, grammar["dismiss"])
            ConveyUnderstudyPhase.Resting -> {
                blend.snapTo(1f)
                entrance.snapTo(1f)
                if (collapse.value > 0f) if (rest) collapse.snapTo(0f) else collapse.animateTo(0f, grammar["reveal"])
            }
            else -> Unit
        }
    }

    // The Ghost's window: it passes unless focus is on the Ghost.
    LaunchedEffect(state.phase, state.held) {
        if (state.phase == ConveyUnderstudyPhase.Ghost && !state.held) {
            delay(state.windowMillis)
            state.dismiss()
        }
    }

    Column(
        modifier.onGloballyPositioned {
            val visible = it.boundsInWindow()
            if (!seen && visible.width > 0f && visible.height > 0f) seen = true
        }.conveyEmploymentOf(
            declared = ConveyUnderstudyDeclaredJobs,
            // The example cannot be pressed; the Ghost it folds to can.
            derived = if (state.phase == ConveyUnderstudyPhase.Ghost) ConveyUnderstudyDerivedJobs else ConveyUnderstudyDerivedJobs - ConveyJob.Invite,
            ambient = false,
        ),
    ) {
        if (state.phase != ConveyUnderstudyPhase.Gone && state.phase != ConveyUnderstudyPhase.Waiting) {
            val ghostPx = with(androidx.compose.ui.platform.LocalDensity.current) { ConveyUnderstudyGhostHeight.toPx() }
            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val h = lerp(placeable.height.toFloat(), ghostPx, collapse.value).roundToInt()
                        layout(placeable.width, h) { placeable.place(0, 0) }
                    }
                    .clipToBounds(),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        // Unclipped, and followed until seen: it may be laid out off screen and scrolled in.
                        .onGloballyPositioned {
                            if (!seen || ownBounds == null) ownBounds = Rect(it.positionInRoot(), it.size.toSize())
                        }
                        .graphicsLayer {
                            val p = entrance.value
                            val own = ownBounds
                            val from = originBounds
                            transformOrigin = TransformOrigin(0f, 0f)
                            if (from != null && own != null && own.width > 0f && own.height > 0f && p < 1f) {
                                val g = conveyUnderstudyGrowFrom(from, own)
                                scaleX = lerp(g.scaleX, 1f, p)
                                scaleY = lerp(g.scaleY, 1f, p)
                                translationX = lerp(g.translationX, 0f, p)
                                translationY = lerp(g.translationY, 0f, p)
                            } else if (p < 1f) {
                                val s = lerp(0.96f, 1f, p)
                                scaleX = s
                                scaleY = s
                            }
                            // Resting ink, then the fade to the strip's faint trace; hidden once folded.
                            val inkNow = lerp(1f, ConveyUnderstudyRestAlpha, blend.value)
                            alpha = p * lerp(inkNow, 0.22f, collapse.value) * (if (collapse.value >= 1f) 0f else 1f)
                        }
                        .drawWithContent {
                            drawContent()
                            val a = blend.value * (1f - collapse.value)
                            if (a > 0f) {
                                val dash = 4.dp.toPx()
                                drawRect(
                                    ink.copy(alpha = ink.alpha * a),
                                    topLeft = Offset(0.5f, 0.5f),
                                    size = Size(size.width - 1f, size.height - 1f),
                                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.75f))),
                                )
                            }
                        }
                        // The example is not operable: nothing inside it receives a press.
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            }
                        }
                        .clearAndSetSemantics { },
                ) {
                    scope.example()
                }
                if (state.phase == ConveyUnderstudyPhase.Ghost && collapse.value >= 1f) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(ConveyUnderstudyGhostHeight)
                            .drawWithContent {
                                drawContent()
                                val dash = 3.dp.toPx()
                                drawRect(
                                    ink.copy(alpha = ink.alpha * 0.6f),
                                    topLeft = Offset(0.5f, 0.5f),
                                    size = Size(size.width - 1f, size.height - 1f),
                                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                                )
                            }
                            .onFocusChanged { state.held = it.isFocused }
                            .clickable(onClickLabel = "Bring it back", role = Role.Button) { state.restore() }
                            .semantics { contentDescription = "Example ${state.label} removed. Press to bring it back" },
                    ) {
                        Text(
                            "Example ${state.label} · bring back",
                            fontSize = 12.sp,
                            color = ink,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(horizontal = 10.dp)
                                .alpha(0.6f),
                        )
                    }
                }
            }
        }
        items()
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
