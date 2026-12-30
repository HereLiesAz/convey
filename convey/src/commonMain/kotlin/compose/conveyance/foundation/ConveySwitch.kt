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
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyAffordance
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyAffordance
import compose.conveyance.conveyPress

/**
 * The visible text beside a [ConveySwitch] for the current state, or null for none.
 *
 * A [ConveyState.Yielding], [ConveyState.Blocked], [ConveyState.Refused] or [ConveyState.Settled]
 * switch says that state's word (see [evolvedStateLabel]). Otherwise it says `labels.selected`
 * while [checked] and `labels.rest` while not, so "Off" / "On" are just those two labels. A state
 * with no label shows whatever the resting side shows.
 */
internal fun switchLabel(checked: Boolean, state: ConveyState, labels: ConveyLabels): String? =
    evolvedStateLabel(state, labels).takeIf { state != ConveyState.Residue }
        ?: if (checked) labels.selected ?: labels.rest else labels.rest

/**
 * Where the thumb stretches to while the write lands, as a fraction of the thumb's own width that it
 * grows by. Zero outside [ConveyState.Yielding].
 */
internal fun switchThumbStretch(state: ConveyState): Float = if (state == ConveyState.Yielding) 0.5f else 0f

/**
 * A toggle. The thumb is one persistent element that slides between positions and morphs color —
 * it is never replaced with a different drawable for on vs. off, the same "one element is one
 * thing across all its states" principle as [ConveyStateHost].
 *
 * ```kotlin
 * var enabled by remember { mutableStateOf(false) }
 * ConveySwitch(checked = enabled, onCheckedChange = { enabled = it })
 * ```
 *
 * Turning it on can be a request rather than a fact. Hand the switch a [ConveyState] and it
 * renders it, never disabling itself:
 *
 * ```kotlin
 * val write = rememberConveyStateController()
 * ConveySwitch(
 *     checked = shared,
 *     onCheckedChange = { want -> scope.launch { write.yieldWhile { api.share(want).also { if (it) shared = want } } } },
 *     state = write.state,
 *     labels = ConveyLabels(rest = "Off", selected = "On", yielding = "Saving", blocked = "Owners only"),
 *     onRefuse = { scope.launch { write.refuse() } },
 *     contentDescription = "Share location",
 * )
 * ```
 *
 * - [ConveyState.Yielding]: the thumb stretches while the write lands. A press does nothing.
 * - [ConveyState.Blocked]: the switch leans. A press does not toggle it; it calls [onRefuse].
 * - [ConveyState.Refused]: one shake from the grammar's `refuse` meaning.
 * - Whatever the state, the word for it in [labels] is drawn beside the switch and published as its
 *   `stateDescription`, so a blocked switch always says why.
 *
 * **Accessibility.** The switch is one focusable node with [Role.Switch], a `toggleableState`
 * following [checked], Space/Enter activation, a focus ring, and a semantic click that does what a
 * tap does (including refusing). It is never marked disabled. Give it a name with
 * [contentDescription], or with visible text in [labels] (merged into the node).
 *
 * @param affordance Self-teaching hint shown on first appearance — see [ConveyAffordance]. Pass
 *   [ConveyAffordance.None] to disable it (e.g. for a switch whose affordance is already obvious
 *   from context).
 * @param checkedTrackColor Track colour when [checked]. Defaults to the style palette's `primary`; override the
 *   palette (`ConveyStyle.palette`) or pass your own colour. Left at that default, it
 *   follows [style]'s tone when the tone is a hue.
 * @param uncheckedTrackColor Track colour when not [checked]; defaults to the palette's `surfaceContainerHighest`.
 * @param checkedThumbColor Thumb colour when [checked]. Defaults to the palette's `onPrimary`; left at that, it follows the tone's
 *   on-accent colour when the tone is a hue.
 * @param uncheckedThumbColor Thumb colour when not [checked]; defaults to the palette's `onSurfaceVariant`.
 * @param state The state to render. See above.
 * @param labels Words per state, drawn beside the switch and published as its `stateDescription`
 *   reason. All null (the default) draws no text and adds no reason, so the switch is exactly the
 *   bare track it was.
 * @param style The style levers. The track and thumb take `style.shape.control` (the default
 *   [compose.conveyance.ConveyShapeSet.Pill] is the round shape it always had); a hue tone colours
 *   the checked track (see [checkedTrackColor]). The track keeps its own [trackWidth] x
 *   [trackHeight]; the density lever does not resize it. Motion speed and reduced motion arrive
 *   through [grammar].
 * @param onRefuse Called instead of [onCheckedChange] when the switch is pressed while
 *   [ConveyState.Blocked]. Null means the press does nothing.
 * @param contentDescription The switch's accessible name. Null adds none.
 * @param minTouchTarget Minimum interactive width and height of the whole switch. Unspecified (the
 *   default) keeps the switch's natural size, which is what it always drew; pass
 *   [compose.conveyance.tokens.ConveySize.Component.MinTouchTarget] for a 48 dp target.
 */
