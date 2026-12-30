package compose.conveyance.foundation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyDensity
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyPress
import compose.conveyance.tokens.ConveySize
import kotlin.math.abs

/** The default reason a locked option publishes when `labels.blocked` is not set. */
internal const val DefaultLockedLabel = "locked"

/**
 * Which way a [ConveyState.Blocked] control pulls its indicator: +1 toward the end, -1 toward the
 * start. It leans toward the nearest locked option (ties go to the end); with none locked it leans
 * toward the end, which is where a gate usually is.
 */
internal fun segmentedLeanDirection(selectedIndex: Int, lockedIndices: List<Int>): Int {
    if (lockedIndices.isEmpty()) return 1
    val nearest = lockedIndices.minWithOrNull(
        compareBy<Int> { abs(it - selectedIndex) }.thenByDescending { it },
    ) ?: return 1
    return if (nearest < selectedIndex) -1 else 1
}

/**
 * What pressing an option does. A locked option refuses whenever the control could otherwise act
 * ([ConveyState.acceptsAct] or [ConveyState.Blocked]) and is ignored while it is mid-refusal or
 * working; an unlocked option follows [evolvedPress] of the control's state.
 */
internal fun segmentedPress(state: ConveyState, optionLocked: Boolean): EvolvedPress = when {
    !optionLocked -> evolvedPress(state)
    state.acceptsAct || state == ConveyState.Blocked -> EvolvedPress.Refuse
    else -> EvolvedPress.Ignore
}

/**
 * The minimum height of one option cell: unset at the default comfortable density (the control
 * sizes to its labels as it always did); otherwise the density's control height less the control's
 * own padding, never below the 48 dp touch target.
 */
internal fun segmentedCellMinHeight(style: ConveyStyle): androidx.compose.ui.unit.Dp? =
    if (style.density == ConveyDensity.Comfortable) {
        null
    } else {
        (style.density.controlHeight - ConveySize.XSmall * 2).coerceAtLeast(ConveySize.Component.MinTouchTarget)
    }

/**
 * Selection among a small, fixed set of options via one persistent, sliding indicator, instead
 * of separately highlighting/unhighlighting each option in place. The indicator IS the selection
 * -- the same "one element across states" principle as [ConveyStateHost], applied to "which of
 * these" rather than "what state is this."
 *
 * Segments are equal-width; for options whose natural widths differ a lot, consider
 * [ConveyChip]s with [ConveyChip]'s own selected state instead -- this component's sliding
 * indicator assumes uniform segments to avoid the per-item measurement machinery a variable-width
 * indicator would need.
 *
 * ```kotlin
 * var period by remember { mutableStateOf(Period.Week) }
 * ConveySegmentedControl(
 *     options = Period.entries,
 *     selected = period,
 *     onSelect = { period = it },
 * ) { option, selected ->
 *     Text(option.label, color = if (selected) ConveyColor.OnPrimary else ConveyColor.OnSurfaceVariant)
 * }
 * ```
 *
 * **Locked options.** Never grey an option out: mark it [isLocked]. It shows a lock, pressing it
 * does not select it but calls [onRefuse], and the caller then shows the control's [state]:
 *
 * ```kotlin
 * val seg = rememberConveyStateController()
 * ConveySegmentedControl(
 *     options = Period.entries, selected = period, onSelect = { period = it },
 *     state = seg.state,
 *     labels = ConveyLabels(blocked = "Year needs Pro"),
 *     isLocked = { it == Period.Year },
 *     onRefuse = { scope.launch { seg.set(ConveyState.Blocked); delay(700); seg.refuse(ConveyState.Rest) } },
 * ) { option, selected -> Text(option.label) }
 * ```
 *
 * - [ConveyState.Pressed]: the indicator squeezes.
 * - [ConveyState.Blocked]: the indicator is pulled toward the locked option.
 * - [ConveyState.Refused]: the control shakes once.
 * - [ConveyState.Yielding]/[ConveyState.Settled]: the engine's compress / overshoot.
 *
 * **Accessibility.** The control is a selectable group; each option is a focusable
 * [Role.RadioButton] with `selected`, Enter/Space activation and a semantic click that does what a
 * tap does. A locked option publishes `labels.blocked` (or "locked") as its `stateDescription` so
 * the reason is spoken, and is never marked disabled. Pressing it draws that reason under the control. Verified under headless semantics only.
 *
 * @param options The options, at least one.
 * @param selected The selected option; one not in [options] shows the first.
 * @param onSelect Called when an unlocked option is pressed while the control can act.
 * @param grammar Motion vocabulary; the indicator slides with its `morph`.
 * @param state The control's state. See above.
 * @param labels `blocked` is the reason a locked option gives; the rest are published on the group
 *   while it is refused or yielding.
 * @param style The style levers. The control and indicator take `style.shape.control` (the default
 *   Pill is the round shape it had); a hue tone fills the indicator (default
 *   the palette's `primary` otherwise); a density other than comfortable sets each cell's height
 *   (never under 48 dp). Speed and reduced motion arrive through [grammar].
 * @param isLocked Whether an option is locked. Default: none are.
 * @param onRefuse Called with the option when a locked option is pressed, or any option while
 *   [state] is [ConveyState.Blocked]. Null means the press does nothing.
 * @param label Draws one option; `selected` is true for the selected one. Colour its text
 *   only to depart from the content colour it is given, which is legible on the selected fill.
 */
