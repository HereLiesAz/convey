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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveySize
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * A status message that lives inside the thing it is about. This replaces the toast and the
 * snackbar: nothing floats over the surface, nothing steals the bottom of the screen and leaves,
 * and nothing demands a dismiss. The notice occupies a slot in the layout, so the content around
 * it makes room (the `reveal` meaning) and takes the room back when it closes (`dismiss`).
 *
 * It renders the [ConveyState] it is handed; the caller (usually through
 * [ConveyStateController]) owns the state, because only the caller's work knows what happened:
 *
 * | State | Looks like | Words |
 * |---|---|---|
 * | [ConveyState.Rest] (also Pressed, Focused, Selected) | Closed: the slot is collapsed. With [onReopen], a dot stays behind. | none |
 * | [ConveyState.Blocked] | An unresolved message with its [onAction]. After [escalateAfterMillis] unattended it escalates: the fill morphs to the error container and [escalatedLabel] replaces the words. | [ConveyLabels.blocked] |
 * | [ConveyState.Yielding] | The message works in place: it compresses and fills. No spinner. | [ConveyLabels.yielding] |
 * | [ConveyState.Settled] | Done. The fill morphs to the tone and the notice overshoots once. | [ConveyLabels.settled] |
 * | [ConveyState.Refused] | It failed. The fill morphs to the error container, the notice shakes once and says why. | [ConveyLabels.refused] |
 * | [ConveyState.Residue] | Something was removed. A flat, recoverable trace with [onUndo] in it. | [ConveyLabels.residue] |
 *
 * Resolving is a state change back to [ConveyState.Rest]: the slot closes and, when [onReopen] is
 * given, collapses to a dot ([dotLabel] is its count or marker) so the notice can be reopened.
 *
 * ```kotlin
 * val status = rememberConveyStateController()
 * val scope = rememberCoroutineScope()
 *
 * Column {
 *     Text("Backup")
 *     ConveyNotice(
 *         state = status.state,
 *         labels = ConveyLabels(
 *             blocked = "Backup is off. Turn it on to keep your files.",
 *             yielding = "Turning backup on",
 *             settled = "Backup is on",
 *             refused = "Backup could not start. Check your connection.",
 *         ),
 *         actionLabel = "Fix",
 *         onAction = { scope.launch { status.yieldWhile(failedTo = ConveyState.Blocked) { enableBackup() } } },
 *         escalateAfterMillis = 10_000,
 *         escalatedLabel = "Backup has been off for days. Turn it on.",
 *         dotLabel = "1",
 *         onReopen = { status.set(ConveyState.Blocked) },
 *     )
 *     Text("Last sync Tuesday, 11:42")
 * }
 * ```
 *
 * **Accessibility.** While open, the message is one merged node and a live region: polite, or
 * assertive when it is [ConveyState.Refused] or has escalated, so a change of words or state is
 * announced without moving focus. Its `stateDescription` is a stable token (`"needs attention"`,
 * `"urgent"`, `"working"`, `"done"`, `"refused"`, `"removed"`). The words are the reason, so a
 * Refused or escalated notice always exposes WHY. While closed the message leaves the semantics
 * tree entirely. The action, undo and reopen controls are [Role.Button]s at least 48 dp square.
 * Verified only by desktop compile and unit tests of the pure logic (see `ConveyNoticeTest`); no
 * screen reader was used and no display was looked at.
 *
 * @param modifier Applied to the notice's root. It declares the jobs (`employment.jobs`) Report, Warn, Confirm and Invite.
 * @param state The state to render; see the table above.
 * @param labels The words per state. They are the notice's text; a null label for the current
 *   state shows nothing new and the previous words fade out with the slot.
 * @param style Tone (the Settled fill and the Yielding fill) and shape (the message's corners).
 *   Motion speed and reduce-motion reach it through [grammar].
 * @param grammar Motion vocabulary; `reveal`, `dismiss`, `morph`, `refuse` and `confirm` are read
 *   (the last two through [conveyStateMotion]).
 * @param actionLabel Label of the action offered while [ConveyState.Blocked], Refused or escalated
 *   (for example "Fix" or "Retry"). Null offers none.
 * @param onAction Called when the action is pressed. Null offers no action.
 * @param undoLabel Label of the undo control shown in [ConveyState.Residue].
 * @param onUndo Called when undo is pressed. Null shows the residue without an undo control.
 * @param escalateAfterMillis How long a [ConveyState.Blocked] notice may go unattended before it
 *   escalates in colour. Null never escalates. The count restarts whenever [state] changes.
 * @param escalatedLabel The words once escalated. Null keeps [ConveyLabels.blocked].
 * @param onEscalate Called once when the notice escalates, so the caller can record that it was ignored.
 * @param dotLabel Short text on the reopen dot (a count). Null draws an empty dot.
 * @param reopenLabel Accessible name of the reopen dot.
 * @param onReopen If set, a closed notice leaves a dot that calls this. Null leaves nothing behind.
 */
@Composable
fun ConveyNotice(
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    undoLabel: String = "Undo",
    onUndo: (() -> Unit)? = null,
    escalateAfterMillis: Long? = null,
    escalatedLabel: String? = null,
    onEscalate: (() -> Unit)? = null,
    dotLabel: String? = null,
    reopenLabel: String = "Reopen notice",
    onReopen: (() -> Unit)? = null,
) {
    var escalated by remember { mutableStateOf(false) }
    val currentOnEscalate by rememberUpdatedState(onEscalate)
    val escalationDelay = noticeEscalationDelay(state, escalateAfterMillis)
    LaunchedEffect(state, escalationDelay) {
        escalated = false
        if (escalationDelay != null) {
            delay(escalationDelay)
            escalated = true
            currentOnEscalate?.invoke()
        }
    }

    val look = noticeLook(state, escalated)
    val open = look != ConveyNoticeLook.Closed
    val text = noticeText(labels, state, escalated, escalatedLabel)
    var lastText by remember { mutableStateOf("") }
    SideEffect { if (text != null) lastText = text }

    val morphColors = grammar["morph"].toColorSpec()
    val (container, content) = noticeColors(look, style)
    val containerColor by animateColorAsState(container, morphColors, label = "ConveyNotice.container")
    val contentColor by animateColorAsState(content, morphColors, label = "ConveyNotice.content")

    val slot = animateFloatAsState(
        targetValue = if (open) 1f else 0f,
        animationSpec = if (open) grammar["reveal"] else grammar["dismiss"],
        label = "ConveyNotice.slot",
    )
    // `open` is a plain value: read inside derivedStateOf it would be the first composition's for good.
    val slotShowing by remember { derivedStateOf { slot.value > 0.001f } }
    val slotPresent = open || slotShowing

    val dotWanted = noticeDotVisible(look, onReopen != null)
    val dot = animateFloatAsState(if (dotWanted) 1f else 0f, grammar["morph"], label = "ConveyNotice.dot")
    val dotShowing by remember { derivedStateOf { dot.value > 0.001f } }
    val dotPresent = dotWanted || dotShowing

    val action = noticeAction(look, actionLabel != null && onAction != null, onUndo != null)
    val actionText = if (action == ConveyNoticeAction.Undo) undoLabel else actionLabel
    val assertive = noticeAssertive(look)
    val stateToken = noticeStateDescription(look)
    val dotSize = ConveySize.Component.MinTouchTarget

    Box(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Report, ConveyJob.Warn, ConveyJob.Confirm),
                derived = setOf(ConveyJob.Invite),
                ambient = false,
            ),
    ) {
        if (slotPresent) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .slotHeight { slot.value }
                    .graphicsLayer { alpha = slot.value }
                    // The slot's own clip only applies while it is collapsing, so the overshoot and the
                    // shake of an open notice are not cut off at its edges.
                    .drawWithContent {
                        if (slot.value < 1f) {
                            clipRect(0f, 0f, size.width, size.height) { this@drawWithContent.drawContent() }
                        } else {
                            drawContent()
                        }
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .conveyStateMotion(
                            state = noticeMotionState(look),
                            lean = 0.dp,
                            yieldFill = style.tone.accent.copy(alpha = 0.3f),
                            grammar = grammar,
                        )
                        .clip(style.shape.surface)
                        .background(containerColor)
                        .then(
                            if (open) {
                                Modifier.semantics(mergeDescendants = true) {
                                    liveRegion = if (assertive) LiveRegionMode.Assertive else LiveRegionMode.Polite
                                    stateDescription = stateToken.orEmpty()
                                }
                            } else {
                                // Collapsing: already gone as far as assistive technology is concerned.
                                Modifier.clearAndSetSemantics {}
                            },
                        )
                        .padding(
                            start = ConveySize.Medium,
                            top = ConveySize.Small,
                            bottom = ConveySize.Small,
                            end = if (action != null) ConveySize.Small else ConveySize.Medium,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(ConveySize.Small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = text ?: lastText,
                        color = contentColor,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (action != null && actionText != null) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = dotSize, minHeight = dotSize)
                                .clip(style.shape.control)
                                .clickable(
                                    onClickLabel = actionText,
                                    role = Role.Button,
                                    onClick = { if (action == ConveyNoticeAction.Undo) onUndo?.invoke() else onAction?.invoke() },
                                )
                                .padding(horizontal = ConveySize.Medium),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = actionText,
                                color = contentColor,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        if (dotPresent) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(dotSize)
                    .graphicsLayer {
                        scaleX = dot.value
                        scaleY = dot.value
                        alpha = dot.value.coerceIn(0f, 1f)
                    }
                    .clip(style.shape.control)
                    .background(style.palette.surfaceContainerHigh)
                    .clickable(
                        onClickLabel = reopenLabel,
                        role = Role.Button,
                        onClick = { onReopen?.invoke() },
                    )
                    .semantics { contentDescription = noticeDotDescription(reopenLabel, dotLabel) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = dotLabel.orEmpty(),
                    color = style.palette.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private fun noticeColors(look: ConveyNoticeLook, style: ConveyStyle): Pair<Color, Color> = when (look) {
    ConveyNoticeLook.Settled -> style.tone.accent to style.tone.onAccent
    ConveyNoticeLook.Escalated, ConveyNoticeLook.Refused -> style.palette.errorContainer to style.palette.onErrorContainer
    ConveyNoticeLook.Residue -> style.palette.surfaceContainerLow to style.palette.onSurfaceVariant
    ConveyNoticeLook.Closed, ConveyNoticeLook.Pending, ConveyNoticeLook.Busy ->
        style.palette.surfaceContainerHigh to style.palette.onSurface
}

/** Collapses this element's height to [fraction] (0..1) of its measured height. */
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
// Pure logic. Everything below is `internal` so `ConveyNoticeTest` can pin it down without a UI.
// ---------------------------------------------------------------------------------------------

/** What a notice looks like for a [ConveyState] (and whether it has escalated). */
internal enum class ConveyNoticeLook { Closed, Pending, Escalated, Busy, Settled, Refused, Residue }

/** The action a notice offers. */
internal enum class ConveyNoticeAction { Primary, Undo }

internal fun noticeLook(state: ConveyState, escalated: Boolean): ConveyNoticeLook = when (state) {
    ConveyState.Rest, ConveyState.Pressed, ConveyState.Focused, ConveyState.Selected -> ConveyNoticeLook.Closed
    ConveyState.Blocked -> if (escalated) ConveyNoticeLook.Escalated else ConveyNoticeLook.Pending
    ConveyState.Yielding -> ConveyNoticeLook.Busy
    ConveyState.Settled -> ConveyNoticeLook.Settled
    ConveyState.Refused -> ConveyNoticeLook.Refused
    ConveyState.Residue -> ConveyNoticeLook.Residue
}

/**
 * The words to show, or null when closed. An escalated notice prefers [escalatedLabel], then falls
 * back to the Blocked words; every other state reads [ConveyLabels.forState].
 */
internal fun noticeText(labels: ConveyLabels, state: ConveyState, escalated: Boolean, escalatedLabel: String?): String? =
    when (noticeLook(state, escalated)) {
        ConveyNoticeLook.Closed -> null
        ConveyNoticeLook.Escalated -> escalatedLabel ?: labels.forState(ConveyState.Blocked)
        else -> labels.forState(state)
    }

/** How long to wait before escalating: only a Blocked notice with a non-negative [escalateAfterMillis] ever escalates. */
internal fun noticeEscalationDelay(state: ConveyState, escalateAfterMillis: Long?): Long? =
    if (state == ConveyState.Blocked && escalateAfterMillis != null && escalateAfterMillis >= 0L) escalateAfterMillis else null

/** The state the motion engine is handed: only the looks that have an engine motion of their own. */
internal fun noticeMotionState(look: ConveyNoticeLook): ConveyState = when (look) {
    ConveyNoticeLook.Settled -> ConveyState.Settled
    ConveyNoticeLook.Refused -> ConveyState.Refused
    ConveyNoticeLook.Busy -> ConveyState.Yielding
    else -> ConveyState.Rest
}

/** Whether a change to this look must interrupt a screen reader (a refusal or an ignored notice) rather than wait its turn. */
internal fun noticeAssertive(look: ConveyNoticeLook): Boolean =
    look == ConveyNoticeLook.Refused || look == ConveyNoticeLook.Escalated

/** A stable, English `stateDescription` token for an open notice; null when closed. */
internal fun noticeStateDescription(look: ConveyNoticeLook): String? = when (look) {
    ConveyNoticeLook.Closed -> null
    ConveyNoticeLook.Pending -> "needs attention"
    ConveyNoticeLook.Escalated -> "urgent"
    ConveyNoticeLook.Busy -> "working"
    ConveyNoticeLook.Settled -> "done"
    ConveyNoticeLook.Refused -> "refused"
    ConveyNoticeLook.Residue -> "removed"
}

/**
 * Which action to offer. A Residue offers Undo when undo exists; Pending, Escalated and Refused
 * offer the primary action when it is fully specified; Busy, Settled and Closed offer none.
 */
internal fun noticeAction(look: ConveyNoticeLook, hasPrimary: Boolean, hasUndo: Boolean): ConveyNoticeAction? = when (look) {
    ConveyNoticeLook.Residue -> if (hasUndo) ConveyNoticeAction.Undo else null
    ConveyNoticeLook.Pending, ConveyNoticeLook.Escalated, ConveyNoticeLook.Refused ->
        if (hasPrimary) ConveyNoticeAction.Primary else null
    ConveyNoticeLook.Closed, ConveyNoticeLook.Busy, ConveyNoticeLook.Settled -> null
}

/** Whether the reopen dot should be showing: a closed notice that can be reopened. */
internal fun noticeDotVisible(look: ConveyNoticeLook, hasReopen: Boolean): Boolean =
    look == ConveyNoticeLook.Closed && hasReopen

/** The reopen dot's accessible name: the label, plus the count when there is one. */
internal fun noticeDotDescription(reopenLabel: String, dotLabel: String?): String =
    if (dotLabel.isNullOrBlank()) reopenLabel else "$reopenLabel, $dotLabel"
