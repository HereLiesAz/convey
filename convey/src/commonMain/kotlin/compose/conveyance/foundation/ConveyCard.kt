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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Shape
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyPress
import compose.conveyance.conveyRipple
import compose.conveyance.LocalConveyResolvedWeight
import compose.conveyance.presentedConveyWeight
import compose.conveyance.tokens.ConveyShape
import compose.conveyance.tokens.ConveySize

/** The row a card shows while [ConveyState.Blocked] or [ConveyState.Refused]: the reason it cannot act. */
internal fun cardGateText(state: ConveyState, labels: ConveyLabels): String? =
    if (state == ConveyState.Blocked || state == ConveyState.Refused) evolvedStateLabel(state, labels) else null

/**
 * A weight-aware container surface.
 *
 * Per `channels.elevation-reversibility` (the canon's `docs/SPEC-CLAUSES.md`), elevation is not a
 * taste choice here — it carries a specific meaning: "things that float can be dismissed; things that are flush
 * cannot." [elevation] should say something true about this card, not just look nice: a card the
 * person can swipe away or that sits above a modal-free flow floats; a card that's a fixed,
 * permanent part of the layout (a settings section, a form group) sits flush at
 * [compose.conveyance.tokens.ConveySize.Elevation.None].
 *
 * ```kotlin
 * ConveyCard(
 *     elevation = ConveySize.Elevation.Small, // reversible: this card can be dismissed
 *     onClick = { openDetails() },
 * ) {
 *     ConveyListItem(title = { Text("Recent activity") })
 * }
 * ```
 *
 * **States.** The card renders the [ConveyState] it is handed (the caller owns it) and is never
 * disabled. [state] defaults to [ConveyState.Rest]: the card is exactly what it was.
 * - [ConveyState.Selected]: the fill morphs to the style's tone and the content colour to its
 *   on-accent colour.
 * - [ConveyState.Yielding]: the card compresses and a fill sweeps it while the work lands.
 * - [ConveyState.Blocked]: the card leans and opens a line with `labels.blocked` (the reason).
 *   Pressing it calls [onRefuse] instead of [onClick].
 * - [ConveyState.Refused]: one shake; the reason line stays.
 * - [ConveyState.Residue]: flat and collapsed, [content] is replaced by `labels.residue` and an
 *   [undoLabel] control that calls [onUndo]. Archiving is reversible in place, so no dialog.
 *
 * ```kotlin
 * val archive = rememberConveyStateController()
 * ConveyCard(
 *     state = archive.state,
 *     labels = ConveyLabels(blocked = "Needs Pro to archive", residue = "Archived"),
 *     onRefuse = { scope.launch { archive.refuse() } },
 *     onUndo = { archive.set(ConveyState.Rest) },
 * ) { Text("Studio notes") }
 * ```
 *
 * **Accessibility.** A card with an [onClick] is one focusable merged [Role.Button] with a focus
 * ring, Enter/Space activation, a semantic click doing what a tap does, `selected` while
 * [ConveyState.Selected], and the state's reason as `stateDescription`. A static card publishes
 * nothing except such a reason.
 *
 * @param weight The card's declared emphasis, kept for compatibility. Emphasis belongs to Acts
 *   ([ConveyOffer]), not to a surface; the card still claims it in the surrounding system, and
 *   what it presents is the resolved level: its content reads it from
 *   [compose.conveyance.LocalConveyResolvedWeight] and the card publishes it as
 *   [compose.conveyance.ConveyResolvedWeightKey]. The card draws nothing from it. See [ConveyWeight].
 * @param elevation Shadow depth — see the doc above for what it actually communicates. Use
 *   [compose.conveyance.tokens.ConveySize.Elevation]'s tokens, not an arbitrary value. A
 *   [ConveyState.Residue] card is flat.
 * @param shape Corner shape. See [compose.conveyance.tokens.ConveyShape]. Left at its default
 *   it follows `style.shape.surface` when the style picks a family other than Pill.
 * @param color Background fill. [Color.Unspecified] (the default) means the style palette's
 *   `surfaceContainer`; left at that, it morphs to the tone when [ConveyState.Selected], or when the
 *   tone is a hue.
 * @param minHeight Minimum height. Defaults to [compose.conveyance.tokens.ConveySize.Component.CardMinHeight].
 * @param onClick If set, the card is pressable: ripple + press-scale feedback, same as
 *   [ConveyListItem]. If null, the card is a static container.
 * @param state The state to render. See States above.
 * @param labels `blocked`/`refused` is the reason line, `residue` the text of the collapsed
 *   trace; all of `blocked`, `refused`, `yielding`, `settled`, `residue` are published as the
 *   `stateDescription`.
 * @param style The style levers (shape family, tone). The density lever does not resize a card.
 * @param onRefuse Called instead of [onClick] when the card is pressed while [ConveyState.Blocked].
 * @param onUndo Called when the undo control is pressed while [ConveyState.Residue]. Null shows no
 *   undo control.
 * @param undoLabel The undo control's text.
 * @param content The card's content, laid out in a [Box] with [ConveySize.Medium] padding.
 */
