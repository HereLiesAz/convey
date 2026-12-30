package compose.conveyance.foundation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.rememberConveyMotionPolicy

/*
 * ConveyThread — on-demand relational gathering for Master-Detail collections.
 *
 * Replaces flat lists that hide links and separate "Related items" tabs: focusing or holding any
 * item draws its related cluster (replies, blockers, same author, linked issues) into prominence
 * while unrelated rows gently recede.
 */

/** Everything a thread relationship does (`employment.jobs`). */
val ConveyThreadJobs: Set<ConveyJob> = setOf(
    ConveyJob.Group,
    ConveyJob.Report,
    ConveyJob.Locate,
    ConveyJob.Identify,
)

private val ConveyThreadDeclaredJobs: Set<ConveyJob> = setOf(ConveyJob.Group, ConveyJob.Report)
private val ConveyThreadDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Locate, ConveyJob.Identify)

/** An undirected or directed link between two collection items. */
@Immutable
data class ConveyThreadLink(
    val fromId: String,
    val toId: String,
    val relation: String,
)

/** Posture of an item relative to the currently focused thread anchor. */
enum class ConveyThreadPosture {
    /** No thread is active. */
    Neutral,

    /** This item is the focused anchor. */
    Anchor,

    /** Directly linked to the focused anchor. */
    Related,

    /** Unrelated while a thread is active; recedes calmly. */
    Receded,
}

/** State holder for [Modifier.conveyThreadItem]. */
@Stable
class ConveyThreadState(links: List<ConveyThreadLink>) {
    private var _links by mutableStateOf(links)

    var anchorId by mutableStateOf<String?>(null)
        private set

    fun updateLinks(links: List<ConveyThreadLink>) {
        _links = links
    }

    /** Sets [id] as the active thread anchor, gathering its related items. */
    fun gather(id: String) {
        anchorId = id
    }

    /** Releases the active thread so every item returns to [ConveyThreadPosture.Neutral]. */
    fun release() {
        anchorId = null
    }

    /** All item IDs directly linked to [id]. */
    fun relatedTo(id: String): Set<String> = buildSet {
        _links.forEach { link ->
            if (link.fromId == id) add(link.toId)
            if (link.toId == id) add(link.fromId)
        }
    }

    /** Current posture of [id]. */
    fun postureOf(id: String): ConveyThreadPosture {
        val anchor = anchorId ?: return ConveyThreadPosture.Neutral
        return when {
            id == anchor -> ConveyThreadPosture.Anchor
            id in relatedTo(anchor) -> ConveyThreadPosture.Related
            else -> ConveyThreadPosture.Receded
        }
    }
}

/** Remembers a [ConveyThreadState] across recompositions. */
@Composable
fun rememberConveyThreadState(links: List<ConveyThreadLink>): ConveyThreadState {
    val state = remember { ConveyThreadState(links) }
    state.updateLinks(links)
    return state
}

/**
 * Applies [ConveyThreadState] prominence/recession to a collection row without recomposing the list.
 */
fun Modifier.conveyThreadItem(
    state: ConveyThreadState,
    id: String,
): Modifier = composed {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val posture = state.postureOf(id)
    val targetScale = when (posture) {
        ConveyThreadPosture.Anchor -> 1.015f
        ConveyThreadPosture.Related -> 1.005f
        ConveyThreadPosture.Neutral -> 1f
        ConveyThreadPosture.Receded -> 0.985f
    }
    val scale by animateFloatAsState(
        targetValue = if (policy == ConveyMotionPolicy.Rest) 1f else targetScale,
        animationSpec = if (posture == ConveyThreadPosture.Receded) grammar["dismiss"] else grammar["reveal"],
        label = "conveyThreadScale",
    )
    val highlightColor = LocalConveyStyle.current.palette.primary

    this
        .conveyEmploymentOf(
            declared = ConveyThreadDeclaredJobs,
            derived = ConveyThreadDerivedJobs,
            ambient = false,
        )
        .conveyJobEvidence(if (posture == ConveyThreadPosture.Anchor || posture == ConveyThreadPosture.Related) setOf(ConveyJob.Group) else emptySet())
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            when (posture) {
                ConveyThreadPosture.Anchor -> Modifier.border(2.dp, highlightColor, RoundedCornerShape(10.dp))
                ConveyThreadPosture.Related -> Modifier.border(1.dp, highlightColor.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                else -> Modifier
            },
        )
}
