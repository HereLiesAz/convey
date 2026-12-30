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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyResolvedWeight
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyPress
import compose.conveyance.conveyRipple
import compose.conveyance.presentedConveyWeight
import compose.conveyance.tokens.ConveySize

/** What a list row does when pressed in [state]: a removed row restores, otherwise [evolvedPress]. */
internal enum class RowPress { Act, Refuse, Undo, Ignore }

internal fun listItemPress(state: ConveyState): RowPress = when {
    state == ConveyState.Residue -> RowPress.Undo
    else -> when (evolvedPress(state)) {
        EvolvedPress.Act -> RowPress.Act
        EvolvedPress.Refuse -> RowPress.Refuse
        EvolvedPress.Ignore -> RowPress.Ignore
    }
}

/**
 * A single row: the most common visual object in any product. One element carrying a leading
 * slot (icon/avatar), a title, an optional subtitle, and a trailing slot (icon/action/value) --
 * weight-aware and grammar-driven, the same way every other Convey element is, rather than a
 * bare `Row` a product has to re-assemble by hand on every screen.
 *
 * ```kotlin
 * ConveyListItem(
 *     title = { Text("Invoice #4021") },
 *     subtitle = { Text("Due in 3 days") },
 *     leading = { ConveyAvatar(name = "Acme Co") },
 *     trailing = { Text("$412.00") },
 *     onClick = { openInvoice() },
 * )
 * ```
 *
 * **States.** The row renders the [ConveyState] it is handed and is never disabled; [state]
 * defaults to [ConveyState.Rest], the row as it was.
 * - [ConveyState.Pressed]: squeezes, with a dimmer fill.
 * - [ConveyState.Selected]: the fill morphs to the style's tone and the text to its on-accent
 *   colour; no second highlight appears. (A [leading] that draws its own fill, like
 *   [ConveyAvatar], keeps it: pass it the inverse yourself if you want the mark to invert too.)
 * - [ConveyState.Yielding]: a fill sweeps the row while the work lands.
 * - [ConveyState.Settled]: one overshoot, and a check grows in before [trailing].
 * - [ConveyState.Blocked]/[ConveyState.Refused]: lean / one shake; a press calls [onRefuse].
 * - [ConveyState.Residue]: the row collapses to its struck title and an undo control
 *   ([undoLabel]) that calls [onUndo]; tapping the row does the same.
 *
 * **Accessibility.** A row with an [onClick] is one focusable merged [Role.Button] with a focus
 * ring, Enter/Space activation and a semantic click that does what a tap does; `selected` while
 * [ConveyState.Selected]; the state's word from [labels] as `stateDescription` (the reason it is
 * blocked, what it settled as). A residue row exposes undo as a button. Verified under headless
 * semantics only.
 *
 * @param title The item's primary label. Rendered at the style palette's `onSurface`.
 * @param subtitle Secondary detail beneath [title], if any. Rendered at
 *   the palette's `onSurfaceVariant`.
 * @param leading Content before the text column -- typically a [ConveyAvatar] or an icon.
 * @param trailing Content after the text column -- typically a value, an icon, or a small control.
 * @param weight The row's declared emphasis, kept for compatibility. Emphasis belongs to Acts
 *   ([ConveyOffer]), not to a row; the row still claims it in the surrounding system, and what it
 *   presents is the resolved level: its slots read it from [compose.conveyance.LocalConveyResolvedWeight]
 *   and the row publishes it as [compose.conveyance.ConveyResolvedWeightKey]. The row draws nothing
 *   from it. See [compose.conveyance.ConveyWeight].
 * @param minHeight The row's minimum height. Defaults to [ConveySize.Component.ListItem]; use
 *   [ConveySize.Component.ListItemSmall]/`Large`/`XLarge` for denser or roomier lists.
 * @param onClick If set, the row is pressable: ripple + press-scale feedback via
 *   [compose.conveyance.conveyRipple]/[compose.conveyance.conveyPress]. If null, the row is
 *   inert -- caller is still responsible for [compose.conveyance.conveyInert] if that's
 *   deliberate, per the audit story in [compose.conveyance.ConveyAffordance].
 * @param state The state to render. See States above.
 * @param labels The word per state, published as `stateDescription`.
 * @param style The style levers: the row's corners follow `style.shape.surface` (it is only
 *   visible when a state gives the row a fill) and a tone fills it when selected. The density
 *   lever is [minHeight]'s job here. Speed and reduced motion arrive through [grammar].
 * @param onRefuse Called instead of [onClick] when the row is pressed while [ConveyState.Blocked].
 * @param onUndo Called by the undo control (or a tap) while [ConveyState.Residue].
 * @param undoLabel The undo control's text.
 */
