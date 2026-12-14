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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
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
import androidx.compose.ui.semantics.contentDescription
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
 * How a [ConveyMenu] unfolds as a rail: only each item's icon, stacked in a column, with the label
 * floating beside it in a pill. See the `unfold` parameter of [ConveyMenu].
 */
enum class ConveyMenuUnfold {
    /** The rail rises above the trigger. Item 0 is the icon nearest to it. */
    Up,

    /** The rail falls below the trigger. Item 0 is the icon nearest to it. */
    Down,
}

/** How a [ConveyMenuItem] with [ConveyMenuItem.children] shows them. Chosen per item. */
enum class ConveyMenuNested {
    /** The children unfold inline beneath the parent, indented. Pressing the parent again folds them. */
    Expand,

    /**
     * The list folds up and unfolds again showing the children, with a back row at the top that
     * goes up one level. Any depth.
     */
    Drill,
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
 * @param key Identity, for [ConveyMenu]'s item composition. Defaults to [label]. Siblings need
 *   distinct keys: they also name the item in the menu's inline-expanded and drilled-into paths.
 * @param icon Optional icon drawn before the label (the only thing a rail shows). Same shape as
 *   [ConveyFabAction.icon]; it is drawn in the item's content colour. A list may mix items with
 *   and without icons; a rail draws the label's first letter for one without.
 * @param children Nested options. An item with children does not call `onItemClick`: pressing it
 *   expands or drills, per [nested]. Pressing a leaf is what chooses (and closes the whole menu).
 * @param nested How [children] are shown. Ignored without children.
 */
@Immutable
data class ConveyMenuItem(
    val label: String,
    val state: ConveyState = ConveyState.Rest,
    val labels: ConveyLabels = ConveyLabels(),
    val key: Any = label,
    val icon: (@Composable () -> Unit)? = null,
    val children: List<ConveyMenuItem> = emptyList(),
    val nested: ConveyMenuNested = ConveyMenuNested.Expand,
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
 * @param icon Optional icon for the trigger, drawn in `tone.onAccent` before the label.
 * @param iconOnly Show only [icon] on the trigger. Then [label] is not drawn but is the trigger's
 *   accessible label (its content description), which is why it stays required. Needs an [icon].
 * @param unfold Null (the default) is the list described above. Otherwise the menu is a rail: it
 *   unfolds up or down out of the trigger showing only the items' icons in a column, each with its
 *   label floating beside it in a pill (`shape.surface`, palette surface). Nesting works in a rail:
 *   an expanded parent's children stack under it, indented, and a drill's back row is an icon with
 *   its own floating label. [direction] is ignored for a rail; [unfold] is its direction.
 * @param backLabel The words and accessible label of a drill's back row.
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
    icon: (@Composable () -> Unit)? = null,
    iconOnly: Boolean = false,
    unfold: ConveyMenuUnfold? = null,
    backLabel: String = "Back",
) {
    require(!iconOnly || icon != null) { "ConveyMenu(iconOnly = true) needs an icon" }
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
    val effectiveDirection = if (unfold == ConveyMenuUnfold.Down) ConveyMenuDirection.Down
    else if (unfold == ConveyMenuUnfold.Up) ConveyMenuDirection.Up else direction
    var path by remember { mutableStateOf<List<List<Any>>>(emptyList()) }
    var expandedPaths by remember { mutableStateOf<Set<List<Any>>>(emptySet()) }
    // A closed menu opens at its top level, folded.
    LaunchedEffect(visible) {
        if (!visible) {
            path = emptyList()
            expandedPaths = emptySet()
        }
    }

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
                .width(lerp(if (iconOnly) height else triggerWidth, height, t.coerceIn(0f, 1f)))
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
                    if (iconOnly) contentDescription = labels.forState(state) ?: label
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
            Row(
                modifier = Modifier.graphicsLayer { alpha = (1f - t).coerceIn(0f, 1f) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    ConveyMenuIconSlot(icon, style.tone.onAccent)
                }
                if (!iconOnly) {
                    Text(
                        text = labels.forState(state) ?: label,
                        color = style.tone.onAccent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.09.em,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.padding(horizontal = ConveySize.Small),
                    )
                }
            }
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
            val railIconPx = with(androidx.compose.ui.platform.LocalDensity.current) { height.roundToPx() }
            val positioner = remember(effectiveDirection, gapPx, unfold, railIconPx) {
                ConveyMenuPositionProvider(effectiveDirection, gapPx, if (unfold != null) railIconPx else null)
            }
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
                    direction = effectiveDirection,
                    rail = unfold != null,
                    backLabel = backLabel,
                    path = path,
                    onPathChange = { path = it },
                    expandedPaths = expandedPaths,
                    onExpandedPathsChange = { expandedPaths = it },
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
    rail: Boolean,
    backLabel: String,
    path: List<List<Any>>,
    onPathChange: (List<List<Any>>) -> Unit,
    expandedPaths: Set<List<Any>>,
    onExpandedPathsChange: (Set<List<Any>>) -> Unit,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onItemClick: (ConveyMenuItem) -> Unit,
    onBlockedItemClick: (ConveyMenuItem) -> Unit,
) {
    // A drill folds the list up, swaps the level, and unfolds it again.
    var shown by remember { mutableStateOf(path) }
    val level = remember { Animatable(1f) }
    LaunchedEffect(path) {
        if (shown != path) {
            level.animateTo(0f, grammar["dismiss"])
            shown = path
            level.animateTo(1f, grammar["reveal"])
        }
    }
    // Collapsing an inline parent keeps its children drawn while they fold away (the mirror of
    // opening), unless the dismiss meaning is a snap (reduce-motion), which is instant.
    val retain = remember { ConveyMenuRetained() }
    val animateExit = grammar["dismiss"] !is SnapSpec<*>
    val retained = if (animateExit) conveyMenuRetainedAfter(retain.previous, expandedPaths, retain.ids) else emptySet()
    val exit = remember { Animatable(1f) }
    LaunchedEffect(expandedPaths) {
        retain.previous = expandedPaths
        retain.ids = retained
    }
    LaunchedEffect(retained) {
        if (retained.isNotEmpty()) {
            exit.animateTo(0f, grammar["dismiss"])
            retain.ids = emptySet()
            exit.snapTo(1f)
        }
    }
    val rows = conveyMenuRows(items, shown, expandedPaths, direction, backLabel, retained)
    val backIcon: @Composable () -> Unit = {
        val color = LocalContentColor.current
        Canvas(modifier = Modifier.size(18.dp)) { drawConveyBackGlyph(color) }
    }
    Column(
        horizontalAlignment = if (rail) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        rows.forEachIndexed { visual, row ->
            androidx.compose.runtime.key(row.id) {
                // Distance from the trigger: the stagger starts there and works outward.
                val near = if (direction == ConveyMenuDirection.Up) rows.size - 1 - visual else visual
                val item = row.item
                ConveyMenuItemRow(
                    item = if (row.back) item.copy(icon = backIcon) else item,
                    progress = conveyStaggerProgress(openness * level.value, near, rows.size),
                    index = near,
                    direction = direction,
                    rail = rail,
                    depth = row.depth,
                    expanded = row.expanded,
                    chevron = row.chevron,
                    leaving = row.leaving,
                    exit = exit.value,
                    sibling = row.sibling,
                    siblings = row.siblings,
                    style = style,
                    grammar = grammar,
                    onClick = {
                        when (conveyMenuPressAction(item, back = row.back)) {
                            ConveyMenuItemAction.Choose -> onItemClick(item)
                            ConveyMenuItemAction.Refuse -> onBlockedItemClick(item)
                            ConveyMenuItemAction.Expand ->
                                onExpandedPathsChange(conveyMenuToggled(expandedPaths, row.id))
                            ConveyMenuItemAction.Drill -> onPathChange(path + listOf(row.chain))
                            ConveyMenuItemAction.Back -> onPathChange(conveyMenuBack(path))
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
    rail: Boolean,
    depth: Int,
    expanded: Boolean?,
    chevron: ConveyMenuChevron,
    leaving: Boolean,
    exit: Float,
    sibling: Int,
    siblings: Int,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onClick: () -> Unit,
) {
    val palette = style.palette
    // An inline child grows in on `reveal` and folds away on `dismiss`, staggered by sibling and
    // reversed on the way out. Top-level rows follow the menu's own openness.
    val enter = remember { Animatable(if (depth > 0 && grammar["reveal"] !is SnapSpec<*>) 0f else 1f) }
    LaunchedEffect(Unit) { if (enter.value < 1f) enter.animateTo(1f, grammar["reveal"]) }
    val shownProgress = when {
        leaving -> minOf(conveyStaggerProgress(exit, sibling, siblings), progress)
        depth > 0 -> minOf(conveyStaggerProgress(enter.value, sibling, siblings), progress)
        else -> progress
    }
    val fold = if (depth > 0) {
        Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val h = (placeable.height * shownProgress.coerceIn(0f, 1f)).roundToInt()
            layout(placeable.width, h) { placeable.place(0, 0) }
        }
    } else Modifier
    val gone = if (leaving) Modifier.clearAndSetSemantics {} else Modifier
    val shape = style.shape.control
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motionState = conveyPressedMotionState(item.state, pressed)
    val settled = item.state == ConveyState.Settled
    val morph = grammar["morph"]

    val background by animateColorAsState(
        if (settled) style.tone.accent else palette.surfaceContainerHigh,
        animationSpec = morph.toMenuColorSpec(),
        label = "ConveyMenuItem.background",
    )
    val content by animateColorAsState(
        if (settled) style.tone.onAccent else palette.onSurface,
        animationSpec = morph.toMenuColorSpec(),
        label = "ConveyMenuItem.content",
    )
    val glyph = conveyMenuItemGlyph(item.state)
    val glyphT by animateFloatAsState(if (glyph != ConveyMenuGlyph.None) 1f else 0f, animationSpec = morph, label = "ConveyMenuItem.glyph")
    val lastGlyph = remember { ConveyMenuLastGlyph() }
    if (glyph != ConveyMenuGlyph.None) lastGlyph.glyph = glyph
    val reason = conveyMenuItemReason(item)
    val description = conveyMenuItemStateDescription(item, expanded)
    val height = conveyMenuControlHeight(style.density)
    val indent = conveyMenuIndentDp(depth).dp
    val chevronAngle by animateFloatAsState(conveyMenuChevronAngle(chevron, expanded == true), animationSpec = morph, label = "ConveyMenuItem.chevron")

    val motion = Modifier
        .graphicsLayer {
            val p = shownProgress
            val rise = conveyMenuRiseDp(index, p) * density
            alpha = p.coerceIn(0f, 1f)
            translationY = if (direction == ConveyMenuDirection.Up) rise else -rise
            val sc = 0.8f + 0.2f * p
            scaleX = sc
            scaleY = sc
        }
        .conveyStateMotion(motionState, lean = 8.dp, yieldFill = Color.Transparent, grammar = grammar)

    if (rail) {
        Row(
            modifier = Modifier
                .padding(start = indent)
                .then(fold)
                .then(motion)
                .clickable(interactionSource = interaction, enabled = !leaving, indication = null, role = Role.Button, onClick = onClick)
                .semantics {
                    if (description != null) stateDescription = description
                }
                .then(gone),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ConveySize.Small),
        ) {
            Box(
                modifier = Modifier
                    .size(height)
                    .conveyFocusRing(shape, palette.onSurface, grammar)
                    .clip(shape)
                    .background(background),
                contentAlignment = Alignment.Center,
            ) {
                if (item.icon != null) {
                    ConveyMenuIconSlot(item.icon, content)
                } else {
                    Text(
                        text = item.label.take(1).uppercase(),
                        color = content,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            // The floating label: a surface beside the icon, in the surface shape.
            Row(
                modifier = Modifier
                    .heightIn(min = ConveySize.Component.ButtonMedium)
                    .clip(style.shape.surface)
                    .background(palette.surfaceContainerHighest),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ConveyMenuLabelBlock(item, reason, palette.onSurface, glyphT, lastGlyph, chevron, chevronAngle, compact = true)
            }
        }
    } else {
        Row(
            modifier = Modifier
                .padding(start = indent)
                .then(fold)
                .then(motion)
                .widthIn(min = 190.dp - indent)
                .heightIn(min = height)
                .conveyFocusRing(shape, palette.onSurface, grammar)
                .clip(shape)
                .background(background)
                .clickable(interactionSource = interaction, enabled = !leaving, indication = null, role = Role.Button, onClick = onClick)
                .semantics {
                    if (description != null) stateDescription = description
                }
                .then(gone),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (item.icon != null) {
                Box(Modifier.padding(start = ConveySize.Medium)) { ConveyMenuIconSlot(item.icon, content) }
            }
            ConveyMenuLabelBlock(item, reason, content, glyphT, lastGlyph, chevron, chevronAngle, compact = false)
        }
    }
}

/** The label, the reason, the state glyph and the nesting chevron of one item. */
@Composable
private fun ConveyMenuLabelBlock(
    item: ConveyMenuItem,
    reason: String?,
    content: Color,
    glyphT: Float,
    lastGlyph: ConveyMenuLastGlyph,
    chevron: ConveyMenuChevron,
    chevronAngle: Float,
    compact: Boolean,
) {
    val edge = if (compact) ConveySize.Medium else ConveySize.Medium + ConveySize.XSmall
    CompositionLocalProvider(LocalContentColor provides content) {
        Column(
            modifier = Modifier.padding(
                start = if (item.icon != null && !compact) ConveySize.Small else edge,
                end = if (compact) ConveySize.Small else edge,
                top = ConveySize.Small,
                bottom = ConveySize.Small,
            ),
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
                .padding(end = lerp(0.dp, edge, glyphT.coerceIn(0f, 1f)))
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
        if (chevron != ConveyMenuChevron.None) {
            Canvas(
                modifier = Modifier
                    .padding(end = edge)
                    .size(12.dp)
                    .clearAndSetSemantics {}
                    .graphicsLayer { rotationZ = chevronAngle },
            ) { drawConveyChevronGlyph(content) }
        }
    }
}

/** An icon in its 24 dp slot, drawn in [color]. */
@Composable
private fun ConveyMenuIconSlot(icon: @Composable () -> Unit, color: Color) {
    CompositionLocalProvider(LocalContentColor provides color) {
        Box(
            modifier = Modifier.size(ConveySize.Component.IconMedium).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) { icon() }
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
    private val railIconPx: Int? = null,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = if (railIconPx == null) {
        conveyMenuPopupOffset(anchorBounds, windowSize, popupContentSize, direction, gapPx)
    } else {
        conveyMenuRailPopupOffset(anchorBounds, windowSize, popupContentSize, direction, gapPx, railIconPx)
    }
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

internal enum class ConveyMenuItemAction { Choose, Refuse, Expand, Drill, Back, None }

internal fun conveyMenuItemAction(state: ConveyState): ConveyMenuItemAction = when {
    state == ConveyState.Blocked -> ConveyMenuItemAction.Refuse
    state.acceptsAct -> ConveyMenuItemAction.Choose
    else -> ConveyMenuItemAction.None
}

/**
 * What pressing a row does: a back row goes up a level; an item with children expands or drills
 * (per its [ConveyMenuItem.nested]) when it accepts the act; anything else is [conveyMenuItemAction].
 */
internal fun conveyMenuPressAction(item: ConveyMenuItem, back: Boolean = false): ConveyMenuItemAction = when {
    back -> ConveyMenuItemAction.Back
    item.children.isNotEmpty() && item.state.acceptsAct ->
        if (item.nested == ConveyMenuNested.Drill) ConveyMenuItemAction.Drill else ConveyMenuItemAction.Expand
    else -> conveyMenuItemAction(item.state)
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
internal fun conveyMenuItemStateDescription(item: ConveyMenuItem, expanded: Boolean? = null): String? = when (item.state) {
    ConveyState.Blocked -> item.labels.blocked ?: "unavailable"
    ConveyState.Refused -> item.labels.refused ?: item.labels.blocked ?: "unavailable"
    ConveyState.Yielding -> item.labels.yielding ?: "working"
    ConveyState.Settled -> item.labels.settled ?: "done"
    ConveyState.Selected -> item.labels.selected ?: "selected"
    else -> when (expanded) {
        true -> "expanded"
        false -> "collapsed"
        null -> null
    }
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

// ── Nesting ──────────────────────────────────────────────────────────────────

/** The identity of a drill's back row. */
private object ConveyMenuBackKey

/** Which chevron a row ends in. */
internal enum class ConveyMenuChevron { None, Expand, Drill }

/**
 * One row of the visible list, top to bottom. [chain] is the item's keys from the current level
 * (parents first); [id] is the same prefixed by the drilled-into chains, and names the row for the
 * set of inline-expanded rows. [expanded] is null unless the row expands inline.
 */
internal data class ConveyMenuRow(
    val item: ConveyMenuItem,
    val chain: List<Any>,
    val id: List<Any>,
    val depth: Int,
    val back: Boolean,
    val expanded: Boolean?,
    val chevron: ConveyMenuChevron,
    val leaving: Boolean = false,
    val sibling: Int = 0,
    val siblings: Int = 1,
)

/**
 * The items of the level a drill [stack] is in (each entry the keys down to the drilled item). A
 * chain that no longer matches an item ends the walk, so a menu whose items change never shows a
 * level that is not there.
 */
internal fun conveyMenuLevel(items: List<ConveyMenuItem>, stack: List<List<Any>>): Pair<List<ConveyMenuItem>, List<List<Any>>> {
    var level = items
    val valid = mutableListOf<List<Any>>()
    for (chain in stack) {
        var found: ConveyMenuItem? = null
        var here = level
        for (key in chain) {
            found = here.firstOrNull { it.key == key }
            if (found == null) break
            here = found.children
        }
        if (found == null || found.children.isEmpty()) break
        level = found.children
        valid += chain
    }
    return level to valid
}

/**
 * The rows to draw, top to bottom. Items nearest the trigger come first for [ConveyMenuDirection.Down]
 * and last for [Up][ConveyMenuDirection.Up] (so item 0 is nearest the trigger either way); an
 * expanded parent is followed by its children, indented. Inside a drill the first row is the back
 * row, at the top whichever way the menu unfolds.
 */
internal fun conveyMenuRows(
    items: List<ConveyMenuItem>,
    stack: List<List<Any>>,
    expandedIds: Set<List<Any>>,
    direction: ConveyMenuDirection,
    backLabel: String = "Back",
    retainedIds: Set<List<Any>> = emptySet(),
): List<ConveyMenuRow> {
    val (level, valid) = conveyMenuLevel(items, stack)
    val base = valid.flatten()
    val rows = mutableListOf<ConveyMenuRow>()
    if (valid.isNotEmpty()) {
        val back = listOf<Any>(ConveyMenuBackKey)
        rows += ConveyMenuRow(ConveyMenuItem(backLabel, key = ConveyMenuBackKey), back, back, 0, true, null, ConveyMenuChevron.None)
    }
    fun emit(list: List<ConveyMenuItem>, parent: List<Any>, depth: Int, leaving: Boolean) {
        for (item in if (direction == ConveyMenuDirection.Up) list.asReversed() else list) {
            val chain = parent + item.key
            val id = base + chain
            val kids = item.children.isNotEmpty()
            val inline = kids && item.nested == ConveyMenuNested.Expand
            val live = inline && id in expandedIds
            val open = live || (inline && id in retainedIds)
            rows += ConveyMenuRow(
                item, chain, id, depth, false,
                expanded = if (inline) live else null,
                chevron = when {
                    !kids -> ConveyMenuChevron.None
                    inline -> ConveyMenuChevron.Expand
                    else -> ConveyMenuChevron.Drill
                },
                leaving = leaving,
                sibling = list.indexOf(item),
                siblings = list.size,
            )
            // Children of a parent that has just collapsed (or of a leaving one) are leaving.
            if (open) emit(item.children, chain, depth + 1, leaving || !live)
        }
    }
    emit(level, emptyList(), 0, false)
    return rows
}

/**
 * The ids of inline parents whose children must stay drawn while they fold away: those retained
 * already, plus the ones that were expanded in [previous] and are not in [current]. One that is
 * expanded again stops being retained.
 */
internal fun conveyMenuRetainedAfter(
    previous: Set<List<Any>>,
    current: Set<List<Any>>,
    retained: Set<List<Any>>,
): Set<List<Any>> = (retained + (previous - current)) - current

private class ConveyMenuRetained {
    var previous: Set<List<Any>> = emptySet()
    var ids: Set<List<Any>> by mutableStateOf(emptySet())
}

internal fun conveyMenuToggled(expanded: Set<List<Any>>, id: List<Any>): Set<List<Any>> =
    if (id in expanded) expanded - setOf(id) else expanded + setOf(id)

/** One level up: the stack without its last drill. At the top level it stays there. */
internal fun conveyMenuBack(stack: List<List<Any>>): List<List<Any>> = stack.dropLast(1)

/** How far an inline child is indented, in dp, at [depth]. */
internal fun conveyMenuIndentDp(depth: Int): Float = 16f * depth

/** A chevron's rotation: a drill points onward; an inline parent points down, or up once expanded. */
internal fun conveyMenuChevronAngle(chevron: ConveyMenuChevron, expanded: Boolean): Float = when (chevron) {
    ConveyMenuChevron.Drill, ConveyMenuChevron.None -> 0f
    ConveyMenuChevron.Expand -> if (expanded) 270f else 90f
}

/**
 * Where a rail's popup goes: the icon column (the popup's left edge) is centred on the anchor, so
 * the icons stack over the trigger and the labels float out to the side; [gap] above or below it.
 * Kept inside the window.
 */
internal fun conveyMenuRailPopupOffset(
    anchor: IntRect,
    window: IntSize,
    content: IntSize,
    direction: ConveyMenuDirection,
    gap: Int,
    iconSize: Int,
): IntOffset {
    val y = conveyMenuPopupOffset(anchor, window, content, direction, gap).y
    val x = (anchor.left + (anchor.width - iconSize) / 2).coerceIn(0, (window.width - content.width).coerceAtLeast(0))
    return IntOffset(x, y)
}

private fun DrawScope.drawConveyBackGlyph(color: Color) {
    val s = size.minDimension / 24f
    val path = Path().apply {
        moveTo(19f * s, 12f * s)
        lineTo(5f * s, 12f * s)
        moveTo(11f * s, 6f * s)
        lineTo(5f * s, 12f * s)
        lineTo(11f * s, 18f * s)
    }
    drawPath(path, color, style = Stroke(width = 2.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawConveyChevronGlyph(color: Color) {
    val s = size.minDimension / 12f
    val path = Path().apply {
        moveTo(4f * s, 1.5f * s)
        lineTo(9f * s, 6f * s)
        lineTo(4f * s, 10.5f * s)
    }
    drawPath(path, color, style = Stroke(width = 1.8f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
