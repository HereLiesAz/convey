package compose.conveyance.foundation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyDensity
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveySize
import kotlin.math.roundToInt

/**
 * An expand/collapse section. It replaces the accordion that snaps open, the disabled
 * "premium" header that does nothing when tapped, and the spinner that appears beside content
 * which has to load first.
 *
 * Opening is the grammar's `reveal`: the body does not teleport, and it never needs a measured
 * height, because the room it occupies is a fraction (0..1) of its own natural height. The
 * plus morphs into a minus (`morph`) so the header says what the next press will do.
 *
 * - [ConveyState.Rest], [ConveyState.Focused], [ConveyState.Pressed], [ConveyState.Selected],
 *   [ConveyState.Settled] and [ConveyState.Residue] render [expanded] as given. Open is not a
 *   state of its own, it is the [expanded] flag, so the nine states stay the nine states.
 * - [ConveyState.Yielding] is "opening content that has to load": the room opens, a bar fills
 *   in it (`yield`), and the content waits. Hand the state back as [ConveyState.Rest] with
 *   `expanded = true` when the content is ready.
 * - [ConveyState.Blocked] cannot open. The header leans, a lock replaces the plus, and the
 *   reason ([ConveyLabels.blocked]) is printed under the title and published to semantics. A
 *   press calls [onBlockedPress], which is where the caller answers with
 *   [ConveyStateController.refuse].
 * - [ConveyState.Refused] shakes once (`refuse`) and keeps the lock and the reason.
 *
 * ```kotlin
 * val gate = rememberConveyStateController(ConveyState.Blocked)
 * val scope = rememberCoroutineScope()
 * var open by remember { mutableStateOf(false) }
 *
 * ConveyDisclosure(
 *     title = "Warranty",
 *     expanded = open,
 *     onToggle = { open = !open },
 *     state = gate.state,
 *     labels = ConveyLabels(blocked = "Needs a Pro plan to read in full"),
 *     onBlockedPress = { scope.launch { gate.refuse() } },
 * ) {
 *     Text("Two years, parts and labour.")
 * }
 * ```
 *
 * For an accordion (only one open at a time) keep a `Set` of open keys and update it with
 * [conveyDisclosureToggle].
 *
 * **Accessibility.** The header is one merged, focusable node with [Role.Button], and its
 * `stateDescription` is "expanded" or "collapsed", or, while Blocked, Refused or Yielding, the
 * matching label (so a screen reader hears WHY the section cannot open). It is never disabled
 * in the semantics tree. A change of state is announced through a polite live region. Content
 * of a closed section is removed from composition once its collapse has finished.
 *
 * **Verification.** Compiled for desktop and the pure rules are unit tested
 * (`ConveyDisclosureTest`). The motion has not been looked at on a display.
 *
 * @param title The header text. This is the section's label at rest.
 * @param expanded Whether the body is open. Owned by the caller.
 * @param onToggle Called when the header is pressed in a state that accepts the act
 *   ([ConveyState.acceptsAct]).
 * @param modifier Applied to the outermost chain.
 * @param state The state to render. Owned by the caller, see [ConveyStateController].
 * @param labels Words for the states. Only [ConveyLabels.blocked], [ConveyLabels.refused],
 *   [ConveyLabels.yielding] and [ConveyLabels.settled] are printed under the title; the title
 *   itself is the rest label, and "expanded" is not a label because it is not a state.
 * @param style Tone (load bar), shape (`shape.surface`) and density (header height).
 * @param grammar Motion vocabulary. Uses `reveal`, `morph`, `dismiss`, `yield`, `refuse`, `confirm`.
 * @param onBlockedPress Called when the header is pressed while [ConveyState.Blocked].
 * @param content The body. Composed while the section is open or still closing.
 */