@Composable
fun ConveyListItem(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    weight: ConveyWeight = ConveyWeight.Secondary,
    minHeight: Dp = ConveySize.Component.ListItem,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    onClick: (() -> Unit)? = null,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    onRefuse: (() -> Unit)? = null,
    onUndo: (() -> Unit)? = null,
    undoLabel: String = DefaultUndoLabel,
) {
    val palette = style.palette
    // A compatibility claim: present only the resolved level, never the declaration.
    val emphasis = presentedConveyWeight(weight)
    val residue = state == ConveyState.Residue
    val selected = state == ConveyState.Selected
    val shape = style.shape.surface
    val morph = grammar["morph"]

    val accent = resolveToneColor(Color.Unspecified, Color.Unspecified, style, forceTone = true) { it.accent }
    val onAccent = resolveToneColor(Color.Unspecified, Color.Unspecified, style, forceTone = true) { it.onAccent }

    val fill by animateColorAsState(
        targetValue = when (state) {
            ConveyState.Selected -> accent
            ConveyState.Pressed -> palette.onSurface.copy(alpha = 0.16f)
            ConveyState.Residue -> palette.surfaceContainerLow.copy(alpha = 0.85f)
            else -> Color.Transparent
        },
        animationSpec = morph.toColorSpec(),
        label = "ConveyListItem.fill",
    )
    val titleColor by animateColorAsState(
        targetValue = if (selected) onAccent else palette.onSurface,
        animationSpec = morph.toColorSpec(),
        label = "ConveyListItem.title",
    )
    val subtitleColor by animateColorAsState(
        targetValue = if (selected) onAccent.copy(alpha = 0.8f) else palette.onSurfaceVariant,
        animationSpec = morph.toColorSpec(),
        label = "ConveyListItem.subtitle",
    )
    val collapse by animateFloatAsState(
        targetValue = if (residue) 1f else 0f,
        animationSpec = grammar["dismiss"],
        label = "ConveyListItem.collapse",
    )
    val check by animateFloatAsState(
        targetValue = if (state == ConveyState.Settled) 1f else 0f,
        animationSpec = morph,
        label = "ConveyListItem.check",
    )

    val press = listItemPress(state)
    val activate: (() -> Unit)? = if (onClick == null && !residue) null else {
        {
            when (press) {
                RowPress.Act -> onClick?.invoke()
                RowPress.Refuse -> onRefuse?.invoke()
                RowPress.Undo -> onUndo?.invoke()
                RowPress.Ignore -> Unit
            }
        }
    }

    val interactionModifier = if (activate != null) {
        Modifier
            .conveyRipple(grammar = grammar)
            .notATabStop().conveyPress(grammar = grammar, onClick = activate)
    } else {
        Modifier
    }

    val reason = evolvedStateLabel(state, labels)
    val semanticsModifier = if (activate != null && !residue) {
        Modifier
            .onKeyEvent { event ->
                val activates = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
                if (activates) {
                    if (event.type == KeyEventType.KeyUp) activate()
                    true
                } else {
                    false
                }
            }
            .conveyFocusRing(shape = shape, color = palette.onSurface, grammar = grammar)
            .focusable()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (selected) this.selected = true
                if (reason != null) stateDescription = reason
                onClick(label = null) {
                    activate()
                    true
                }
            }
    } else if (reason != null) {
        Modifier.semantics { stateDescription = reason }
    } else {
        Modifier
    }

    // The slots read the resolved level; the declaration is never handed on.
    CompositionLocalProvider(LocalConveyResolvedWeight provides emphasis.resolved) {
        Row(
            modifier = modifier
                .conveyStateMotion(state = state, lean = 10.dp, yieldFill = Color.Transparent, grammar = grammar)
                .fillMaxWidth()
                .heightIn(min = minHeight - (minHeight - ConveySize.Component.ListItemSmall).coerceAtLeast(0.dp) * collapse)
                .then(emphasis.modifier)
                .clip(shape)
                .background(fill)
                .evolvedYieldFill(
                    active = state == ConveyState.Yielding,
                    color = palette.onSurface.copy(alpha = 0.14f),
                    grammar = grammar,
                )
                .then(semanticsModifier)
                .then(interactionModifier)
                .padding(horizontal = ConveySize.Medium, vertical = ConveySize.Small),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                Box(Modifier.evolvedCollapse(openFraction = 1f - collapse, horizontal = true)) {
                    Box(Modifier.padding(end = ConveySize.Medium)) { leading() }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                CompositionLocalProvider(
                    LocalContentColor provides titleColor,
                    LocalTextStyle provides if (collapse > 0.5f) {
                        LocalTextStyle.current.copy(textDecoration = TextDecoration.LineThrough)
                    } else {
                        LocalTextStyle.current
                    },
                ) { title() }
                subtitle?.let {
                    Box(Modifier.evolvedCollapse(openFraction = 1f - collapse, horizontal = false)) {
                        Box(Modifier.padding(top = ConveySize.XSmall)) {
                            CompositionLocalProvider(LocalContentColor provides subtitleColor) { it() }
                        }
                    }
                }
                // Drawn for the eye; the row already speaks it as its state.
                Box(Modifier.clearAndSetSemantics {}) {
                    ConveyInputMessage(conveyInPlaceReason(state, labels), grammar, color = subtitleColor, style = style)
                }
            }

            if (check > 0.01f) {
                Box(Modifier.padding(start = ConveySize.Medium)) {
                    EvolvedGlyph(EvolvedGlyphKind.Check, titleColor, openFraction = check)
                }
            }

            if (trailing != null) {
                Box(Modifier.evolvedCollapse(openFraction = 1f - collapse, horizontal = true)) {
                    Box(Modifier.padding(start = ConveySize.Medium)) { trailing() }
                }
            }

            if (collapse > 0.01f && onUndo != null) {
                Text(
                    text = undoLabel,
                    color = titleColor,
                    style = LocalTextStyle.current.copy(
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                    ),
                    modifier = Modifier
                        .evolvedCollapse(openFraction = collapse, horizontal = true)
                        .defaultMinSize(minHeight = ConveySize.Component.MinTouchTarget)
                        .semantics { role = Role.Button }
                        .conveyPress(grammar = grammar, onClick = onUndo)
                        .padding(horizontal = ConveySize.Small),
                )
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
