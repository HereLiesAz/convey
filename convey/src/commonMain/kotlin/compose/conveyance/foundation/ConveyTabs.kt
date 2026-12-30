package compose.conveyance.foundation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveySize
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One tab of a [ConveyTabs].
 *
 * @param label The tab's name.
 * @param badge Optional short count or marker drawn as a pip beside the label ("4"). It is part
 *   of the tab's accessible text, so a screen reader reads "Walls 4".
 * @param blockedReason If non-null, the tab is *Blocked*: not available yet. The text is WHY, and
 *   it is what a screen reader hears and what the bar says when the tab is pressed. The tab is
 *   never greyed out or removed from the focus order; pressing it does not select it, it reports
 *   through `onBlockedPress` instead.
 */
@Immutable
data class ConveyTabItem(
    val label: String,
    val badge: String? = null,
    val blockedReason: String? = null,
) {
    /** Whether this tab is not available yet. */
    val blocked: Boolean get() = blockedReason != null
}

/**
 * Tabs: one indicator and one view, so direction is never in doubt. This replaces a tab strip
 * whose unavailable tabs are greyed out and dead, and a panel swap that cuts instead of travelling.
 *
 * - The selected indicator is one persistent element. It morphs from tab to tab (the grammar's
 *   `morph` meaning: one thing became another place), rather than a highlight appearing on the
 *   new tab and vanishing from the old one.
 * - The panels sit side by side and slide with the indicator (the `navigate` meaning: you moved
 *   somewhere), so the person always sees which way the view went.
 * - A tab that is not available yet ([ConveyTabItem.blockedReason]) is *Blocked*, not disabled.
 *   While the caller hands `state = ConveyState.Blocked`, the indicator and the view lean toward
 *   that tab (the pull); `state = ConveyState.Refused` shakes the view once (the `refuse`
 *   meaning) and the bar says why, in place, in a polite live region.
 *
 * Like every Convey element it renders the state it is handed; it does not secretly own it. The
 * usual sequence for a press on a blocked tab, using [rememberConveyStateController]:
 *
 * ```kotlin
 * val tabState = rememberConveyStateController()
 * val scope = rememberCoroutineScope()
 * var selected by remember { mutableStateOf(0) }
 * var wanted by remember { mutableStateOf<Int?>(null) }
 *
 * ConveyTabs(
 *     tabs = listOf(
 *         ConveyTabItem("Sketches"),
 *         ConveyTabItem("Walls", badge = "4"),
 *         ConveyTabItem("Archive", blockedReason = "Needs a Pro studio to open"),
 *     ),
 *     selectedIndex = selected,
 *     onSelect = { selected = it },
 *     state = tabState.state,
 *     blockedIndex = wanted,
 *     onBlockedPress = { index ->
 *         wanted = index
 *         scope.launch {
 *             tabState.set(ConveyState.Blocked)   // the pull
 *             delay(400)
 *             tabState.refuse(returnTo = ConveyState.Rest)   // the shake, then back
 *         }
 *     },
 * ) { index ->
 *     when (index) {
 *         0 -> Text("Eleven drafts, two in progress.")
 *         1 -> Text("Four permits pending, one approved.")
 *         else -> Text("Needs a Pro studio to open.")
 *     }
 * }
 * ```
 *
 * **Accessibility.** The bar is a selectable group; each tab is a focusable [Role.Tab] node with
 * `selected` set, activated by tap, Enter or Space, and its pip is merged into its text. A blocked
 * tab stays enabled in the tree (nothing here is "disabled"); its `stateDescription` is the
 * [ConveyTabItem.blockedReason]. While [state] is [ConveyState.Blocked] or [ConveyState.Refused]
 * the group's `stateDescription` is the reason, and on Refused the group is a polite live region
 * so the refusal is announced without moving focus. Each tab is at least 48 dp tall, whatever
 * [ConveyStyle.density] draws. Verified only by desktop compile and unit tests of the pure logic
 * (see `ConveyTabsTest`); not seen on a display and not tried with a screen reader.
 *
 * Only the panels near the indicator are composed (the selected one, the one it is travelling
 * from, and a blocked target while the view leans toward it). The panel of a blocked tab is
 * therefore composed during the lean and peeks a few dp into view: keep it a stub or a
 * explanation, not the gated content itself.
 *
 * @param tabs The tabs, in order. An empty list renders nothing.
 * @param selectedIndex The selected tab; clamped into range.
 * @param onSelect Called with the index of an available tab that was pressed and is not already selected.
 * @param modifier Applied to the outer column. It declares the jobs (`employment.jobs`) Locate, Navigate, Group,
 *   Invite and Report.
 * @param state The state to render: [ConveyState.Blocked] leans toward the blocked target,
 *   [ConveyState.Refused] shakes the view and shows why. Every other state renders at rest.
 * @param labels Words per state. [ConveyLabels.blocked] and [ConveyLabels.refused] are the
 *   fallback reason when the target tab carries no [ConveyTabItem.blockedReason] of its own.
 * @param style Tone (the indicator), shape (the tab focus ring and the view's corners) and
 *   density (tab height). The motion speed and reduce-motion levers arrive through [grammar].
 * @param grammar Motion vocabulary; the `morph`, `navigate`, `reveal` and `refuse` meanings are read.
 * @param blockedIndex Which tab the person was reaching for, so the lean points at it. Null (the
 *   default) means the first blocked tab other than the selected one.
 * @param onBlockedPress Called with the index of a blocked tab that was pressed. The caller decides
 *   the resulting [state]; see the example.
 * @param panel The view for the tab at `index`.
 */
