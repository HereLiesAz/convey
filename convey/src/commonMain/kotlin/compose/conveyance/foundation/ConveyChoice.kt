package compose.conveyance.foundation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveySize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.unit.lerp as lerpDp

/** Whether a [ConveyChoice] picks one option or any number. */
enum class ConveyChoiceMode {
    /** Exactly one option is selected. The mark is round. */
    One,

    /** Any number of options may be selected. The mark is square. */
    Many,
}

/**
 * One option in a [ConveyChoice].
 *
 * @property key Stable identity. [ConveyChoice]'s selection is a set of keys.
 * @property label What the option says.
 * @property blockedReason If non-null, the option cannot be chosen yet, and this is why. It is
 *   shown on the row, and a press on the row refuses instead of choosing.
 * @property gate If set, the option is also blocked while [ConveyGate.isSatisfied] is false (the
 *   reason is then `blockedReason`, or the group's `labels.blocked` if that is null), and a press
 *   on it escorts to where the gate lives.
 */
@Immutable
data class ConveyChoiceOption(
    val key: String,
    val label: String,
    val blockedReason: String? = null,
    val gate: ConveyGate? = null,
)

// ── Pure logic (internal, unit-tested in commonTest) ─────────────────────────

/** Whether [option] cannot be chosen: it names a reason, its gate is unsatisfied, or the whole group is [ConveyState.Blocked]. */
internal fun conveyChoiceOptionBlocked(option: ConveyChoiceOption, groupState: ConveyState): Boolean =
    groupState == ConveyState.Blocked ||
        option.blockedReason != null ||
        option.gate?.isSatisfied?.invoke() == false

/**
 * The reason a blocked [option] says: its own `blockedReason`, else the group's `labels.blocked`,
 * else nothing. Null when the option is not blocked or has no words to say.
 */
internal fun conveyChoiceOptionReason(
    option: ConveyChoiceOption,
    groupState: ConveyState,
    labels: ConveyLabels,
): String? {
    if (!conveyChoiceOptionBlocked(option, groupState)) return null
    val text = option.blockedReason ?: labels.blocked
    return text?.takeUnless { it.isBlank() }
}

/** What pressing a row does. */
internal sealed interface ConveyChoiceTap {
    /** Choose: report this selection. */
    data class Select(val selection: Set<String>) : ConveyChoiceTap

    /** The option is blocked: refuse, and escort to its gate if it has one. */
    data object Refuse : ConveyChoiceTap

    /** Nothing changes. */
    data object Ignore : ConveyChoiceTap
}

/**
 * What a press on [option] does. A [ConveyState.Yielding] group takes no choices; a blocked
 * option refuses; otherwise [ConveyChoiceMode.One] selects it (pressing the only selected option
 * again changes nothing) and [ConveyChoiceMode.Many] toggles it.
 */
internal fun conveyChoiceTap(
    selected: Set<String>,
    option: ConveyChoiceOption,
    mode: ConveyChoiceMode,
    blocked: Boolean,
    groupState: ConveyState,
): ConveyChoiceTap = when {
    groupState == ConveyState.Yielding -> ConveyChoiceTap.Ignore
    blocked -> ConveyChoiceTap.Refuse
    mode == ConveyChoiceMode.One ->
        if (selected.size == 1 && option.key in selected) {
            ConveyChoiceTap.Ignore
        } else {
            ConveyChoiceTap.Select(setOf(option.key))
        }
    option.key in selected -> ConveyChoiceTap.Select(selected - option.key)
    else -> ConveyChoiceTap.Select(selected + option.key)
}

/**
 * The selection a group draws: in [ConveyChoiceMode.One], at most one key, the first in
 * [options] order that is selected (the caller may have switched modes with several selected);
 * in [ConveyChoiceMode.Many], [selected] unchanged.
 */
internal fun conveyChoiceCoerceSelection(
    selected: Set<String>,
    mode: ConveyChoiceMode,
    options: List<ConveyChoiceOption>,
): Set<String> = when (mode) {
    ConveyChoiceMode.Many -> selected
    ConveyChoiceMode.One -> options.firstOrNull { it.key in selected }?.let { setOf(it.key) } ?: emptySet()
}

/**
 * The state a row's motion plays: refused (just pressed while blocked) shakes, blocked leans
 * toward its gate, held squeezes, anything else is still. Selection has no engine motion; the
 * mark morphs instead.
 */
internal fun conveyChoiceRowMotion(blocked: Boolean, refused: Boolean, pressed: Boolean): ConveyState = when {
    refused -> ConveyState.Refused
    blocked -> ConveyState.Blocked
    pressed -> ConveyState.Pressed
    else -> ConveyState.Rest
}

// ── The element ──────────────────────────────────────────────────────────────