@Composable
fun <T> ConveySegmentedControl(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    isLocked: (T) -> Boolean = { false },
    onRefuse: ((T) -> Unit)? = null,
    label: @Composable (option: T, selected: Boolean) -> Unit,
) {
    val palette = style.palette
    require(options.isNotEmpty()) { "ConveySegmentedControl needs at least one option" }
    val morphSpec = grammar["morph"]
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val shape = style.shape.control
    val indicatorColor = resolveToneColor(palette.primary, palette.primary, style) { it.accent }
    val onIndicator = resolveToneColor(palette.onPrimary, palette.onPrimary, style) { it.onAccent }
    val cellMinHeight = segmentedCellMinHeight(style)
    val lockedIndices = options.indices.filter { isLocked(options[it]) }
    val direction = segmentedLeanDirection(selectedIndex, lockedIndices)
    val groupReason = evolvedStateLabel(state, labels)

    val squeeze by animateFloatAsState(
        targetValue = if (state == ConveyState.Pressed) 0.92f else 1f,
        animationSpec = grammar["confirm"],
        label = "ConveySegmentedControl.squeeze",
    )
    val lean by animateFloatAsState(
        targetValue = if (state == ConveyState.Blocked) 14f * direction else 0f,
        animationSpec = morphSpec,
        label = "ConveySegmentedControl.lean",
    )

    // The indicator, not the whole control, squeezes and leans; the engine only shakes it.
    val engineState = when (state) {
        ConveyState.Refused, ConveyState.Yielding, ConveyState.Settled -> state
        else -> ConveyState.Rest
    }

    // Which locked option was pressed last: its reason is said until something else is chosen or it unlocks.
    var told by remember { mutableStateOf<Int?>(null) }
    val drawnReason = conveyInPlaceReason(state, labels)
        ?: labels.blocked?.takeIf { it.isNotBlank() && told in lockedIndices }

    Column(
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Group, ConveyJob.Report, ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Warn),
                derived = setOf(ConveyJob.Invite, ConveyJob.Locate),
                ambient = false,
            )
            .selectableGroup()
            .semantics { if (groupReason != null) stateDescription = groupReason },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .conveyStateMotion(state = engineState, yieldFill = Color.Transparent, grammar = grammar)
                .clip(shape)
                .background(palette.surfaceContainerHigh)
                .padding(ConveySize.XSmall),
        ) {
            val segmentWidth = maxWidth / options.size
            val indicatorOffset by animateFloatAsState(
                targetValue = segmentWidth.value * selectedIndex + lean,
                animationSpec = morphSpec,
                label = "ConveySegmentedControl.indicator",
            )

            // As tall as the options, never as tall as the space the control was offered.
            Box(Modifier.matchParentSize()) {
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset.dp)
                        .width(segmentWidth)
                        .fillMaxHeight()
                        .graphicsLayer { scaleX = squeeze; scaleY = squeeze }
                        .clip(shape)
                        .background(indicatorColor),
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, option ->
                    val locked = isLocked(option)
                    val press = segmentedPress(state, locked)
                    val isSelected = option == selected
                    val activate: () -> Unit = {
                        when (press) {
                            EvolvedPress.Act -> {
                                told = null
                                onSelect(option)
                            }
                            EvolvedPress.Refuse -> {
                                told = index
                                onRefuse?.invoke(option)
                            }
                            EvolvedPress.Ignore -> Unit
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .then(if (cellMinHeight != null) Modifier.heightIn(min = cellMinHeight) else Modifier)
                            .onKeyEvent { event ->
                                val activates = event.key == Key.Enter || event.key == Key.NumPadEnter ||
                                    event.key == Key.Spacebar
                                if (activates) {
                                    if (event.type == KeyEventType.KeyUp) activate()
                                    true
                                } else {
                                    false
                                }
                            }
                            .conveyFocusRing(shape = shape, color = palette.onSurface, grammar = grammar)
                            .focusable()
                            .semantics {
                                role = Role.RadioButton
                                this.selected = isSelected
                                if (locked) stateDescription = labels.blocked ?: DefaultLockedLabel
                                onClick(label = null) {
                                    activate()
                                    true
                                }
                            }
                            .notATabStop().conveyPress(grammar = grammar, onClick = activate),
                        contentAlignment = Alignment.Center,
                    ) {
                        val onCell = if (isSelected) onIndicator else palette.onSurface
                        if (locked) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
                            ) {
                                CompositionLocalProvider(LocalContentColor provides onCell) { label(option, isSelected) }
                                EvolvedGlyph(EvolvedGlyphKind.Lock, palette.onSurfaceVariant)
                            }
                        } else {
                            CompositionLocalProvider(LocalContentColor provides onCell) { label(option, isSelected) }
                        }
                    }
                }
            }
        }
        ConveyInputMessage(text = drawnReason, grammar = grammar, style = style)
    }
}
