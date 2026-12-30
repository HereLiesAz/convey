package compose.conveyance.foundation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.rememberConveyMotionPolicy
import compose.conveyance.ConveyDensity
import compose.conveyance.ConveyShapeSet
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveyTone
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyPress
import compose.conveyance.conveyRipple
import compose.conveyance.tokens.ConveySize
import kotlin.math.roundToInt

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
 * **States.** A chip renders the [ConveyState] it is handed (the caller owns it, as with
 * [ConveyOffer]'s `phase`); it never disables itself. [state] defaults to [ConveyState.Rest], in
 * which case the chip looks and behaves exactly as it did before [state] existed.
 * - [ConveyState.Selected]: the fill morphs to the style's tone (see [style]) and a tick grows in.
 *   The older [selected] flag still works and keeps the older [selectedColor] look.
 * - [ConveyState.Yielding]: the chip compresses and fills in place while the work lands. Presses do
 *   nothing; it is working.
 * - [ConveyState.Blocked]: the chip leans and shows a lock. Pressing it (or its remove) does not run
 *   [onClick]/[onRemove]; it calls [onRefuse], so the caller can show [ConveyState.Refused] (the
 *   shake) and say why via [labels].
 * - [ConveyState.Refused]: one shake, from the grammar's `refuse` meaning.
 * - [ConveyState.Residue]: the chip collapses sideways to nothing and an undo control takes its
 *   place, labelled `labels.residue` (default "Undo"). Pressing it calls [onUndo]. Removal is
 *   reversible in place, so no confirm and no snackbar.
 *
 * **Accessibility.** A chip with an [onClick] (or an [onRemove]) is one merged, focusable node:
 * - [role] and `selected` reach the semantics tree. By default the chip is a [Role.Checkbox] with
 *   a `toggleableState` of On/Off following [selected] (or [ConveyState.Selected]; the filter-chip
 *   case: each activation flips it). Pass [Role.RadioButton] for a chip that is one choice of a
 *   group (the node then exposes `selected` instead), or [Role.Button] for an action chip that has
 *   no selected state.
 * - It takes keyboard focus, shows a focus ring (a [ConveySize.Stroke.Thick] outline in
 *   the palette's `onSurface` -- no hue, same as the rest of the library's non-colour cues), and
 *   Enter/NumPadEnter/Space activate it; Delete/Backspace trigger [onRemove]. A screen reader gets
 *   the same removal as a custom "[removeLabel]" action, so the 16dp pointer-only "x" is not the
 *   only way to dismiss a chip.
 * - A blocked, refused, yielding, settled or removed chip publishes the matching label from
 *   [labels] as its `stateDescription` (the reason it cannot act). It is never marked disabled.
 * - The chip is at least [minTouchTarget] tall and wide when it is interactive, centred in that
 *   area, with the visible chip drawn at its natural size inside it.
 * A chip with neither callback is decorative and publishes nothing, as before.
 *
 * ```kotlin
 * val tag = rememberConveyStateController()
 * ConveyChip(
 *     label = { Text("Halftone") },
 *     state = tag.state,
 *     labels = ConveyLabels(blocked = "Pro only", residue = "Undo Halftone"),
 *     onClick = { toggle() },
 *     onRefuse = { scope.launch { tag.refuse() } },
 *     onRemove = { tag.set(ConveyState.Residue) },
 *     onUndo = { tag.set(ConveyState.Rest) },
 * )
 * ```
 *
 * @param selected Morphs the chip's colors between selected and unselected.
 * @param leading Optional content before [label] — typically a small icon or a [ConveyAvatar].
 * @param onClick If set, the chip body is pressable (ripple + press-scale).
 * @param onRemove If set, shows a trailing dismiss control that calls this directly.
 * @param selectedColor Background while [selected]. Defaults to the style palette's `secondaryContainer`; override the
 *   palette (`ConveyStyle.palette`) or pass your own colour. Left at that default, it follows [style]'s tone when the tone is a hue, or when [state] is
 *   [ConveyState.Selected].
 * @param selectedContentColor Content colour while [selected]; defaults to the palette's `onSecondaryContainer`.
 * @param unselectedColor Background while not [selected]; defaults to the palette's `surfaceContainerHigh`.
 * @param unselectedContentColor Content colour while not [selected]; defaults to the palette's `onSurfaceVariant`.
 * @param role Semantic role of an interactive chip; null (the default) means [Role.Checkbox]. See
 *   the Accessibility section above.
 * @param removeLabel Accessibility label of the remove action, shown to a screen reader when
 *   [onRemove] is set.
 * @param outline An outline drawn on the visible chip, inside the touch-target box, so it rings the
 *   chip and not the (larger) box. Put a border in [modifier] and it rings the box instead, because
 *   [modifier] lands on the outer touch-target box. Null (the default) draws none.
 * @param minTouchTarget Minimum interactive width/height. Defaults to
 *   [ConveySize.Component.MinTouchTarget] (48dp); pass [Dp.Unspecified] to opt out and size the
 *   chip purely by its content.
 * @param state The state to render. See States above.
 * @param labels Words per state: `selected` is not drawn (the tick is), `blocked`/`refused`/
 *   `yielding`/`settled` are the reason published to assistive technology, and `residue` is the
 *   text of the undo control.
 * @param style The style levers. The corner family is `style.shape.control`; the tone colours the
 *   selected fill (see [selectedColor]). Motion speed and reduced motion arrive through [grammar],
 *   which [compose.conveyance.ConveySystem] already scales.
 * @param onRefuse Called instead of [onClick]/[onRemove] when the chip is pressed while
 *   [ConveyState.Blocked]. Null means the press does nothing.
 * @param onUndo Called when the undo control is pressed while [ConveyState.Residue]. Null means a
 *   removed chip shows no undo and is inert.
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
    selectedColor: Color = LocalConveyStyle.current.palette.secondaryContainer,
    selectedContentColor: Color = LocalConveyStyle.current.palette.onSecondaryContainer,
    unselectedColor: Color = LocalConveyStyle.current.palette.surfaceContainerHigh,
    unselectedContentColor: Color = LocalConveyStyle.current.palette.onSurfaceVariant,
    role: Role? = null,
    removeLabel: String = "Remove",
    minTouchTarget: Dp = ConveySize.Component.MinTouchTarget,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    onRefuse: (() -> Unit)? = null,
    onUndo: (() -> Unit)? = null,
    outline: BorderStroke? = null,
) {
    val palette = style.palette
    val morphSpec = grammar["morph"]
    val residue = state == ConveyState.Residue
    val isSelected = selected || state == ConveyState.Selected
    val controlShape = style.shape.control

    val fillSelected = resolveToneColor(
        explicit = selectedColor,
        legacy = palette.secondaryContainer,
        style = style,
        forceTone = state == ConveyState.Selected,
    ) { it.accent }
    val contentSelected = resolveToneColor(
        explicit = selectedContentColor,
        legacy = palette.onSecondaryContainer,
        style = style,
        forceTone = state == ConveyState.Selected,
    ) { it.onAccent }

    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) fillSelected else unselectedColor,
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveyChip.background",
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) contentSelected else unselectedContentColor,
        animationSpec = morphSpec.toColorSpec(),
        label = "ConveyChip.content",
    )

    // How far the chip has collapsed into its residue (0 = a chip, 1 = only the undo control).
    val collapse by animateFloatAsState(
        targetValue = if (residue) 1f else 0f,
        animationSpec = grammar["dismiss"],
        label = "ConveyChip.collapse",
    )
    val tick by animateFloatAsState(
        targetValue = if (state == ConveyState.Selected) 1f else 0f,
        animationSpec = morphSpec,
        label = "ConveyChip.tick",
    )
    val lock by animateFloatAsState(
        targetValue = if (state == ConveyState.Blocked) 1f else 0f,
        animationSpec = morphSpec,
        label = "ConveyChip.lock",
    )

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
    val remove: (() -> Unit)? = if (onRemove == null || residue) null else {
        {
            when (press) {
                EvolvedPress.Act -> onRemove()
                EvolvedPress.Refuse -> onRefuse?.invoke()
                EvolvedPress.Ignore -> Unit
            }
        }
    }
    val undoText = labels.residue ?: DefaultUndoLabel
    val undo: (() -> Unit)? = if (residue) onUndo else null

    val interactive = onClick != null || onRemove != null || undo != null
    var focused by remember { mutableStateOf(false) }

    val interactionModifier = if (activate != null && !residue) {
        Modifier
            .conveyRipple(grammar = grammar)
            .notATabStop().conveyPress(grammar = grammar, onClick = activate)
    } else {
        Modifier
    }

    // Everything the accessibility tree and the keyboard see lives on the outer, touch-target-sized
    // box; the visible chip is drawn inside it at its natural size.
    val outerModifier = if (interactive) {
        val effectiveRole = role ?: Role.Checkbox
        val reason = evolvedStateLabel(state, labels)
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
                    residue && activates && undo != null -> {
                        if (event.type == KeyEventType.KeyUp) undo()
                        true
                    }
                    activates && activate != null && !residue -> {
                        if (event.type == KeyEventType.KeyUp) activate()
                        true
                    }
                    removes && remove != null -> {
                        if (event.type == KeyEventType.KeyUp) remove()
                        true
                    }
                    else -> false
                }
            }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .semantics(mergeDescendants = true) {
                if (reason != null) stateDescription = reason
                if (residue) {
                    if (undo != null) {
                        this.role = Role.Button
                        onClick(label = undoText) {
                            undo()
                            true
                        }
                    }
                } else {
                    if (activate != null) {
                        this.role = effectiveRole
                        when (effectiveRole) {
                            Role.RadioButton -> this.selected = isSelected
                            Role.Button -> Unit
                            else -> this.toggleableState = if (isSelected) ToggleableState.On else ToggleableState.Off
                        }
                        onClick(label = null) {
                            activate()
                            true
                        }
                    }
                    if (remove != null) {
                        customActions = listOf(
                            CustomAccessibilityAction(removeLabel) {
                                remove()
                                true
                            },
                        )
                    }
                }
            }
    } else {
        modifier
    }

    Box(modifier = outerModifier, contentAlignment = Alignment.Center) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        // Motion is on the pill, not on the touch target: the hit area stays put
                        // while the chip leans, squeezes or shakes. The yield fill is drawn below,
                        // clipped to the pill, because the engine's own fill is not shape-aware.
                        .conveyStateMotion(
                            state = state,
                            lean = 8.dp,
                            yieldFill = Color.Transparent,
                            grammar = grammar,
                        )
                        .evolvedCollapse(openFraction = 1f - collapse, horizontal = true)
                        .clip(controlShape)
                        .background(backgroundColor)
                        .then(if (outline != null) Modifier.border(outline, controlShape) else Modifier)
                        .evolvedYieldFill(
                            active = state == ConveyState.Yielding,
                            color = contentColor.copy(alpha = 0.18f),
                            grammar = grammar,
                        )
                        .then(interactionModifier)
                        .padding(horizontal = ConveySize.Medium, vertical = ConveySize.Small)
                        .then(
                            if (focused) {
                                Modifier.border(ConveySize.Stroke.Thick, palette.onSurface, controlShape)
                            } else {
                                Modifier
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ConveySize.XSmall),
                ) {
                    CompositionLocalProvider(LocalContentColor provides contentColor) {
                        if (tick > 0.01f) EvolvedGlyph(EvolvedGlyphKind.Check, contentColor, openFraction = tick)
                        if (lock > 0.01f) EvolvedGlyph(EvolvedGlyphKind.Lock, contentColor, openFraction = lock)
                        leading?.invoke()
                        label()
                        if (onRemove != null) {
                            Box(
                                modifier = Modifier
                                    .size(ConveySize.Component.IconSmall)
                                    .clip(LocalConveyStyle.current.shape.control)
                                    // The merged chip node already offers removal as a custom action
                                    // and Delete/Backspace; the glyph must not be read as text.
                                    .clearAndSetSemantics {}
                                    .notATabStop().conveyPress(scale = 0.85f, grammar = grammar, onClick = remove),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "×", color = contentColor)
                            }
                        }
                    }
                }
                if (collapse > 0.01f && onUndo != null) {
                    Text(
                        text = undoText,
                        color = palette.onSurface,
                        style = androidx.compose.ui.text.TextStyle(
                            fontWeight = FontWeight.Medium,
                            textDecoration = TextDecoration.Underline,
                        ),
                        modifier = Modifier
                            .evolvedCollapse(openFraction = collapse, horizontal = true)
                            .notATabStop().conveyPress(scale = 0.94f, grammar = grammar, onClick = undo)
                            .padding(horizontal = ConveySize.Small, vertical = ConveySize.Small),
                    )
                }
            }
            // Drawn for the eye; the chip already speaks it as its state.
            Box(Modifier.clearAndSetSemantics {}) {
                ConveyInputMessage(conveyInPlaceReason(state, labels), grammar, style = style)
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

// ── Shared logic for the evolved elements ─────────────────────────────────────────────────────
//
// ConveyOffer, ConveyChip, ConveySwitch, ConveySegmentedControl, ConveyBadge, ConveyCard,
// ConveyListItem and ConveyAvatar all render a caller-owned [ConveyState] the same way. The
// decisions below are pure, so they are unit tested (ConveyEvolvedLogicTest) rather than
// re-derived in each composable.

/** The undo word used when a residue has no label of its own. */
internal const val DefaultUndoLabel = "Undo"

/** What a press means in a given [ConveyState]. */
internal enum class EvolvedPress {
    /** Do the element's act. */
    Act,

    /** The element cannot act yet: report the refusal (and, where there is one, escort to the gate). */
    Refuse,

    /** The element is working, finished or removed: the press does nothing. */
    Ignore,
}

/** [ConveyState.acceptsAct] states act; [ConveyState.Blocked] refuses; everything else is ignored. */
internal fun evolvedPress(state: ConveyState): EvolvedPress = when {
    state.acceptsAct -> EvolvedPress.Act
    state == ConveyState.Blocked -> EvolvedPress.Refuse
    else -> EvolvedPress.Ignore
}

/**
 * The words [labels] holds for [state], for the states whose label is a reason or an outcome:
 * [ConveyState.Blocked], [ConveyState.Refused] (falling back to the blocked label), [ConveyState.Yielding],
 * [ConveyState.Settled] and [ConveyState.Residue]. Null for the rest, and when there is no label.
 * Unlike [ConveyLabels.forState] it never falls back to the rest label: a reason is either the
 * real reason or absent.
 */
internal fun evolvedStateLabel(state: ConveyState, labels: ConveyLabels): String? = when (state) {
    ConveyState.Blocked -> labels.blocked
    ConveyState.Refused -> labels.refused ?: labels.blocked
    ConveyState.Yielding -> labels.yielding
    ConveyState.Settled -> labels.settled
    ConveyState.Residue -> labels.residue
    ConveyState.Rest, ConveyState.Pressed, ConveyState.Focused, ConveyState.Selected -> null
}

/** [base] followed by the state's reason (see [evolvedStateLabel]) when it has one: `"ready, Add a recipient first"`. */
internal fun describeEvolvedState(base: String, state: ConveyState, labels: ConveyLabels): String {
    val reason = evolvedStateLabel(state, labels) ?: return base
    return if (base.isEmpty()) reason else "$base, $reason"
}

/**
 * The colour for an emphasis role. A colour the caller passed explicitly always wins. Left at its
 * [legacy] default it stays [legacy] (so an element looks exactly as it did before styles existed)
 * unless [style]'s tone is a hue, or [forceTone] says the element is in a state that is spec'd to
 * wear the tone (an explicit [ConveyState.Selected]).
 */
internal fun resolveToneColor(
    explicit: Color,
    legacy: Color,
    style: ConveyStyle,
    forceTone: Boolean = false,
    pick: (ConveyTone) -> Color,
): Color = when {
    explicit != legacy -> explicit
    forceTone || style.tone is ConveyTone.Accent -> pick(style.tone)
    else -> legacy
}

/**
 * The shape for a surface. An explicit shape wins; left at its [legacy] default it stays [legacy]
 * unless [style] picks a corner family other than the default [ConveyShapeSet.Pill], in which case
 * [pick] takes the family's control or surface shape.
 */
internal fun resolveShape(
    explicit: androidx.compose.ui.graphics.Shape,
    legacy: androidx.compose.ui.graphics.Shape,
    style: ConveyStyle,
    pick: (ConveyShapeSet) -> androidx.compose.ui.graphics.Shape,
): androidx.compose.ui.graphics.Shape = when {
    explicit != legacy -> explicit
    style.shape == ConveyShapeSet.Pill -> legacy
    else -> pick(style.shape)
}

/**
 * The height a control should draw at: [explicit] if given, otherwise the density's control height
 * when the density is not the default [ConveyDensity.Comfortable] (the default keeps the element's
 * own natural height, null), never below [floor] so the 48 dp touch target holds.
 */
internal fun evolvedControlHeight(
    style: ConveyStyle,
    explicit: Dp?,
    floor: Dp = ConveySize.Component.MinTouchTarget,
): Dp? = when {
    explicit != null -> explicit
    style.density == ConveyDensity.Comfortable -> null
    else -> style.density.controlHeight.coerceAtLeast(floor)
}

/**
 * Draws a fill sweeping across the element while [active]: the in-place "working" look. The sweep
 * follows [ConveyMotionPolicy] as [conveyYield] does (capped by [ConveyGrammar.yieldMaxMotion], so
 * a snap `yield` rests): it loops under Full, plays one pass under Economy and none under Rest,
 * then rests full-width at half strength, the same steady "working" tint, until [active] ends.
 */
internal fun Modifier.evolvedYieldFill(
    active: Boolean,
    color: Color,
    grammar: ConveyGrammar,
): Modifier = composed {
    val fraction = remember { Animatable(0f) }
    var resting by remember { mutableStateOf(false) }
    val policy = rememberConveyMotionPolicy().atMost(grammar.yieldMaxMotion())
    LaunchedEffect(active, grammar, policy) {
        resting = false
        if (!active) {
            fraction.snapTo(0f)
            return@LaunchedEffect
        }
        val spec = grammar["yield"]
        val passes = yieldLoopPasses(policy)
        // Under Rest the cap above already holds for a snap `yield`, so a pass never spins
        // without suspending.
        fraction.snapTo(0f)
        var done = 0
        while (passes == null || done < passes) {
            fraction.animateTo(1f, spec)
            fraction.animateTo(0f, spec)
            done++
        }
        fraction.snapTo(1f)
        resting = true
    }
    drawBehind {
        if (fraction.value > 0f) {
            val fill = if (resting) color.copy(alpha = color.alpha * YIELD_REST_STRENGTH) else color
            drawYieldFill(fill, fraction.value)
        }
    }
}

/**
 * Scales this element's laid-out size by [openFraction] (1 = natural, 0 = gone) along one axis,
 * clipping and fading it as it goes. The residue collapse of a chip, card or row.
 */
internal fun Modifier.evolvedCollapse(openFraction: Float, horizontal: Boolean): Modifier = this
    .graphicsLayer { alpha = openFraction.coerceIn(0f, 1f) }
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val f = openFraction.coerceIn(0f, 1f)
        val w = if (horizontal) (placeable.width * f).roundToInt() else placeable.width
        val h = if (horizontal) placeable.height else (placeable.height * f).roundToInt()
        layout(w, h) { placeable.placeRelative(0, 0) }
    }
    .clipToBounds()