/**
 * A group of options to choose from, one-of or many-of. It replaces the greyed-out radio button
 * and the checkbox with a tooltip that says "upgrade to unlock":
 *
 * - The mark itself changes shape: round for [ConveyChoiceMode.One], square for
 *   [ConveyChoiceMode.Many], and morphs between them when [mode] changes (`morph`).
 * - Selected is a morph, not a second highlight: the row's fill and the mark's fill move to the
 *   tone, and a check (many) or a dot (one) appears in the mark.
 * - A blocked option is never greyed out. It leans toward its gate (`morph`), shows a lock in its
 *   mark, and carries its reason on the row ([ConveyChoiceOption.blockedReason]). Pressing it
 *   shakes the row once (`refuse`), reports [onBlockedPress], and escorts to the option's gate if
 *   it has one (see [ConveyEscort]). The row shakes on its own for that press, then rests; this
 *   is the one transient the element plays itself.
 * - The group's own [state] works on the whole group: [ConveyState.Blocked] blocks every option
 *   (each says its own reason, or `labels.blocked`), [ConveyState.Yielding] takes no choices while
 *   the group works in place, and [ConveyState.Refused] shakes the group and says
 *   `labels.refused` under it (for example "Pick at least one").
 *
 * The group renders the selection and the state it is handed; it does not own them.
 *
 * ```kotlin
 * var formats by remember { mutableStateOf(setOf("print")) }
 * ConveyChoice(
 *     options = listOf(
 *         ConveyChoiceOption("print", "Print"),
 *         ConveyChoiceOption("poster", "Poster"),
 *         ConveyChoiceOption("sticker", "Sticker", blockedReason = "Needs Pro"),
 *     ),
 *     selected = formats,
 *     onSelectionChange = { formats = it },
 *     label = "Formats",
 *     mode = ConveyChoiceMode.Many,
 * )
 * ```
 *
 * **Accessibility.** The group is a selectable group named by [label]. Each row is one focusable,
 * clickable node: a [Role.Checkbox] with a toggle state in [ConveyChoiceMode.Many], a
 * [Role.RadioButton] with `selected` in [ConveyChoiceMode.One]. Enter and Space activate it. A
 * blocked row is never disabled; its `stateDescription` is the reason (or "locked" with none). The
 * group's in-place message is a polite live region. Rows are at least 48 dp tall.
 *
 * **Verification.** Which options are blocked, what a press does, what selection is drawn, and
 * the words said are internal functions with unit tests. Composition and motion were checked by
 * desktop compile only; there has been no visual check.
 *
 * @param options The options, in order.
 * @param selected The keys of the selected options. In [ConveyChoiceMode.One] only the first
 *   selected option (in [options] order) is drawn as selected.
 * @param onSelectionChange Called with the new set of selected keys when a press changes it.
 * @param label The accessible name of the group, e.g. "Formats". Required.
 * @param modifier Applied to the whole group.
 * @param state The state of the group; see above. Pressed, Focused, Selected, Settled and
 *   Residue are not meaningful for a group and draw as Rest (Settled plays the engine overshoot).
 * @param labels The words per state. `blocked` is the fallback reason for a blocked option and the
 *   group message while Blocked; `refused` is the group message while Refused.
 * @param style Tone (the selected fill and mark), shape (`shape.control` rounds the rows) and
 *   density (rows are at least the control height, never under 48 dp).
 * @param grammar Motion vocabulary. Defaults to the ambient, already speed-scaled grammar.
 * @param mode One-of or many-of.
 * @param escortRegistry Where option gates are resolved. Defaults to the ambient registry.
 * @param onBlockedPress Called when a blocked option is pressed, with that option. Use it for
 *   anything beyond the shake and the escort, such as opening your upgrade path.
 */
@Composable
fun ConveyChoice(
    options: List<ConveyChoiceOption>,
    selected: Set<String>,
    onSelectionChange: (Set<String>) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    mode: ConveyChoiceMode = ConveyChoiceMode.Many,
    escortRegistry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
    onBlockedPress: (ConveyChoiceOption) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var refusedKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refusedKey, grammar) {
        if (refusedKey != null) {
            delay(grammar.refuseMillis())
            refusedKey = null
        }
    }

    val drawn = conveyChoiceCoerceSelection(selected, mode, options)
    val groupMotion = when (state) {
        ConveyState.Yielding, ConveyState.Settled, ConveyState.Refused -> state
        else -> ConveyState.Rest
    }

    Column(
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Group, ConveyJob.Report, ConveyJob.Warn),
                derived = setOf(ConveyJob.Invite),
                ambient = false,
            )
            .conveyStateMotion(
                state = groupMotion,
                yieldFill = style.tone.accent.copy(alpha = 0.18f),
                grammar = grammar,
            )
            .selectableGroup()
            .semantics { contentDescription = label },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (option in options) {
            val blocked = conveyChoiceOptionBlocked(option, state)
            ConveyChoiceRow(
                option = option,
                selected = option.key in drawn,
                blocked = blocked,
                reason = conveyChoiceOptionReason(option, state, labels),
                refused = refusedKey == option.key,
                mode = mode,
                style = style,
                grammar = grammar,
                onPress = {
                    when (val tap = conveyChoiceTap(drawn, option, mode, blocked, state)) {
                        is ConveyChoiceTap.Select -> onSelectionChange(tap.selection)
                        ConveyChoiceTap.Refuse -> {
                            refusedKey = option.key
                            onBlockedPress(option)
                            option.gate?.let { g -> scope.launch { escortRegistry.escortTo(g.identity) } }
                        }
                        ConveyChoiceTap.Ignore -> Unit
                    }
                },
            )
        }
        ConveyInputMessage(text = conveyInPlaceReason(state, labels), grammar = grammar)
    }
}

