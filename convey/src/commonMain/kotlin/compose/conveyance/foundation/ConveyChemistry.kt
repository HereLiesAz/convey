package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Verb
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.launch

/*
 * ConveyChemistry — verbs emerge from contact between Subjects, eliminating toolbars and context
 * menus.
 *
 * Every Subject carries a [ConveyValence] (what kind of thing it is). Bringing one reagent near
 * another checks the registered [ConveyReaction] table:
 * - Compatible pair: a reaction bridge arcs between them naming the emergent Verb (e.g. Photo +
 *   Person -> Send; Receipt + Expense -> Reconcile), and releasing commits the reaction.
 * - Incompatible pair: the target gently repels (`refuse`) with zero error dialog.
 */

/** Everything a chemistry reagent does (`employment.jobs`). */
val ConveyChemistryJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Confirm,
    ConveyJob.Warn,
    ConveyJob.Invite,
    ConveyJob.Identify,
    ConveyJob.Receive,
)

private val ConveyChemistryDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Warn)
private val ConveyChemistryDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Receive)

/** Semantic identity and chemical kind of a participating Subject. */
@Immutable
data class ConveyValence(
    val subjectId: SubjectId,
    val kind: String,
    val label: String,
)

/** A declared reaction when [sourceKind] meets [targetKind]. */
@Immutable
data class ConveyReaction(
    val sourceKind: String,
    val targetKind: String,
    val verb: Verb,
    val label: String,
    val onReact: (source: ConveyValence, target: ConveyValence) -> Unit,
)

/** Outcome of dropping a source reagent onto a target reagent. */
sealed class ConveyDropOutcome {
    data class Reacted(val reaction: ConveyReaction, val source: ConveyValence, val target: ConveyValence) : ConveyDropOutcome()
    data class Repelled(val source: ConveyValence, val target: ConveyValence) : ConveyDropOutcome()
    data object Cancelled : ConveyDropOutcome()
}

/** Deterministic screen-reader announcement for a live reaction bridge (`access.semantic-layer`). */
fun conveyChemistryAnnouncement(
    source: ConveyValence?,
    target: ConveyValence?,
    reaction: ConveyReaction?,
): String {
    if (source == null || target == null) return ""
    return if (reaction != null) {
        "Release to ${reaction.label.lowercase()} ${source.label} with ${target.label}"
    } else {
        "${source.label} cannot combine with ${target.label}"
    }
}

/** State holder for [ConveyChemistryHost]. */
@Stable
class ConveyChemistryState(
    reactions: List<ConveyReaction>,
) {
    private var _reactions by mutableStateOf(reactions)

    var draggingSource by mutableStateOf<ConveyValence?>(null)
        private set

    var dragPositionInRoot by mutableStateOf<Offset?>(null)
        private set

    var hoveredTarget by mutableStateOf<ConveyValence?>(null)
        private set

    var lastRepelledTargetId by mutableStateOf<SubjectId?>(null)
        private set

    internal val boundsBySubject = mutableStateMapOf<SubjectId, Rect>()
    internal val valenceBySubject = mutableStateMapOf<SubjectId, ConveyValence>()

    fun updateReactions(reactions: List<ConveyReaction>) {
        _reactions = reactions
    }

    /** Looks up the reaction for [sourceKind] meeting [targetKind], or null if incompatible. */
    fun reactionFor(sourceKind: String, targetKind: String): ConveyReaction? =
        _reactions.firstOrNull { it.sourceKind == sourceKind && it.targetKind == targetKind }

    /** Every reaction [source] can have with a reagent that is on the surface now, with that reagent. */
    internal fun reactionsOpenTo(source: ConveyValence): List<Pair<ConveyReaction, ConveyValence>> =
        valenceBySubject.values
            .filter { it.subjectId != source.subjectId }
            .mapNotNull { target -> reactionFor(source.kind, target.kind)?.let { it to target } }

    /** The reagents of the last reaction that happened, until the next drag. */
    internal var lastReacted by mutableStateOf<Set<SubjectId>>(emptySet())
        private set

    /** Brings [source] and [target] together without a drag: what a screen reader or a switch does. */
    internal fun react(source: ConveyValence, target: ConveyValence): ConveyDropOutcome {
        beginDrag(source, Offset.Zero)
        hoveredTarget = target
        return drop()
    }

    /** Currently active reaction while dragging over a compatible target. */
    val activeReaction: ConveyReaction?
        get() {
            val s = draggingSource ?: return null
            val t = hoveredTarget ?: return null
            return reactionFor(s.kind, t.kind)
        }

    fun beginDrag(source: ConveyValence, startInRoot: Offset) {
        draggingSource = source
        dragPositionInRoot = startInRoot
        hoveredTarget = null
        lastRepelledTargetId = null
        lastReacted = emptySet()
    }

    fun updateDrag(positionInRoot: Offset) {
        dragPositionInRoot = positionInRoot
        val srcId = draggingSource?.subjectId
        hoveredTarget = boundsBySubject.entries
            .firstOrNull { (id, rect) -> id != srcId && rect.contains(positionInRoot) }
            ?.key
            ?.let { valenceBySubject[it] }
    }

    /** Finishes a drag, executing the matching [ConveyReaction] or repelling if incompatible. */
    fun drop(): ConveyDropOutcome {
        val source = draggingSource
        val target = hoveredTarget
        draggingSource = null
        dragPositionInRoot = null
        hoveredTarget = null
        if (source == null || target == null) return ConveyDropOutcome.Cancelled
        val reaction = reactionFor(source.kind, target.kind)
        return if (reaction != null) {
            lastRepelledTargetId = null
            lastReacted = setOf(source.subjectId, target.subjectId)
            reaction.onReact(source, target)
            ConveyDropOutcome.Reacted(reaction, source, target)
        } else {
            lastRepelledTargetId = target.subjectId
            ConveyDropOutcome.Repelled(source, target)
        }
    }

    fun cancelDrag() {
        draggingSource = null
        dragPositionInRoot = null
        hoveredTarget = null
    }
}

