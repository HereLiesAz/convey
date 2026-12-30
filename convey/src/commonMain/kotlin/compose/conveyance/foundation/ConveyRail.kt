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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyPress
import compose.conveyance.tokens.ConveySize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * One step of a [ConveyRail].
 *
 * @property label The step's name. The current step unfolds it; the others show only their number.
 * @property gate What must be true before this step can be reached. While [ConveyGate.isSatisfied]
 *   is false the step is blocked: it leans toward its gate, and pressing it (or a later step) refuses
 *   and escorts to the gate's registered location (see [conveyGateLocation]). Null means never blocked.
 * @property blockedLabel Why the step is blocked, in words. Spoken and used as the reason; falls back to
 *   the rail's `labels.blocked`.
 */
@Immutable
class ConveyRailStep(
    val label: String,
    val gate: ConveyGate? = null,
    val blockedLabel: String? = null,
)

/**
 * A rail of numbered steps for a flow: where you are, what is done and what is still ahead. It
 * replaces the stepper that only fills a bar and the wizard header that greys out steps you cannot
 * reach yet.
 *
 * - The **current** step is the chosen one: it takes the tone and *unfolds its name* (`navigate`).
 *   When the rail is handed [ConveyState.Yielding] the work is happening at that step: the current
 *   node compresses and a bar fills along its bottom edge (`yield`, no spinner).
 * - **Completed** steps invert to a tick and are [ConveyState.Settled]: each gives one overshoot
 *   (`confirm`) as it completes. The line between two steps fills with the tone as the earlier one
 *   completes (`morph`). A rail that is first composed with steps already done will give those the
 *   same one overshoot as it appears.
 * - A **blocked** later step (one whose [ConveyRailStep.gate] is unmet) is never greyed out: it
 *   leans toward its gate (`morph`). Pressing it, or any step beyond it, refuses (a shake, `refuse`)
 *   and escorts to the first gate in the way through [ConveyEscortRegistry.escortTo].
 *
 * The rail shows progress; the caller owns it. [current] is handed in, and a press on a reachable
 * step is reported through [onStepSelected] for the caller to act on, so the rail never advances
 * itself. The one thing it does own is the short refusal shake of the node that was pressed while
 * blocked, as [ConveyEscorted] owns its own shake.
 *
 * ```kotlin
 * val recipient = remember { ConveyGate("recipient") { to.isNotBlank() } }
 * var step by remember { mutableIntStateOf(1) }
 *
 * ConveyRail(
 *     steps = listOf(
 *         ConveyRailStep("Draft"),
 *         ConveyRailStep("Review"),
 *         ConveyRailStep("Send", gate = recipient, blockedLabel = "Needs a recipient"),
 *         ConveyRailStep("Done"),
 *     ),
 *     current = step,
 *     onStepSelected = { step = it },
 * )
 * ```
 *
 * The decisions (which state each node is in, which step blocks a press, what is spoken) are pure
 * functions with unit tests (`railNodeState`, `railFirstBlocker`, `railPressDecision`,
 * `railNodeDescription`).
 *
 * **Accessibility.** The rail is a polite live region whose `stateDescription` reads "Step 2 of 4:
 * Review" and which exposes `progressBarRangeInfo`, so a step change is announced. Each node is
 * described as "Step 3 of 4, Send, upcoming. Blocked: Needs a recipient". With [onStepSelected] the
 * nodes are [Role.Button]s at least 48 dp tall and wide that answer Enter and Space; without it they
 * are not interactive and publish only that description.
 *
 * **Verification.** Compiled for desktop and the pure logic is unit-tested. Layout, motion and the
 * semantics have not been checked visually or with assistive technology. The rail does not scroll:
 * many steps with long names in a narrow width will squeeze the lines between them.
 *
 * @param steps The steps in order. Must not be empty.
 * @param current Index of the current step. Held to the valid range.
 * @param modifier Applied to the rail row, which fills the available width.
 * @param state Rest, or [ConveyState.Yielding] (work in progress at the current step),
 *   [ConveyState.Refused] (the current step's work failed: it shakes) or [ConveyState.Blocked] (the
 *   current step cannot proceed: it leans).
 * @param labels Words per state: `blocked` is the default reason for a blocked step, `yielding` is
 *   spoken with the current step while it works.
 * @param style Tone (current node, filling line, yield bar), shape of the nodes and density (node height).
 * @param grammar Motion vocabulary: `navigate` (unfold), `morph` (colours, line fill, lean), `confirm`
 *   (overshoot), `refuse` (shake), `yield` (bar).
 * @param onStepSelected If set, the nodes are pressable and this is called with the index of a reachable
 *   step that is not the current one. Not called for a blocked step.
 * @param registry Where a blocked step's gate is looked up to escort to.
 */