/** Small drawn marks used by the evolved elements. They carry no text, so they publish no semantics. */
internal enum class EvolvedGlyphKind { Check, Lock }

@Composable
internal fun EvolvedGlyph(
    kind: EvolvedGlyphKind,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = ConveySize.Component.IconSmall + 2.dp,
    openFraction: Float = 1f,
) {
    Box(
        modifier = modifier
            .height(size)
            .width(size * openFraction.coerceIn(0f, 1f))
            .clipToBounds(),
    ) {
        Canvas(Modifier.size(size)) {
            val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = this.size.width
            val h = this.size.height
            when (kind) {
                EvolvedGlyphKind.Check -> {
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(0.21f * w, 0.52f * h)
                        lineTo(0.42f * w, 0.72f * h)
                        lineTo(0.79f * w, 0.30f * h)
                    }
                    drawPath(path, color, style = stroke)
                }
                EvolvedGlyphKind.Lock -> {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(0.2f * w, 0.46f * h),
                        size = Size(0.6f * w, 0.4f * h),
                        cornerRadius = CornerRadius(0.08f * w),
                    )
                    drawArc(
                        color = color,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(0.32f * w, 0.14f * h),
                        size = Size(0.36f * w, 0.4f * h),
                        style = stroke,
                    )
                }
            }
        }
    }
}