@Composable
private fun ConveyChoiceRow(
    option: ConveyChoiceOption,
    selected: Boolean,
    blocked: Boolean,
    reason: String?,
    refused: Boolean,
    mode: ConveyChoiceMode,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onPress: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val accent = style.tone.accent
    val onAccent = style.tone.onAccent
    val shape = style.shape.control

    // A blocked row reads as blocked even if it is still in the selection.
    val chosen = selected && !blocked
    val fill by animateFloatAsState(if (chosen) 1f else 0f, grammar["morph"], label = "ConveyChoice.fill")
    val round by animateFloatAsState(if (mode == ConveyChoiceMode.One) 1f else 0f, grammar["morph"], label = "ConveyChoice.shape")
    val check by animateFloatAsState(if (chosen && mode == ConveyChoiceMode.Many) 1f else 0f, grammar["morph"], label = "ConveyChoice.check")
    val dot by animateFloatAsState(if (chosen && mode == ConveyChoiceMode.One) 1f else 0f, grammar["morph"], label = "ConveyChoice.dot")
    val lock by animateFloatAsState(if (blocked) 1f else 0f, grammar["morph"], label = "ConveyChoice.lock")

    val fillT = fill.coerceIn(0f, 1f)
    val rowColor = lerpColor(
        ConveyColor.SurfaceContainerHigh,
        lerpColor(ConveyColor.SurfaceContainerHigh, accent, 0.3f),
        fillT,
    )
    val markColor = lerpColor(ConveyColor.Surface, accent, fillT)
    val markShape = RoundedCornerShape(lerpDp(8.dp, 14.dp, round.coerceIn(0f, 1f)))
    val lockColor = ConveyColor.OnSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 340.dp)
            .conveyStateMotion(
                state = conveyChoiceRowMotion(blocked, refused, pressed),
                lean = 8.dp,
                grammar = grammar,
            )
            .clip(shape)
            .background(rowColor)
            .conveyFocusRing(shape = shape, color = ConveyColor.OnSurface, grammar = grammar)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = if (mode == ConveyChoiceMode.One) Role.RadioButton else Role.Checkbox,
                onClick = onPress,
            )
            .semantics {
                if (mode == ConveyChoiceMode.One) {
                    this.selected = selected
                } else {
                    toggleableState = if (selected) ToggleableState.On else ToggleableState.Off
                }
                if (blocked) stateDescription = reason ?: "locked"
            }
            .heightIn(min = style.density.controlHeight.coerceAtLeast(ConveySize.Component.MinTouchTarget))
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(markShape)
                .background(markColor),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(18.dp)) {
                val unit = size.width / 24f
                val stroke = Stroke(width = 3f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val checkT = check.coerceIn(0f, 1f)
                if (checkT > 0f) {
                    scale(0.5f + 0.5f * checkT) {
                        val path = Path().apply {
                            moveTo(5f * unit, 12f * unit)
                            lineTo(10f * unit, 17f * unit)
                            lineTo(19f * unit, 7f * unit)
                        }
                        drawPath(path, onAccent.copy(alpha = checkT), style = stroke)
                    }
                }
                val dotT = dot.coerceIn(0f, 1f)
                if (dotT > 0f) {
                    scale(0.5f + 0.5f * dotT) {
                        drawCircle(onAccent.copy(alpha = dotT), radius = 5.dp.toPx())
                    }
                }
                val lockT = lock.coerceIn(0f, 1f)
                if (lockT > 0f) {
                    scale(0.5f + 0.5f * lockT) {
                        val c = lockColor.copy(alpha = lockT)
                        drawRoundRect(
                            color = c,
                            topLeft = Offset(5f * unit, 11f * unit),
                            size = Size(14f * unit, 9f * unit),
                            cornerRadius = CornerRadius(2f * unit),
                            style = stroke,
                        )
                        val shackle = Path().apply {
                            moveTo(8f * unit, 11f * unit)
                            lineTo(8f * unit, 8f * unit)
                            arcTo(Rect(8f * unit, 4f * unit, 16f * unit, 12f * unit), 180f, 180f, false)
                            lineTo(16f * unit, 11f * unit)
                        }
                        drawPath(shackle, c, style = stroke)
                    }
                }
            }
        }
        Text(
            text = option.label,
            color = ConveyColor.OnSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.6.sp,
        )
        if (blocked && reason != null) {
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = reason.uppercase(),
                color = ConveyColor.OnSurfaceVariant,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.5.sp,
            )
        }
    }
}
