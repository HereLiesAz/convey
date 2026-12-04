package compose.conveyance.foundation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import compose.conveyance.ConveyDensity
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveySize
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** Which way a [ConveyMenu]'s items rise out of its trigger. */
enum class ConveyMenuDirection {
    /** Items rise above the trigger. Item 0 is the one nearest to it. The spec's default. */
    Up,

    /** Items fall below the trigger. Item 0 is the one nearest to it. */
    Down,
}

/**
 * One entry of a [ConveyMenu]. Every item carries its own [state] (and its own [labels]), because
 * an item is an element, not a row of text: it can be [ConveyState.Settled] (just chosen),
 * [ConveyState.Blocked] (cannot be chosen yet, and says why), [ConveyState.Refused] (was pressed
 * while blocked) or [ConveyState.Yielding] (working).
 *
 * @param label The item's text.
 * @param state The item's state. Owned by the caller.
 * @param labels The item's words. [ConveyLabels.blocked] is the reason a Blocked item prints.
 * @param key Identity, for [ConveyMenu]'s item composition. Defaults to [label].
 */
@Immutable
data class ConveyMenuItem(
    val label: String,
    val state: ConveyState = ConveyState.Rest,
    val labels: ConveyLabels = ConveyLabels(),
    val key: Any = label,
)

/**
 * A menu anchored to its trigger. It replaces the dropdown that appears from nowhere, and the
 * greyed-out entry that gives no reason: a [ConveyState.Blocked] item stays fully alive, leans
 * toward its gate, prints why, and refuses when pressed.
 *
 * The trigger unfolds the menu: the items rise out of it one after another (`reveal`), and the
 * trigger itself shrinks to a round close button (`morph`), so there is one thing to press to
 * open and the same thing to press to close. Choosing an item is the caller's: it hands the item
 * [ConveyState.Settled] (which fills with the tone and shows a check, with `confirm`'s
 * overshoot) and then sets [expanded] to false.
 *
 * The items are drawn in a [Popup] positioned against the trigger, so the menu is not clipped by
 * its parent. Outside presses and Escape ask to close through [onExpandedChange]. A press on the
 * trigger that is itself the outside press is not allowed to close and reopen the menu.
 *
 * ```kotlin
 * var open by remember { mutableStateOf(false) }
 * var chosen by remember { mutableStateOf<String?>(null) }
 * val scope = rememberCoroutineScope()
 *
 * ConveyMenu(
 *     label = "ACTIONS",
 *     expanded = open,
 *     onExpandedChange = { open = it },
 *     items = listOf(
 *         ConveyMenuItem("Duplicate", if (chosen == "Duplicate") ConveyState.Settled else ConveyState.Rest),
 *         ConveyMenuItem("Move"),
 *         ConveyMenuItem("Delete", ConveyState.Blocked, ConveyLabels(blocked = "Needs Pro")),
 *     ),
 *     onItemClick = { item -> chosen = item.label; scope.launch { delay(600); open = false } },
 * )
 * ```
 *
 * **Accessibility.** The trigger is a [Role.Button] with `stateDescription` "expanded" or
 * "collapsed" (or the reason, when it is Blocked, Refused or Yielding). Each item is a
 * [Role.Button]; a Blocked, Refused, Yielding, Settled or Selected item's `stateDescription` is its
 * label ("Needs Pro", "done", ...), so the reason is spoken. Nothing is marked disabled. Items
 * can be reached with the keyboard (the popup takes focus) and Escape closes it. Arrow-key
 * movement between items is the platform's default focus traversal, not custom.
 *
 * **Verification.** Compiled for desktop and the pure rules are unit tested. The popup
 * positioning, the stagger and the trigger morph have not been looked at on a display, and the
 * outside-press guard is reasoned from how popups deliver presses, not observed.
 *
 * @param label The trigger's text at rest.
 * @param items The entries. Item 0 is nearest the trigger whichever [direction] is used.
 * @param expanded Whether the menu is open. Owned by the caller. A trigger that is not in a state
 *   that accepts the act never opens, whatever this says.
 * @param onExpandedChange Called with the wanted value when the trigger, an outside press or
 *   Escape asks to open or close the menu.
 * @param onItemClick Called when an item is pressed in a state that accepts the act.
 * @param modifier Applied to the box that anchors the popup (the trigger's own footprint).
 * @param state The trigger's state. Blocked means "the menu cannot open yet": the trigger leans and
 *   prints [ConveyLabels.blocked].
 * @param labels The trigger's words per state. The trigger prints `labels.forState(state)`, or
 *   [label] when that is null.
 * @param style Tone (trigger and settled items), shape (`shape.control`), density (heights).
 * @param grammar Motion vocabulary. Uses `reveal`, `dismiss`, `morph`, `confirm`, `refuse`, `yield`.
 * @param direction Which way items rise.
 * @param triggerWidth The trigger's width at rest. It shrinks to its height while open.
 * @param onBlockedPress Called when the trigger is pressed while Blocked.
 * @param onBlockedItemClick Called when an item is pressed while Blocked. This is where the
 *   caller answers with a refusal on that item.
 */