/** Remembers a [ConveyChemistryState] across recompositions. */
@Composable
fun rememberConveyChemistryState(reactions: List<ConveyReaction>): ConveyChemistryState {
    val state = remember { ConveyChemistryState(reactions) }
    state.updateReactions(reactions)
    return state
}

/**
 * Registers an element as a reagent in [state]. Dragging it toward another reagent tests valence
 * and bridges into the matching [ConveyReaction] on contact.
 */
fun Modifier.conveyReagent(
    state: ConveyChemistryState,
    valence: ConveyValence,
): Modifier = composed {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val shake = remember(valence.subjectId) { Animatable(0f) }
    val shakeAmpPx = with(density) { 6.dp.toPx() }
    var myBounds by remember(valence.subjectId) { mutableStateOf<Rect?>(null) }

    DisposableEffect(valence) {
        state.valenceBySubject[valence.subjectId] = valence
        onDispose {
            state.valenceBySubject.remove(valence.subjectId)
            state.boundsBySubject.remove(valence.subjectId)
        }
    }

    val open = state.reactionsOpenTo(valence)

    this
        .conveyEmploymentOf(
            declared = ConveyChemistryDeclaredJobs,
            // One that only gets dropped on invites nothing: dragging it leads nowhere.
            derived = if (open.isEmpty()) ConveyChemistryDerivedJobs - ConveyJob.Invite else ConveyChemistryDerivedJobs,
            ambient = false,
        )
        .conveyJobEvidence(
            when {
                valence.subjectId in state.lastReacted -> setOf(ConveyJob.Confirm)
                state.lastRepelledTargetId == valence.subjectId -> setOf(ConveyJob.Warn)
                else -> emptySet()
            },
        )
        .semantics {
            if (open.isNotEmpty()) {
                stateDescription = "goes with ${open.map { it.second.label }.distinct().joinToString()}"
                // A drag is the only thing a finger needs, and something not everybody can do.
                customActions = open.map { (reaction, target) ->
                    CustomAccessibilityAction("${reaction.label}: ${target.label}") {
                        state.react(valence, target) is ConveyDropOutcome.Reacted
                    }
                }
            }
        }
        .onGloballyPositioned { coords ->
            val rect = coords.boundsInRoot()
            myBounds = rect
            state.boundsBySubject[valence.subjectId] = rect
        }
        .graphicsLayer {
            translationX = conveyRefuseShakeOffset(shake.value, shakeAmpPx)
        }
        .pointerInput(valence) {
            detectDragGestures(
                onDragStart = { localOffset ->
                    val origin = myBounds?.topLeft ?: Offset.Zero
                    state.beginDrag(valence, origin + localOffset)
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val current = state.dragPositionInRoot ?: (myBounds?.center ?: Offset.Zero)
                    state.updateDrag(current + dragAmount)
                },
                onDragEnd = {
                    val outcome = state.drop()
                    if (outcome is ConveyDropOutcome.Repelled && policy != ConveyMotionPolicy.Rest) {
                        scope.launch { shake.playRefuseShake(grammar) }
                    }
                },
                onDragCancel = { state.cancelDrag() },
            )
        }
}

/**
 * Surface host for [ConveyChemistryState]. Draws the live reaction bridge between source and
 * hovered target and announces the emergent Verb in a polite live region.
 */
@Composable
fun ConveyChemistryHost(
    state: ConveyChemistryState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var hostTopLeft by remember { mutableStateOf(Offset.Zero) }
    val primary = LocalConveyStyle.current.palette.primary
    val error = LocalConveyStyle.current.palette.error
    val announcement = conveyChemistryAnnouncement(
        source = state.draggingSource,
        target = state.hoveredTarget,
        reaction = state.activeReaction,
    )

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            hostTopLeft = coords.boundsInRoot().topLeft
        },
    ) {
        content()

        if (announcement.isNotEmpty()) {
            Box(
                Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                },
            )
        }

        val src = state.draggingSource
        val dragPos = state.dragPositionInRoot
        if (src != null && dragPos != null) {
            val srcCenter = state.boundsBySubject[src.subjectId]?.center
            val targetCenter = state.hoveredTarget?.let { state.boundsBySubject[it.subjectId]?.center } ?: dragPos
            if (srcCenter != null) {
                val color = when {
                    state.hoveredTarget == null -> primary.copy(alpha = 0.45f)
                    state.activeReaction != null -> primary
                    else -> error
                }
                Canvas(Modifier.fillMaxSize()) {
                    val start = srcCenter - hostTopLeft
                    val end = targetCenter - hostTopLeft
                    val mid = Offset((start.x + end.x) / 2f, minOf(start.y, end.y) - 24.dp.toPx())
                    val path = Path().apply {
                        moveTo(start.x, start.y)
                        quadraticTo(mid.x, mid.y, end.x, end.y)
                    }
                    drawPath(
                        path = path,
                        color = color,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }
    }
}