@Composable
fun ConveyCard(
    modifier: Modifier = Modifier,
    weight: ConveyWeight = ConveyWeight.Secondary,
    elevation: Dp = ConveySize.Elevation.XSmall,
    shape: Shape = ConveyShape.Medium,
    color: Color = Color.Unspecified,
    minHeight: Dp = ConveySize.Component.CardMinHeight,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    onClick: (() -> Unit)? = null,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    onRefuse: (() -> Unit)? = null,
    onUndo: (() -> Unit)? = null,
    undoLabel: String = DefaultUndoLabel,
    content: @Composable () -> Unit,
) {
    // A compatibility claim: present only the resolved level, never the declaration.
    val emphasis = presentedConveyWeight(weight)
    val residue = state == ConveyState.Residue
    val selected = state == ConveyState.Selected
    val cardShape = resolveShape(shape, ConveyShape.Medium, style) { it.surface }
    val palette = style.palette
    val base = if (color.isSpecified) color else palette.surfaceContainer
    val fill = resolveToneColor(base, palette.surfaceContainer, style, forceTone = selected) { it.accent }
    val onFill = resolveToneColor(palette.onSurface, palette.onSurface, style, forceTone = selected) { it.onAccent }

    val background by animateColorAsState(
        targetValue = if (residue) palette.surfaceContainerLow else fill,
        animationSpec = grammar["morph"].toColorSpec(),
        label = "ConveyCard.background",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) onFill else if (residue) palette.onSurfaceVariant else palette.onSurface,
        animationSpec = grammar["morph"].toColorSpec(),
        label = "ConveyCard.content",
    )
    val collapse by animateFloatAsState(
        targetValue = if (residue) 1f else 0f,
        animationSpec = grammar["dismiss"],
        label = "ConveyCard.collapse",
    )
    val gateText = cardGateText(state, labels)
    val gate by animateFloatAsState(
        targetValue = if (gateText != null) 1f else 0f,
        animationSpec = grammar["reveal"],
        label = "ConveyCard.gate",
    )
    // Keeps the reason on screen while the line closes.
    val gateShown = gateText ?: evolvedStateLabel(ConveyState.Blocked, labels)

    val press = evolvedPress(state)
    val activate: (() -> Unit)? = if (onClick == null) null else {
        {
            when (press) {
                EvolvedPress.Act -> onClick()
                EvolvedPress.Refuse -> onRefuse?.invoke()
                EvolvedPress.Ignore -> Unit
            }
        }
    }
    val interactive = activate != null && !residue

    val interactionModifier = if (interactive) {
        Modifier
            .conveyRipple(grammar = grammar)
            .notATabStop().conveyPress(grammar = grammar, onClick = activate)
    } else {
        Modifier
    }

    val reason = evolvedStateLabel(state, labels)
    val semanticsModifier = when {
        interactive -> Modifier
            .onKeyEvent { event ->
                val activates = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
                if (activates) {
                    if (event.type == KeyEventType.KeyUp) activate()
                    true
                } else {
                    false
                }
            }
            .conveyFocusRing(shape = cardShape, color = palette.onSurface, grammar = grammar)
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
        reason != null -> Modifier.semantics { stateDescription = reason }
        else -> Modifier
    }

    Box(
        modifier = modifier
            .conveyStateMotion(state = state, lean = 10.dp, yieldFill = Color.Transparent, grammar = grammar)
            .defaultMinSize(minHeight = minHeight * (1f - collapse))
            .then(emphasis.modifier)
            .shadow(elevation = elevation * (1f - collapse), shape = cardShape)
            .clip(cardShape)
            .background(background)
            .evolvedYieldFill(
                active = state == ConveyState.Yielding,
                color = contentColor.copy(alpha = 0.14f),
                grammar = grammar,
            )
            .then(semanticsModifier)
            .then(interactionModifier)
            .padding(horizontal = ConveySize.Medium, vertical = ConveySize.Medium - 10.dp * collapse),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides contentColor,
            LocalConveyResolvedWeight provides emphasis.resolved,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(ConveySize.Small)) {
                Box(Modifier.evolvedCollapse(openFraction = 1f - collapse, horizontal = false)) { content() }
                if (gate > 0.01f && gateShown != null) {
                    Text(
                        text = "$gateShown ›",
                        modifier = Modifier.evolvedCollapse(openFraction = gate, horizontal = false),
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.09.sp),
                    )
                }
                if (collapse > 0.01f) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .evolvedCollapse(openFraction = collapse, horizontal = false),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = labels.residue ?: "",
                            style = TextStyle(textDecoration = TextDecoration.LineThrough, fontWeight = FontWeight.Medium),
                        )
                        if (onUndo != null) {
                            Text(
                                text = undoLabel,
                                style = TextStyle(textDecoration = TextDecoration.Underline, fontWeight = FontWeight.Medium),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = ConveySize.Component.MinTouchTarget, minHeight = ConveySize.Component.MinTouchTarget)
                                    .semantics { role = Role.Button }
                                    .conveyPress(grammar = grammar, onClick = onUndo)
                                    .padding(horizontal = ConveySize.Small, vertical = ConveySize.Medium),
                            )
                        }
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