@Composable
fun ConveyRail(
    steps: List<ConveyRailStep>,
    current: Int,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    onStepSelected: ((Int) -> Unit)? = null,
    registry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
) {
    require(steps.isNotEmpty()) { "ConveyRail: steps must not be empty." }

    val count = steps.size
    val currentIndex = railClampCurrent(current, count)
    val blocked = steps.map { it.gate != null && !it.gate.isSatisfied() }
    val scope = rememberCoroutineScope()
    var refusedIndex by remember { mutableStateOf<Int?>(null) }
    val refuseMillis = grammar.refuseMillis()
    // The step that stood in the way of the last press: why is said until it clears or a step opens.
    var told by remember { mutableStateOf<Int?>(null) }
    val drawnReason = conveyInPlaceReason(state, labels)
        ?: told?.takeIf { blocked.getOrNull(it) == true }?.let { railBlockedReason(steps[it], labels) }

    val onPress = { index: Int ->
        when (val decision = railPressDecision(index, currentIndex, blocked)) {
            RailPress.Select -> {
                told = null
                onStepSelected?.invoke(index)
            }
            is RailPress.Refuse -> {
                told = decision.blocker
                steps[decision.blocker].gate?.let { gate -> scope.launch { registry.escortTo(gate.identity) } }
                scope.launch {
                    refusedIndex = index
                    delay(refuseMillis)
                    refusedIndex = null
                }
                Unit
            }
            RailPress.Ignore -> Unit
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Progress, ConveyJob.Report, ConveyJob.Navigate),
                derived = setOf(ConveyJob.Locate),
                ambient = false,
            )
            .semantics {
                stateDescription = railSummary(currentIndex, steps.map { it.label })
                liveRegion = LiveRegionMode.Polite
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = currentIndex.toFloat(),
                    range = 0f..(count - 1).toFloat(),
                    steps = (count - 2).coerceAtLeast(0),
                )
            },
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            steps.forEachIndexed { index, step ->
                val role = railNodeRole(index, currentIndex)
                val nodeState = railNodeState(index, currentIndex, blocked[index], state, refusedIndex)
                val reason = if (index > currentIndex && blocked[index]) railBlockedReason(step, labels) else null
                RailNode(
                    index = index,
                    label = step.label,
                    role = role,
                    state = nodeState,
                    description = railNodeDescription(
                        index = index,
                        count = count,
                        label = step.label,
                        role = role,
                        state = nodeState,
                        blocked = index > currentIndex && blocked[index],
                        reason = reason,
                        yielding = labels.yielding,
                    ),
                    interactive = onStepSelected != null,
                    style = style,
                    grammar = grammar,
                    onPress = { onPress(index) },
                )
                if (index < steps.lastIndex) {
                    RailSegment(
                        filled = railSegmentFilled(index, currentIndex),
                        accent = style.tone.accent,
                        grammar = grammar,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        ConveyInputMessage(text = drawnReason, grammar = grammar, style = style)
    }
}

// -- Pure logic ---------------------------------------------------------------------------------

/** Where a step is relative to the current one. */
internal enum class RailRole { Done, Current, Upcoming }

internal fun railNodeRole(index: Int, current: Int): RailRole = when {
    index < current -> RailRole.Done
    index == current -> RailRole.Current
    else -> RailRole.Upcoming
}

/** [current] held to `0 until count`. */
internal fun railClampCurrent(current: Int, count: Int): Int {
    require(count > 0) { "count must be positive, was $count." }
    return current.coerceIn(0, count - 1)
}

/** Whether the line after step [index] is filled: it is once that step is done. */
internal fun railSegmentFilled(index: Int, current: Int): Boolean = index < current

/**
 * The state a node is rendered in. A node refused by a press ([refusedIndex]) shakes. Done nodes are
 * [ConveyState.Settled]. The current node is [ConveyState.Selected], or takes the rail's own
 * [railState] when that is Yielding, Refused or Blocked. A later node that is [blocked] leans.
 */
internal fun railNodeState(
    index: Int,
    current: Int,
    blocked: Boolean,
    railState: ConveyState,
    refusedIndex: Int?,
): ConveyState = when {
    refusedIndex == index -> ConveyState.Refused
    index < current -> ConveyState.Settled
    index == current -> when (railState) {
        ConveyState.Yielding, ConveyState.Refused, ConveyState.Blocked -> railState
        else -> ConveyState.Selected
    }
    blocked -> ConveyState.Blocked
    else -> ConveyState.Rest
}

/**
 * The first blocked step standing between [current] and [index] (inclusive of [index]), or null if the
 * way is clear. [blocked] has one entry per step.
 */
internal fun railFirstBlocker(blocked: List<Boolean>, current: Int, index: Int): Int? {
    if (index <= current) return null
    for (i in (current + 1)..minOf(index, blocked.lastIndex)) {
        if (blocked[i]) return i
    }
    return null
}

/** What pressing a node amounts to. */
internal sealed interface RailPress {
    /** The step is reachable: report it. */
    data object Select : RailPress

    /** A gate is in the way at step [blocker]: refuse and escort there. */
    data class Refuse(val blocker: Int) : RailPress

    /** Nothing to do: it is the current step. */
    data object Ignore : RailPress
}

internal fun railPressDecision(index: Int, current: Int, blocked: List<Boolean>): RailPress {
    if (index == current) return RailPress.Ignore
    val blocker = railFirstBlocker(blocked, current, index)
    return if (blocker != null) RailPress.Refuse(blocker) else RailPress.Select
}

/** Why a step is blocked: its own words, else the rail's `blocked` label. Null if neither was given. */
internal fun railBlockedReason(step: ConveyRailStep, labels: ConveyLabels): String? =
    (step.blockedLabel ?: labels.blocked)?.takeIf { it.isNotBlank() }

/** What the rail as a whole announces: "Step 2 of 4: Review". */
internal fun railSummary(current: Int, labels: List<String>): String {
    val index = railClampCurrent(current, labels.size)
    return "Step ${index + 1} of ${labels.size}: ${labels[index]}"
}

/** What one node says: its place, its name, where it stands, and why it is blocked or what it is doing. */
internal fun railNodeDescription(
    index: Int,
    count: Int,
    label: String,
    role: RailRole,
    state: ConveyState,
    blocked: Boolean,
    reason: String?,
    yielding: String?,
): String = buildString {
    append("Step ${index + 1} of $count, $label, ")
    append(
        when (role) {
            RailRole.Done -> "done"
            RailRole.Current -> "current"
            RailRole.Upcoming -> "upcoming"
        },
    )
    if (blocked) {
        append(". Blocked")
        if (reason != null) append(": $reason")
    }
    if (role == RailRole.Current && state == ConveyState.Yielding && !yielding.isNullOrBlank()) {
        append(". $yielding")
    }
}

// -- Pieces -------------------------------------------------------------------------------------

@Composable
private fun RailNode(
    index: Int,
    label: String,
    role: RailRole,
    state: ConveyState,
    description: String,
    interactive: Boolean,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onPress: () -> Unit,
) {
    val palette = style.palette
    val shape = style.shape.control
    val height = style.density.controlHeight
    val tone = style.tone

    val containerTarget = when (role) {
        RailRole.Current -> tone.accent
        RailRole.Done -> palette.onSurface
        RailRole.Upcoming -> palette.surfaceContainerHigh
    }
    val contentTarget = when (role) {
        RailRole.Current -> tone.onAccent
        RailRole.Done -> palette.surface
        RailRole.Upcoming -> palette.onSurface
    }
    val morph = grammar["morph"].toColorSpec()
    val container by animateColorAsState(containerTarget, morph, label = "ConveyRail.container")
    val content by animateColorAsState(contentTarget, morph, label = "ConveyRail.content")
    val unfold by animateFloatAsState(
        targetValue = if (role == RailRole.Current) 1f else 0f,
        animationSpec = grammar["navigate"],
        label = "ConveyRail.unfold",
    )
    val yieldFraction = rememberStepperYieldFraction(state == ConveyState.Yielding, grammar)

    val interaction = if (interactive) {
        Modifier
            .notATabStop().conveyPress(grammar = grammar, onClick = onPress)
            .railActivateOnKey(onPress)
            .conveyFocusRing(shape, palette.onSurface, grammar)
            .focusable()
            .clearAndSetSemantics {
                this.role = Role.Button
                contentDescription = label
                stateDescription = description
                onClick(label = label) {
                    onPress()
                    true
                }
            }
            .defaultMinSize(minWidth = ConveySize.Component.MinTouchTarget, minHeight = ConveySize.Component.MinTouchTarget)
    } else {
        Modifier.clearAndSetSemantics {
            contentDescription = label
            stateDescription = description
        }
    }

    Box(
        modifier = Modifier
            .conveyStateMotion(state, lean = 6.dp, yieldFill = Color.Transparent, grammar = grammar)
            .then(interaction),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(height)
                .defaultMinSize(minWidth = height)
                .clip(shape)
                .background(container)
                .drawWithContent {
                    drawContent()
                    val fraction = yieldFraction.value.coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        val barHeight = 4.dp.toPx()
                        drawYieldFill(content, fraction, top = size.height - barHeight, height = barHeight)
                    }
                }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = if (role == RailRole.Done) "✓" else (index + 1).toString(),
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold),
                    color = content,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Text(
                text = label,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.06.em),
                color = content,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.railUnfold(unfold, 8.dp),
            )
        }
    }
}