@Composable
fun ConveyDisclosure(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    onBlockedPress: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val phase = conveyDisclosurePhase(expanded, state)
    val shape = style.shape.surface
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motionState = conveyPressedMotionState(state, pressed)

    val room by animateFloatAsState(if (phase.roomOpen) 1f else 0f, animationSpec = grammar["reveal"], label = "ConveyDisclosure.room")
    val shown by animateFloatAsState(if (phase.contentShown) 1f else 0f, animationSpec = grammar["reveal"], label = "ConveyDisclosure.content")
    val open by animateFloatAsState(if (phase.roomOpen) 1f else 0f, animationSpec = grammar["morph"], label = "ConveyDisclosure.glyph")
    val lock by animateFloatAsState(if (phase.locked) 1f else 0f, animationSpec = grammar["morph"], label = "ConveyDisclosure.lock")
    val loadAlpha by animateFloatAsState(if (phase.loading) 1f else 0f, animationSpec = grammar["dismiss"], label = "ConveyDisclosure.load")

    val caption = conveyDisclosureCaption(state, labels)
    val lastCaption = remember { ConveyDisclosureCaption() }
    if (caption != null) lastCaption.text = caption
    val captionFraction by animateFloatAsState(if (caption != null) 1f else 0f, animationSpec = grammar["morph"], label = "ConveyDisclosure.caption")

    val description = conveyDisclosureStateDescription(expanded, state, labels)
    val composeBody = phase.roomOpen || room > 0.001f

    Column(
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Report, ConveyJob.Group, ConveyJob.Separate, ConveyJob.Progress),
                derived = setOf(ConveyJob.Invite),
                ambient = false,
            )
            // The engine supplies the lean, the shake and the squeeze. Its own yield fill is a
            // rectangle that would poke past rounded corners, so the fill is the load bar below.
            .conveyStateMotion(motionState, lean = 8.dp, yieldFill = Color.Transparent, grammar = grammar)
            .clip(shape)
            .background(ConveyColor.SurfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = conveyDisclosureHeaderHeight(style.density))
                .conveyFocusRing(shape, ConveyColor.OnSurface, grammar)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                ) {
                    when (conveyDisclosurePress(state)) {
                        ConveyDisclosureAction.Toggle -> onToggle()
                        ConveyDisclosureAction.Refuse -> onBlockedPress()
                        ConveyDisclosureAction.None -> Unit
                    }
                }
                .semantics {
                    stateDescription = description
                    liveRegion = LiveRegionMode.Polite
                }
                .padding(horizontal = ConveySize.Medium + ConveySize.XSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(vertical = ConveySize.Small)) {
                Text(
                    text = title,
                    color = ConveyColor.OnSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.03.em,
                )
                Box(
                    modifier = Modifier
                        .conveyRevealHeight { captionFraction }
                        .graphicsLayer { alpha = captionFraction.coerceIn(0f, 1f) },
                ) {
                    Text(
                        text = lastCaption.text,
                        color = ConveyColor.OnSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        // The header's stateDescription already says this; do not read it twice.
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            ConveyDisclosureGlyph(open = open, lock = lock, color = ConveyColor.OnSurface)
        }

        if (composeBody) {
            Box(modifier = Modifier.fillMaxWidth().conveyRevealHeight { room }) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (loadAlpha > 0.001f) {
                        ConveyDisclosureLoadBar(
                            active = phase.loading,
                            color = style.tone.accent,
                            periodMillis = grammar.yieldPeriodMillis(),
                            maxMotion = grammar.yieldMaxMotion(),
                            modifier = Modifier.graphicsLayer { alpha = loadAlpha.coerceIn(0f, 1f) },
                        )
                    }
                    CompositionLocalProvider(LocalContentColor provides ConveyColor.OnSurfaceVariant) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    val s = shown.coerceIn(0f, 1f)
                                    alpha = s
                                    translationY = -(1f - s) * 6.dp.toPx()
                                }
                                .then(if (phase.contentShown) Modifier else Modifier.clearAndSetSemantics {})
                                .padding(
                                    start = ConveySize.Medium + ConveySize.XSmall,
                                    end = ConveySize.Medium + ConveySize.XSmall,
                                    bottom = ConveySize.Medium + ConveySize.Hairline * 2,
                                ),
                            content = content,
                        )
                    }
                }
            }
        }
    }
}