@Composable
fun ConveySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trackWidth: Dp = 52.dp,
    trackHeight: Dp = 32.dp,
    thumbSize: Dp = 24.dp,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    affordance: ConveyAffordance = ConveyAffordance.PressHint(scale = 0.9f),
    checkedTrackColor: Color = LocalConveyStyle.current.palette.primary,
    uncheckedTrackColor: Color = LocalConveyStyle.current.palette.surfaceContainerHighest,
    checkedThumbColor: Color = LocalConveyStyle.current.palette.onPrimary,
    uncheckedThumbColor: Color = LocalConveyStyle.current.palette.onSurfaceVariant,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    onRefuse: (() -> Unit)? = null,
    contentDescription: String? = null,
    minTouchTarget: Dp = Dp.Unspecified,
) {
    val palette = style.palette
    val morphSpec = grammar["morph"]
    val shape = style.shape.control
    val trackPadding = (trackHeight - thumbSize) / 2
    val travel = (trackWidth - thumbSize - trackPadding * 2).value

    val trackOn = resolveToneColor(checkedTrackColor, palette.primary, style) { it.accent }
    val thumbOn = resolveToneColor(checkedThumbColor, palette.onPrimary, style) { it.onAccent }

    val trackColor by animateColorAsState(
        targetValue = if (checked) trackOn else uncheckedTrackColor,
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveySwitch.track",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) thumbOn else uncheckedThumbColor,
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveySwitch.thumb",
    )
    val thumbOffset by animateFloatAsState(
        targetValue = if (checked) travel else 0f,
        animationSpec = morphSpec,
        label = "ConveySwitch.thumbOffset",
    )
    val stretch by animateFloatAsState(
        targetValue = switchThumbStretch(state),
        animationSpec = morphSpec,
        label = "ConveySwitch.stretch",
    )
    val extra = thumbSize.value * stretch

    val press = evolvedPress(state)
    val activate: () -> Unit = {
        when (press) {
            EvolvedPress.Act -> onCheckedChange(!checked)
            EvolvedPress.Refuse -> onRefuse?.invoke()
            EvolvedPress.Ignore -> Unit
        }
    }
    val text = switchLabel(checked, state, labels)
    val reason = evolvedStateLabel(state, labels)

    Row(
        modifier = modifier
            .then(
                if (minTouchTarget != Dp.Unspecified) {
                    Modifier.defaultMinSize(minWidth = minTouchTarget, minHeight = minTouchTarget)
                } else {
                    Modifier
                },
            )
            .conveyStateMotion(state = state, lean = 8.dp, yieldFill = Color.Transparent, grammar = grammar)
            .conveyFocusRing(shape = shape, color = palette.onSurface, grammar = grammar)
            .onKeyEvent { event ->
                val activates = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
                if (activates) {
                    if (event.type == KeyEventType.KeyUp) activate()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .semantics(mergeDescendants = true) {
                role = Role.Switch
                toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
                if (contentDescription != null) this.contentDescription = contentDescription
                if (reason != null) stateDescription = reason
                onClick(label = null) {
                    activate()
                    true
                }
            }
            .notATabStop().conveyPress(grammar = grammar, onClick = activate),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(trackWidth, trackHeight)
                .clip(shape)
                .background(trackColor)
                .conveyAffordance(affordance, key = checked, grammar = grammar)
                .padding(trackPadding),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    // While yielding the thumb stretches toward the side it is travelling to.
                    .offset(x = (thumbOffset - if (checked) extra else 0f).dp)
                    .size(width = (thumbSize.value + extra).dp, height = thumbSize)
                    .clip(shape)
                    .background(thumbColor),
            )
        }
        if (text != null) {
            Text(
                text = text,
                color = palette.onSurface,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.06.sp),
            )
        }
    }
}

private fun AnimationSpec<Float>.toColorSpec(): AnimationSpec<Color> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec<Float> -> snap()
    else -> spring()
}