@Composable
private fun RailSegment(
    filled: Boolean,
    accent: Color,
    grammar: ConveyGrammar,
    modifier: Modifier = Modifier,
) {
    val palette = LocalConveyStyle.current.palette
    val fraction by animateFloatAsState(
        targetValue = if (filled) 1f else 0f,
        animationSpec = grammar["morph"],
        label = "ConveyRail.segment",
    )
    Box(
        modifier = modifier
            .widthIn(min = 8.dp)
            .padding(horizontal = 6.dp)
            .height(4.dp)
            .clip(LocalConveyStyle.current.shape.control)
            .background(palette.surfaceContainerHigh),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(4.dp)
                .background(accent),
        )
    }
}

/** Enter, NumPadEnter and Space activate on key-up. */
private fun Modifier.railActivateOnKey(onActivate: () -> Unit): Modifier = onKeyEvent { event ->
    val activates = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
    if (activates) {
        if (event.type == KeyEventType.KeyUp) onActivate()
        true
    } else {
        false
    }
}

/**
 * Takes up [t] of its natural width, after a [gap] that grows with it, and fades in with it. [t] may
 * overshoot above 1 (a spring); width follows it, but the fade is held to 0..1.
 */
private fun Modifier.railUnfold(t: Float, gap: Dp): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0))
        val progress = t.coerceAtLeast(0f)
        val gapPx = gap.roundToPx()
        val width = ((placeable.width + gapPx) * progress).roundToInt()
        layout(width, placeable.height) { placeable.placeRelative((gapPx * progress).roundToInt(), 0) }
    }
    .clipToBounds()
    .graphicsLayer { alpha = t.coerceIn(0f, 1f) }

private fun AnimationSpec<Float>.toColorSpec(): AnimationSpec<Color> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec<Float> -> snap()
    else -> spring()
}