private class ConveyDisclosureCaption {
    var text: String = ""
}

@Composable
private fun ConveyDisclosureGlyph(open: Float, lock: Float, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = 3.dp.toPx()
        val c = size.height / 2f
        val barsAlpha = (1f - lock).coerceIn(0f, 1f)
        if (barsAlpha > 0f) {
            drawLine(
                color = color.copy(alpha = barsAlpha),
                start = Offset(stroke / 2f, c),
                end = Offset(size.width - stroke / 2f, c),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            // The upright bar turns flat and fades as the section opens: plus becomes minus.
            val vertical = (1f - open).coerceIn(0f, 1f)
            rotate(degrees = 90f * vertical, pivot = center) {
                drawLine(
                    color = color.copy(alpha = barsAlpha * vertical),
                    start = Offset(stroke / 2f, c),
                    end = Offset(size.width - stroke / 2f, c),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
        if (lock > 0f) {
            scale(scale = 0.5f + 0.5f * lock.coerceIn(0f, 1f), pivot = center) {
                drawConveyLockGlyph(color.copy(alpha = lock.coerceIn(0f, 1f)))
            }
        }
    }
}

@Composable
private fun ConveyDisclosureLoadBar(
    active: Boolean,
    color: Color,
    periodMillis: Long,
    maxMotion: ConveyMotionPolicy,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp)
            .conveyYield(
                yield = if (active) ConveyYield.Indeterminate(periodMillis) else ConveyYield.Idle,
                fillColor = color,
                announce = false,
                maxMotion = maxMotion,
            ),
    )
}

// ── Pure rules ───────────────────────────────────────────────────────────────

/** What a disclosure draws for a given [expanded] flag and [ConveyState]. */
internal data class ConveyDisclosurePhase(
    /** Whether the body's room is open (it opens for Yielding, so the load bar has somewhere to be). */
    val roomOpen: Boolean,
    /** Whether the content itself is showing. */
    val contentShown: Boolean,
    /** Whether the load bar runs. */
    val loading: Boolean,
    /** Whether the lock replaces the plus/minus. */
    val locked: Boolean,
)

internal fun conveyDisclosurePhase(expanded: Boolean, state: ConveyState): ConveyDisclosurePhase = when (state) {
    ConveyState.Yielding -> ConveyDisclosurePhase(roomOpen = true, contentShown = false, loading = true, locked = false)
    ConveyState.Blocked, ConveyState.Refused ->
        ConveyDisclosurePhase(roomOpen = false, contentShown = false, loading = false, locked = true)
    else -> ConveyDisclosurePhase(roomOpen = expanded, contentShown = expanded, loading = false, locked = false)
}

/** What pressing a disclosure's header does. */
internal enum class ConveyDisclosureAction { Toggle, Refuse, None }

internal fun conveyDisclosurePress(state: ConveyState): ConveyDisclosureAction = when {
    state == ConveyState.Blocked -> ConveyDisclosureAction.Refuse
    state.acceptsAct -> ConveyDisclosureAction.Toggle
    else -> ConveyDisclosureAction.None
}

/** The text printed under the title, or null when the state has none to say. */
internal fun conveyDisclosureCaption(state: ConveyState, labels: ConveyLabels): String? = when (state) {
    ConveyState.Blocked -> labels.blocked
    ConveyState.Refused -> labels.refused ?: labels.blocked
    ConveyState.Yielding -> labels.yielding
    ConveyState.Settled -> labels.settled
    else -> null
}

/** The header's `stateDescription`. Blocked and Refused say why; the rest say open or closed. */
internal fun conveyDisclosureStateDescription(expanded: Boolean, state: ConveyState, labels: ConveyLabels): String =
    when (state) {
        ConveyState.Blocked -> labels.blocked ?: "locked"
        ConveyState.Refused -> labels.refused ?: labels.blocked ?: "locked"
        ConveyState.Yielding -> labels.yielding ?: "loading"
        else -> if (expanded) "expanded" else "collapsed"
    }

/** The header's drawn height: the density's control height plus 4 dp, never under the 48 dp touch floor. */
internal fun conveyDisclosureHeaderHeight(density: ConveyDensity): Dp =
    maxOf(density.controlHeight, ConveySize.Component.MinTouchTarget) + 4.dp

/**
 * The open set after [key] is pressed. With [exclusive] (an accordion) opening one closes the
 * others; without it, sections open and close independently. Pressing an open section closes it
 * either way.
 */
fun <K> conveyDisclosureToggle(open: Set<K>, key: K, exclusive: Boolean): Set<K> = when {
    key in open -> open - key
    exclusive -> setOf(key)
    else -> open + key
}

// ── Shared by ConveySheet and ConveyMenu ─────────────────────────────────────

/** A press squeezes an element that would accept it; every other state is rendered as given. */
internal fun conveyPressedMotionState(state: ConveyState, pressed: Boolean): ConveyState =
    if (pressed && state.acceptsAct && state != ConveyState.Pressed) ConveyState.Pressed else state

/**
 * Maps one overall progress onto the progress of item [index] of [count], so items arrive one
 * after another on a single animation instead of on timers (and so the stagger follows the
 * grammar's speed and collapses under reduced motion for free). The first item starts at once,
 * the last starts [share] of the way in, and everyone is done when the overall progress is.
 * A spring's overshoot (overall above 1) is passed on to every item; below 0 is clamped.
 */
internal fun conveyStaggerProgress(overall: Float, index: Int, count: Int, share: Float = 0.45f): Float {
    if (count <= 1) return overall.coerceAtLeast(0f)
    val s = share.coerceIn(0f, 0.9f)
    val start = s * index.coerceIn(0, count - 1) / (count - 1)
    val t = (overall - start) / (1f - s)
    return if (t <= 1f) t.coerceAtLeast(0f) else 1f + (overall - 1f).coerceAtLeast(0f)
}

/**
 * Lays the content out at its natural size and reports [fraction] (0..1) of its height, clipped.
 * This is the spec's grid-row `0fr` to `1fr`: a body that never needs a measured height.
 */
internal fun Modifier.conveyRevealHeight(fraction: () -> Float): Modifier = this
    .clipToBounds()
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height * fraction().coerceIn(0f, 1f)).roundToInt()
        layout(placeable.width, height) { placeable.place(0, 0) }
    }