@Composable
fun ConveyTabs(
    tabs: List<ConveyTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    blockedIndex: Int? = null,
    onBlockedPress: (Int) -> Unit = {},
    panel: @Composable (index: Int) -> Unit,
) {
    val palette = style.palette
    if (tabs.isEmpty()) return

    val selected = tabsClampSelected(selectedIndex, tabs.size)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val ltr = if (layoutDirection == LayoutDirection.Rtl) -1 else 1

    val target = tabsBlockedTarget(tabs, selected, blockedIndex)
    val leaning = state == ConveyState.Blocked
    // Physical direction (+1 = toward the right edge) of the pull.
    val leanDir = if (leaning) tabsLeanDirection(selected, target) * ltr else 0
    // The blocked tab pressed last: its reason is said until a tab opens or the block lifts.
    var told by remember { mutableStateOf<Int?>(null) }
    val why = tabsWhy(tabs, target, labels, state) ?: told?.let { tabs.getOrNull(it)?.blockedReason }

    val morph = grammar["morph"]
    val navigate = grammar["navigate"]

    val indicatorPos = animateFloatAsState(selected.toFloat(), morph, label = "ConveyTabs.indicator")
    val panelPos = animateFloatAsState(selected.toFloat(), navigate, label = "ConveyTabs.panels")
    val indicatorLean = animateFloatAsState(
        with(density) { tabsIndicatorLeanDp(leanDir).dp.toPx() }, morph, label = "ConveyTabs.indicatorLean",
    )
    val panelLean = animateFloatAsState(
        with(density) { tabsPanelLeanDp(leanDir).dp.toPx() }, morph, label = "ConveyTabs.panelLean",
    )

    val peek = if (leanDir != 0) target else null
    val visible by remember(tabs.size, peek) {
        derivedStateOf { tabsVisiblePanels(panelPos.value, tabs.size, peek) }
    }

    var lastWhy by remember { mutableStateOf<String?>(null) }
    SideEffect { if (why != null) lastWhy = why }
    val captionFraction = animateFloatAsState(
        if (why != null) 1f else 0f, grammar["reveal"], label = "ConveyTabs.caption",
    )

    val barHeight = maxOf(style.density.controlHeight, ConveySize.Component.MinTouchTarget)
    val trackColor = palette.surfaceContainerHigh
    val indicatorColor = style.tone.accent

    Column(
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Navigate, ConveyJob.Group, ConveyJob.Report),
                derived = setOf(ConveyJob.Locate, ConveyJob.Invite),
                ambient = false,
            )
            .selectableGroup()
            .semantics {
                if (why != null) {
                    stateDescription = why
                    if (state == ConveyState.Refused) liveRegion = LiveRegionMode.Polite
                }
            },
        verticalArrangement = Arrangement.spacedBy(ConveySize.Small),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .drawBehind {
                    val strokePx = 4.dp.toPx()
                    val tabWidth = size.width / tabs.size
                    val y = size.height - strokePx
                    val radius = CornerRadius(strokePx / 2f)
                    drawRoundRect(trackColor, Offset(0f, y), Size(size.width, strokePx), radius)
                    val logical = indicatorPos.value * tabWidth
                    val x = if (ltr == 1) logical else size.width - tabWidth - logical
                    drawRoundRect(indicatorColor, Offset(x + indicatorLean.value, y), Size(tabWidth, strokePx), radius)
                },
        ) {
            tabs.forEachIndexed { index, item ->
                ConveyTabCell(
                    item = item,
                    selected = index == selected,
                    style = style,
                    grammar = grammar,
                    onPress = {
                        when (tabPress(tabs, index, selected)) {
                            is TabPress.Select -> {
                                told = null
                                onSelect(index)
                            }
                            is TabPress.Refuse -> {
                                told = index
                                onBlockedPress(index)
                            }
                            TabPress.Ignore -> Unit
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (lastWhy != null) {
            Text(
                text = lastWhy.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = if (state == ConveyState.Refused) palette.error else palette.onSurfaceVariant,
                modifier = Modifier
                    .slotHeight { captionFraction.value }
                    .clipToBounds()
                    .graphicsLayer { alpha = captionFraction.value },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Only the view shakes on a refusal (the bar stays put), so the engine gets Rest otherwise.
                .conveyStateMotion(
                    state = if (state == ConveyState.Refused) ConveyState.Refused else ConveyState.Rest,
                    lean = 0.dp,
                    grammar = grammar,
                )
                .clip(style.shape.surface)
                .background(palette.surfaceContainerHigh),
        ) {
            Layout(
                content = {
                    visible.forEach { index ->
                        key(index) {
                            Box(Modifier.layoutId(index).padding(ConveySize.Large)) { panel(index) }
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = ConveySize.Component.CardMinHeight),
            ) { measurables, constraints ->
                val width = if (constraints.maxWidth != Constraints.Infinity) constraints.maxWidth else constraints.minWidth
                val fixed = constraints.copy(minWidth = width, maxWidth = width, minHeight = 0)
                val placed = measurables.map { (it.layoutId as Int) to it.measure(fixed) }
                val height = max(placed.maxOfOrNull { it.second.height } ?: 0, constraints.minHeight)
                    .coerceAtMost(constraints.maxHeight)
                layout(width, height) {
                    val pos = panelPos.value
                    val lean = panelLean.value
                    placed.forEach { (index, placeable) ->
                        placeable.place(((index - pos) * width * ltr + lean).roundToInt(), 0)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConveyTabCell(
    item: ConveyTabItem,
    selected: Boolean,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = style.palette
    val labelColor by animateColorAsState(
        targetValue = if (selected) palette.onSurface else palette.onSurfaceVariant,
        animationSpec = grammar["morph"].toColorSpec(),
        label = "ConveyTabs.label",
    )
    val minHeight = maxOf(style.density.controlHeight, ConveySize.Component.MinTouchTarget)

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .conveyFocusRing(style.shape.control, palette.onSurface, grammar)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onPress,
            )
            .semantics {
                // A blocked tab is still a live control: the reason is its state, and pressing it
                // refuses instead of doing nothing.
                item.blockedReason?.let { stateDescription = it }
            },
        horizontalArrangement = Arrangement.spacedBy(ConveySize.Small, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = item.label, color = labelColor, style = MaterialTheme.typography.labelLarge)
        if (item.badge != null) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = ConveySize.Medium + ConveySize.XSmall, minHeight = ConveySize.Medium + ConveySize.XSmall)
                    .clip(LocalConveyStyle.current.shape.control)
                    .background(palette.error)
                    .padding(horizontal = ConveySize.Small),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = item.badge, color = palette.onError, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** Collapses this element's height to [fraction] (0..1) of its measured height, clipping what is cut. */
private fun Modifier.slotHeight(fraction: () -> Float): Modifier = this.layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val height = (placeable.height * fraction().coerceIn(0f, 1f)).roundToInt()
    layout(placeable.width, height) { placeable.place(0, 0) }
}

private fun AnimationSpec<Float>.toColorSpec(): AnimationSpec<Color> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec<Float> -> snap()
    else -> spring()
}

// ---------------------------------------------------------------------------------------------
// Pure logic. Everything below is `internal` so `ConveyTabsTest` can pin it down without a UI.
// ---------------------------------------------------------------------------------------------

/** How far the indicator leans toward a blocked tab, in dp. */
internal const val TABS_INDICATOR_LEAN_DP: Float = 12f

/** How far the view is pulled toward a blocked tab, in dp. The view moves the other way from the indicator's own offset: it is the content sliding toward the tab. */
internal const val TABS_PANEL_LEAN_DP: Float = 14f

/** What pressing a tab does. */
internal sealed interface TabPress {
    /** An available tab that is not selected yet: select it. */
    data class Select(val index: Int) : TabPress

    /** A blocked tab: refuse, report it, never select it. */
    data class Refuse(val index: Int) : TabPress

    /** Nothing to do: out of range, or already selected. */
    data object Ignore : TabPress
}

internal fun tabPress(tabs: List<ConveyTabItem>, index: Int, selectedIndex: Int): TabPress = when {
    index !in tabs.indices -> TabPress.Ignore
    tabs[index].blocked -> TabPress.Refuse(index)
    index == selectedIndex -> TabPress.Ignore
    else -> TabPress.Select(index)
}

/** [selectedIndex] forced into `0 until count` (0 when [count] is 0). */
internal fun tabsClampSelected(selectedIndex: Int, count: Int): Int =
    if (count <= 0) 0 else selectedIndex.coerceIn(0, count - 1)

/**
 * The tab a Blocked/Refused bar leans toward: [blockedIndex] if given and in range, otherwise the
 * first blocked tab that is not the selected one, otherwise null.
 */
internal fun tabsBlockedTarget(tabs: List<ConveyTabItem>, selectedIndex: Int, blockedIndex: Int?): Int? {
    if (blockedIndex != null && blockedIndex in tabs.indices) return blockedIndex
    return tabs.indices.firstOrNull { it != selectedIndex && tabs[it].blocked }
}

/** -1, 0 or +1: which way (in index order) [target] lies from [selected]. 0 when there is no target. */
internal fun tabsLeanDirection(selected: Int, target: Int?): Int =
    if (target == null) 0 else (target - selected).coerceIn(-1, 1)

/** The indicator's lean for a physical direction (+1 toward the right edge, -1 toward the left, 0 none). */
internal fun tabsIndicatorLeanDp(physicalDirection: Int): Float = TABS_INDICATOR_LEAN_DP * physicalDirection

/** The view's lean: opposite sign to the indicator's, because the content slides toward the tab. */
internal fun tabsPanelLeanDp(physicalDirection: Int): Float = -TABS_PANEL_LEAN_DP * physicalDirection

/**
 * Why the bar is blocked or refused, for [state]; null for every other state. The target tab's own
 * reason wins; otherwise [labels] (`blocked`, and for Refused `refused` first).
 */
internal fun tabsWhy(tabs: List<ConveyTabItem>, target: Int?, labels: ConveyLabels, state: ConveyState): String? {
    val own = target?.let { tabs.getOrNull(it)?.blockedReason }
    return when (state) {
        ConveyState.Blocked -> own ?: labels.blocked
        ConveyState.Refused -> own ?: labels.refused ?: labels.blocked
        else -> null
    }
}

/**
 * Which panels to compose while the view sits at fractional [position]: every index within one
 * panel-width of it, plus [peek] (a blocked target leaned toward) when it is in range. Ascending.
 */
internal fun tabsVisiblePanels(position: Float, count: Int, peek: Int?): List<Int> =
    (0 until count).filter { abs(it - position) < 1f || it == peek }