@Composable
fun ConveyMenu(
    label: String,
    items: List<ConveyMenuItem>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onItemClick: (ConveyMenuItem) -> Unit,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    direction: ConveyMenuDirection = ConveyMenuDirection.Up,
    triggerWidth: Dp = 150.dp,
    onBlockedPress: () -> Unit = {},
    onBlockedItemClick: (ConveyMenuItem) -> Unit = {},
) {
    val open = expanded && conveyMenuCanOpen(state)
    val openness = remember { Animatable(0f) }
    LaunchedEffect(open, grammar) {
        if (open) openness.animateTo(1f, grammar["reveal"]) else openness.animateTo(0f, grammar["dismiss"])
    }
    val t by animateFloatAsState(if (open) 1f else 0f, animationSpec = grammar["morph"], label = "ConveyMenu.trigger")
    val visible = open || openness.value > 0f

    val shape = style.shape.control
    val height = conveyMenuControlHeight(style.density)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motionState = conveyPressedMotionState(state, pressed)
    val guard = remember { ConveyMenuDismissGuard() }

    Box(
        modifier = modifier.conveyEmploymentOf(
            declared = setOf(ConveyJob.Group, ConveyJob.Report, ConveyJob.Interrupt, ConveyJob.Confirm),
            derived = setOf(ConveyJob.Invite),
            ambient = false,
        ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(lerp(triggerWidth, height, t.coerceIn(0f, 1f)))
                .height(height)
                .conveyStateMotion(motionState, lean = 10.dp, yieldFill = Color.Transparent, grammar = grammar)
                .conveyFocusRing(shape, style.tone.onAccent, grammar)
                .clip(shape)
                .background(style.tone.accent)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                    val action = conveyMenuTriggerAction(state)
                    if (action == ConveyMenuTriggerAction.Toggle) {
                        if (conveyMenuShouldToggle(guard.millisSinceDismiss())) onExpandedChange(!expanded)
                    } else if (action == ConveyMenuTriggerAction.Refuse) {
                        onBlockedPress()
                    }
                }
                .semantics {
                    stateDescription = conveyMenuTriggerDescription(open, state, labels)
                    liveRegion = LiveRegionMode.Polite
                },
            contentAlignment = Alignment.Center,
        ) {
            ConveyShapedYieldFill(
                active = state == ConveyState.Yielding,
                shape = shape,
                color = style.tone.onAccent.copy(alpha = 0.22f),
                periodMillis = grammar.yieldPeriodMillis(),
                maxMotion = grammar.yieldMaxMotion(),
            )
            Text(
                text = labels.forState(state) ?: label,
                color = style.tone.onAccent,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.09.em,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .padding(horizontal = ConveySize.Small)
                    .graphicsLayer { alpha = (1f - t).coerceIn(0f, 1f) },
            )
            Canvas(
                modifier = Modifier
                    .size(18.dp)
                    .clearAndSetSemantics {}
                    .graphicsLayer {
                        val p = t.coerceIn(0f, 1f)
                        alpha = p
                        rotationZ = -90f * (1f - p)
                        scaleX = 0.5f + 0.5f * p
                        scaleY = 0.5f + 0.5f * p
                    },
            ) {
                drawConveyCloseGlyph(style.tone.onAccent)
            }
        }

        if (visible) {
            val gapPx = with(androidx.compose.ui.platform.LocalDensity.current) { ConveySize.Small.roundToPx() }
            val positioner = remember(direction, gapPx) { ConveyMenuPositionProvider(direction, gapPx) }
            Popup(
                popupPositionProvider = positioner,
                onDismissRequest = {
                    if (expanded) {
                        guard.mark()
                        onExpandedChange(false)
                    }
                },
                properties = PopupProperties(focusable = true),
            ) {
                ConveyMenuList(
                    items = items,
                    openness = openness.value,
                    direction = direction,
                    style = style,
                    grammar = grammar,
                    onItemClick = onItemClick,
                    onBlockedItemClick = onBlockedItemClick,
                )
            }
        }
    }
}