/**
 * A fill that sweeps inside [shape] while [active], for elements whose own `yield` fill (a plain
 * rectangle from [conveyStateMotion]) would poke past rounded corners. Place it first in a Box,
 * under the content.
 */
@Composable
internal fun ConveyShapedYieldFill(
    active: Boolean,
    shape: Shape,
    color: Color,
    periodMillis: Long,
    maxMotion: ConveyMotionPolicy,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .conveyYield(
                yield = if (active) ConveyYield.Indeterminate(periodMillis) else ConveyYield.Idle,
                fillColor = color,
                shape = shape,
                announce = false,
                maxMotion = maxMotion,
            ),
    )
}

/** A padlock in a 24-unit box scaled to the draw area: the glyph for "cannot, and here is why". */
internal fun DrawScope.drawConveyLockGlyph(color: Color) {
    val s = size.minDimension / 24f
    val stroke = Stroke(width = 2.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawRoundRect(
        color = color,
        topLeft = Offset(5f * s, 11f * s),
        size = Size(14f * s, 9f * s),
        cornerRadius = CornerRadius(2f * s, 2f * s),
        style = stroke,
    )
    val shackle = Path().apply {
        moveTo(8f * s, 11f * s)
        lineTo(8f * s, 8f * s)
        arcTo(
            rect = androidx.compose.ui.geometry.Rect(8f * s, 4f * s, 16f * s, 12f * s),
            startAngleDegrees = 180f,
            sweepAngleDegrees = 180f,
            forceMoveTo = false,
        )
        lineTo(16f * s, 11f * s)
    }
    drawPath(shackle, color = color, style = stroke)
}
