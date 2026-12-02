package compose.conveyance.foundation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyPress
import compose.conveyance.conveyRipple
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyShape
import compose.conveyance.tokens.ConveySize

/**
 * A compact, selectable tag. Selected/unselected is a morph (background and content color), the
 * same "the element IS its state" principle as [ConveyStateHost] rather than a swapped
 * background drawable.
 *
 * Removal is a plain [onRemove] callback, deliberately not wired to [ConveyReversal] itself --
 * a single chip doesn't know whether its removal should be reversible; compose it inside a
 * [ConveyReversal] yourself if it should be:
 *
 * ```kotlin
 * ConveyReversal(item = tag, state = reversalState) {
 *     ConveyChip(label = { Text(tag.name) }, onRemove = { reversalState.destroy(tag) })
 * }
 * ```
 *
 * **Accessibility.** A chip with an [onClick] (or an [onRemove]) is one merged, focusable node:
 * - [role] and `selected` reach the semantics tree. By default the chip is a [Role.Checkbox] with
 *   a `toggleableState` of On/Off following [selected] (the filter-chip case: each activation
 *   flips it). Pass [Role.RadioButton] for a chip that is one choice of a group (the node then
 *   exposes `selected` instead), or [Role.Button] for an action chip that has no selected state.
 * - It takes keyboard focus, shows a focus ring (a [ConveySize.Stroke.Thick] outline in
 *   [ConveyColor.OnSurface] -- no hue, same as the rest of the library's non-colour cues), and
 *   Enter/NumPadEnter/Space activate it; Delete/Backspace trigger [onRemove]. A screen reader gets
 *   the same removal as a custom "[removeLabel]" action, so the 16dp pointer-only "x" is not the
 *   only way to dismiss a chip.
 * - The chip is at least [minTouchTarget] tall and wide when it is interactive, centred in that
 *   area, with the visible chip drawn at its natural size inside it.
 * A chip with neither callback is decorative and publishes nothing, as before.
 *
 * @param selected Morphs the chip's colors between selected and unselected.
 * @param leading Optional content before [label] — typically a small icon or a [ConveyAvatar].
 * @param onClick If set, the chip body is pressable (ripple + press-scale).
 * @param onRemove If set, shows a trailing dismiss control that calls this directly.
 * @param selectedColor Background while [selected]. Defaults to [ConveyColor.SecondaryContainer]; pass your
 *   product's own role colour — [ConveyColor] is a reference palette, not a theme.
 * @param selectedContentColor Content colour while [selected].
 * @param unselectedColor Background while not [selected].
 * @param unselectedContentColor Content colour while not [selected].
 * @param role Semantic role of an interactive chip; null (the default) means [Role.Checkbox]. See
 *   the Accessibility section above.
 * @param removeLabel Accessibility label of the remove action, shown to a screen reader when
 *   [onRemove] is set.
 * @param minTouchTarget Minimum interactive width/height. Defaults to
 *   [ConveySize.Component.MinTouchTarget] (48dp); pass [Dp.Unspecified] to opt out and size the
 *   chip purely by its content.
 */
@Composable
fun ConveyChip(
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    onClick: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    selectedColor: Color = ConveyColor.SecondaryContainer,
    selectedContentColor: Color = ConveyColor.OnSecondaryContainer,
    unselectedColor: Color = ConveyColor.SurfaceContainerHigh,
    unselectedContentColor: Color = ConveyColor.OnSurfaceVariant,
    role: Role? = null,
    removeLabel: String = "Remove",
    minTouchTarget: Dp = ConveySize.Component.MinTouchTarget,
) {
    val morphSpec = grammar["morph"]

    val backgroundColor by animateColorAsState(
        targetValue = if (selected) selectedColor else unselectedColor,
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveyChip.background",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) selectedContentColor else unselectedContentColor,
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveyChip.content",
    )

    val interactive = onClick != null || onRemove != null
    var focused by remember { mutableStateOf(false) }

    val interactionModifier = if (onClick != null) {
        Modifier
            .conveyRipple(grammar = grammar)
            .conveyPress(grammar = grammar, onClick = onClick)
    } else {
        Modifier
    }

    // Everything the accessibility tree and the keyboard see lives on the outer, touch-target-sized
    // box; the visible chip is drawn inside it at its natural size.
    val outerModifier = if (interactive) {
        val effectiveRole = role ?: Role.Checkbox
        modifier
            .then(
                if (minTouchTarget != Dp.Unspecified) {
                    Modifier.defaultMinSize(minWidth = minTouchTarget, minHeight = minTouchTarget)
                } else {
                    Modifier
                },
            )
            .onKeyEvent { event ->
                val activates = event.key == Key.Enter || event.key == Key.NumPadEnter ||
                    event.key == Key.Spacebar
                val removes = event.key == Key.Delete || event.key == Key.Backspace
                when {
                    activates && onClick != null -> {
                        if (event.type == KeyEventType.KeyUp) onClick()
                        true
                    }
                    removes && onRemove != null -> {
                        if (event.type == KeyEventType.KeyUp) onRemove()
                        true
                    }
                    else -> false
                }
            }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .semantics(mergeDescendants = true) {
                if (onClick != null) {
                    this.role = effectiveRole
                    when (effectiveRole) {
                        Role.RadioButton -> this.selected = selected
                        Role.Button -> Unit
                        else -> this.toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                    }
                    onClick(label = null) {
                        onClick()
                        true
                    }
                }
                if (onRemove != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(removeLabel) {
                            onRemove()
                            true
                        },
                    )
                }
            }
    } else {
        modifier
    }

    Box(modifier = outerModifier, contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier
                .clip(ConveyShape.Circle)
                .background(backgroundColor)
                .then(interactionModifier)
                .padding(horizontal = ConveySize.Medium, vertical = ConveySize.Small)
                .then(
                    if (focused) {
                        Modifier.border(ConveySize.Stroke.Thick, ConveyColor.OnSurface, ConveyShape.Circle)
                    } else {
                        Modifier
                    },
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ConveySize.XSmall),
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                leading?.invoke()
                label()
                if (onRemove != null) {
                    Box(
                        modifier = Modifier
                            .size(ConveySize.Component.IconSmall)
                            .clip(ConveyShape.Circle)
                            // The merged chip node already offers removal as a custom action
                            // and Delete/Backspace; the glyph must not be read as text.
                            .clearAndSetSemantics {}
                            .conveyPress(scale = 0.85f, grammar = grammar, onClick = onRemove),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "×", color = contentColor)
                    }
                }
            }
        }
    }
}

private fun AnimationSpec<Float>.toColorSpec(): AnimationSpec<Color> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec<Float> -> snap()
    else -> spring()
}