@Composable
private fun ConveyMenuList(
    items: List<ConveyMenuItem>,
    openness: Float,
    direction: ConveyMenuDirection,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onItemClick: (ConveyMenuItem) -> Unit,
    onBlockedItemClick: (ConveyMenuItem) -> Unit,
) {
    // Item 0 is nearest the trigger, so going up it is drawn last.
    val ordered = if (direction == ConveyMenuDirection.Up) items.indices.reversed() else items.indices
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (index in ordered) {
            val item = items[index]
            androidx.compose.runtime.key(item.key) {
                ConveyMenuItemRow(
                    item = item,
                    progress = conveyStaggerProgress(openness, index, items.size),
                    index = index,
                    direction = direction,
                    style = style,
                    grammar = grammar,
                    onClick = {
                        when (conveyMenuItemAction(item.state)) {
                            ConveyMenuItemAction.Choose -> onItemClick(item)
                            ConveyMenuItemAction.Refuse -> onBlockedItemClick(item)
                            ConveyMenuItemAction.None -> Unit
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ConveyMenuItemRow(
    item: ConveyMenuItem,
    progress: Float,
    index: Int,
    direction: ConveyMenuDirection,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onClick: () -> Unit,
) {
    val shape = style.shape.control
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motionState = conveyPressedMotionState(item.state, pressed)
    val settled = item.state == ConveyState.Settled
    val morph = grammar["morph"]

    val background by animateColorAsState(
        if (settled) style.tone.accent else ConveyColor.SurfaceContainerHigh,
        animationSpec = morph.toMenuColorSpec(),
        label = "ConveyMenuItem.background",
    )
    val content by animateColorAsState(
        if (settled) style.tone.onAccent else ConveyColor.OnSurface,
        animationSpec = morph.toMenuColorSpec(),
        label = "ConveyMenuItem.content",
    )
    val glyph = conveyMenuItemGlyph(item.state)
    val glyphT by animateFloatAsState(if (glyph != ConveyMenuGlyph.None) 1f else 0f, animationSpec = morph, label = "ConveyMenuItem.glyph")
    val lastGlyph = remember { ConveyMenuLastGlyph() }
    if (glyph != ConveyMenuGlyph.None) lastGlyph.glyph = glyph
    val reason = conveyMenuItemReason(item)
    val description = conveyMenuItemStateDescription(item)

    Row(
        modifier = Modifier
            .graphicsLayer {
                val p = progress
                val rise = conveyMenuRiseDp(index, p) * density
                alpha = p.coerceIn(0f, 1f)
                translationY = if (direction == ConveyMenuDirection.Up) rise else -rise
                val sc = 0.8f + 0.2f * p
                scaleX = sc
                scaleY = sc
            }
            .conveyStateMotion(motionState, lean = 8.dp, yieldFill = Color.Transparent, grammar = grammar)
            .widthIn(min = 190.dp)
            .heightIn(min = conveyMenuControlHeight(style.density))
            .conveyFocusRing(shape, ConveyColor.OnSurface, grammar)
            .clip(shape)
            .background(background)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics {
                if (description != null) stateDescription = description
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            Column(
                modifier = Modifier.padding(horizontal = ConveySize.Medium + ConveySize.XSmall, vertical = ConveySize.Small),
            ) {
                Text(
                    text = item.label,
                    color = content,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.05.em,
                )
                if (reason != null) {
                    Text(
                        text = reason,
                        color = content.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        // Spoken once, as the item's stateDescription.
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            Box(
                modifier = Modifier
                    .padding(end = lerp(0.dp, ConveySize.Medium + ConveySize.XSmall, glyphT.coerceIn(0f, 1f)))
                    .width(lerp(0.dp, 16.dp, glyphT.coerceIn(0f, 1f)))
                    .clipToBounds()
                    .clearAndSetSemantics {},
                contentAlignment = Alignment.CenterStart,
            ) {
                Canvas(modifier = Modifier.size(16.dp).graphicsLayer { alpha = glyphT.coerceIn(0f, 1f) }) {
                    when (lastGlyph.glyph) {
                        ConveyMenuGlyph.Check -> drawConveyCheckGlyph(content)
                        ConveyMenuGlyph.Lock -> drawConveyLockGlyph(content)
                        ConveyMenuGlyph.None -> Unit
                    }
                }
            }
        }
    }
}

private class ConveyMenuLastGlyph {
    var glyph: ConveyMenuGlyph = ConveyMenuGlyph.None
}

/** Remembers when the popup last asked to close because of an outside press. */
private class ConveyMenuDismissGuard {
    private var marked: TimeMark? = null

    fun mark() {
        marked = TimeSource.Monotonic.markNow()
    }

    fun millisSinceDismiss(): Long? = marked?.elapsedNow()?.inWholeMilliseconds
}

private class ConveyMenuPositionProvider(
    private val direction: ConveyMenuDirection,
    private val gapPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = conveyMenuPopupOffset(anchorBounds, windowSize, popupContentSize, direction, gapPx)
}

private fun DrawScope.drawConveyCloseGlyph(color: Color) {
    val s = size.minDimension / 24f
    val stroke = 3f * s
    drawLine(color, Offset(6f * s, 6f * s), Offset(18f * s, 18f * s), strokeWidth = stroke, cap = StrokeCap.Round)
    drawLine(color, Offset(18f * s, 6f * s), Offset(6f * s, 18f * s), strokeWidth = stroke, cap = StrokeCap.Round)
}

private fun DrawScope.drawConveyCheckGlyph(color: Color) {
    val s = size.minDimension / 24f
    val path = Path().apply {
        moveTo(5f * s, 12f * s)
        lineTo(10f * s, 17f * s)
        lineTo(19f * s, 7f * s)
    }
    drawPath(path, color, style = Stroke(width = 3f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun AnimationSpec<Float>.toMenuColorSpec(): AnimationSpec<Color> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec<Float> -> snap()
    else -> spring()
}

// ── Pure rules ───────────────────────────────────────────────────────────────

/** The menu opens only from a trigger that would accept the act. */
internal fun conveyMenuCanOpen(state: ConveyState): Boolean = state.acceptsAct

internal enum class ConveyMenuTriggerAction { Toggle, Refuse, None }

internal fun conveyMenuTriggerAction(state: ConveyState): ConveyMenuTriggerAction = when {
    state == ConveyState.Blocked -> ConveyMenuTriggerAction.Refuse
    state.acceptsAct -> ConveyMenuTriggerAction.Toggle
    else -> ConveyMenuTriggerAction.None
}

/**
 * Whether a press on the trigger may toggle the menu. A press that is also the popup's outside
 * press has just asked to close it; toggling again would reopen it, so presses within
 * [guardMillis] of an outside dismissal are ignored.
 */
internal fun conveyMenuShouldToggle(millisSinceOutsideDismiss: Long?, guardMillis: Long = 400L): Boolean =
    millisSinceOutsideDismiss == null || millisSinceOutsideDismiss >= guardMillis

internal enum class ConveyMenuItemAction { Choose, Refuse, None }

internal fun conveyMenuItemAction(state: ConveyState): ConveyMenuItemAction = when {
    state == ConveyState.Blocked -> ConveyMenuItemAction.Refuse
    state.acceptsAct -> ConveyMenuItemAction.Choose
    else -> ConveyMenuItemAction.None
}

internal enum class ConveyMenuGlyph { None, Check, Lock }

/** A chosen item shows a check; one that cannot be chosen shows a lock. */
internal fun conveyMenuItemGlyph(state: ConveyState): ConveyMenuGlyph = when (state) {
    ConveyState.Settled -> ConveyMenuGlyph.Check
    ConveyState.Blocked, ConveyState.Refused -> ConveyMenuGlyph.Lock
    else -> ConveyMenuGlyph.None
}

/** The reason printed under a Blocked or Refused item's label, or null. */
internal fun conveyMenuItemReason(item: ConveyMenuItem): String? = when (item.state) {
    ConveyState.Blocked -> item.labels.blocked
    ConveyState.Refused -> item.labels.refused ?: item.labels.blocked
    else -> null
}

/** The item's `stateDescription`, or null when it has nothing to add to its label. */
internal fun conveyMenuItemStateDescription(item: ConveyMenuItem): String? = when (item.state) {
    ConveyState.Blocked -> item.labels.blocked ?: "unavailable"
    ConveyState.Refused -> item.labels.refused ?: item.labels.blocked ?: "unavailable"
    ConveyState.Yielding -> item.labels.yielding ?: "working"
    ConveyState.Settled -> item.labels.settled ?: "done"
    ConveyState.Selected -> item.labels.selected ?: "selected"
    else -> null
}

/** The trigger's `stateDescription`: open or closed, or the reason it is Blocked, Refused or Yielding. */
internal fun conveyMenuTriggerDescription(open: Boolean, state: ConveyState, labels: ConveyLabels): String = when (state) {
    ConveyState.Blocked -> labels.blocked ?: "unavailable"
    ConveyState.Refused -> labels.refused ?: labels.blocked ?: "unavailable"
    ConveyState.Yielding -> labels.yielding ?: "working"
    else -> if (open) "expanded" else "collapsed"
}

/** The drawn height of the trigger and of every item: the density's control height, at least the 48 dp touch floor. */
internal fun conveyMenuControlHeight(density: ConveyDensity): Dp =
    maxOf(density.controlHeight, ConveySize.Component.MinTouchTarget)

/**
 * How far (in dp) an item sits back toward the trigger at [progress]: `index * 14 + 14` at 0, none
 * at 1, and a little past the spot while a spring overshoots.
 */
internal fun conveyMenuRiseDp(index: Int, progress: Float): Float = (index * 14f + 14f) * (1f - progress)

/**
 * Where the popup goes: centred on the anchor, [gap] above it ([ConveyMenuDirection.Up]) or below
 * it ([ConveyMenuDirection.Down]), and kept inside the window.
 */
internal fun conveyMenuPopupOffset(
    anchor: IntRect,
    window: IntSize,
    content: IntSize,
    direction: ConveyMenuDirection,
    gap: Int,
): IntOffset {
    val x = (anchor.left + (anchor.width - content.width) / 2)
        .coerceIn(0, (window.width - content.width).coerceAtLeast(0))
    val rawY = when (direction) {
        ConveyMenuDirection.Up -> anchor.top - gap - content.height
        ConveyMenuDirection.Down -> anchor.bottom + gap
    }
    val y = rawY.coerceIn(0, (window.height - content.height).coerceAtLeast(0))
    return IntOffset(x, y)
}
