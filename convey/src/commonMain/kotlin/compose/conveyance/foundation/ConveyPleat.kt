package compose.conveyance.foundation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy

/*
 * ConveyPleat — continuous in-place depth expansion for Master-Detail UIs.
 *
 * Replaces push/pop detail screens and rigid 2-pane splits: any item in a collection unfolds in
 * place to the exact depth needed (Folded -> Peek -> Full) while surrounding rows remain visible
 * above and below it (`continuity.antecedent`).
 */

/** Everything a pleat item does (`employment.jobs`). */
val ConveyPleatJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Navigate,
    ConveyJob.Group,
    ConveyJob.Invite,
    ConveyJob.Identify,
)

private val ConveyPleatDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Navigate, ConveyJob.Group)
private val ConveyPleatDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify)

/** Three progressive in-place depths for a pleated collection item. */
enum class ConveyPleatDepth {
    /** Compact row only. */
    Folded,

    /** Summary / preview unfolded in place. */
    Peek,

    /** Full live item unfolded in place. */
    Full,
}

/** Cycles [depth] forward: `Folded -> Peek -> Full -> Folded`. */
fun conveyPleatNextDepth(depth: ConveyPleatDepth): ConveyPleatDepth = when (depth) {
    ConveyPleatDepth.Folded -> ConveyPleatDepth.Peek
    ConveyPleatDepth.Peek -> ConveyPleatDepth.Full
    ConveyPleatDepth.Full -> ConveyPleatDepth.Folded
}

/** State holder tracking the pleat depth of items in a collection. */
@Stable
class ConveyPleatState(
    val singleFull: Boolean = true,
) {
    private val depths = mutableStateMapOf<String, ConveyPleatDepth>()

    fun depthOf(id: String): ConveyPleatDepth = depths[id] ?: ConveyPleatDepth.Folded

    /** Advances [id] to its next depth (`Folded -> Peek -> Full -> Folded`). */
    fun cycle(id: String): ConveyPleatDepth {
        val next = conveyPleatNextDepth(depthOf(id))
        setDepth(id, next)
        return next
    }

    /** Explicitly sets [id]'s depth. When [singleFull] is true, demotes any other Full item to Peek. */
    fun setDepth(id: String, depth: ConveyPleatDepth) {
        if (depth == ConveyPleatDepth.Full && singleFull) {
            depths.keys.toList().forEach { key ->
                if (key != id && depths[key] == ConveyPleatDepth.Full) {
                    depths[key] = ConveyPleatDepth.Peek
                }
            }
        }
        if (depth == ConveyPleatDepth.Folded) {
            depths.remove(id)
        } else {
            depths[id] = depth
        }
    }

    fun foldAll() {
        depths.clear()
    }
}

/** Remembers a [ConveyPleatState] across recompositions. */
@Composable
fun rememberConveyPleatState(singleFull: Boolean = true): ConveyPleatState =
    remember(singleFull) { ConveyPleatState(singleFull) }

/**
 * A collection row that unfolds in place across [ConveyPleatDepth.Folded], [ConveyPleatDepth.Peek],
 * and [ConveyPleatDepth.Full].
 */
@Composable
fun ConveyPleat(
    id: String,
    state: ConveyPleatState,
    header: @Composable (ConveyPleatDepth) -> Unit,
    peek: @Composable () -> Unit,
    full: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val depth = state.depthOf(id)
    val policy = rememberConveyMotionPolicy()
    val shape = RoundedCornerShape(12.dp)
    val borderColor = if (depth == ConveyPleatDepth.Full) {
        MaterialTheme.colorScheme.primary
    } else {
        LocalContentColor.current.copy(alpha = 0.2f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyPleatDeclaredJobs,
                derived = ConveyPleatDerivedJobs,
                ambient = false,
            )
            .clip(shape)
            .border(1.dp, borderColor, shape)
            .clickable { state.cycle(id) }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = depth.name.lowercase()
            }
            .padding(12.dp),
    ) {
        header(depth)
        if (policy == ConveyMotionPolicy.Rest) {
            if (depth == ConveyPleatDepth.Peek) peek()
            if (depth == ConveyPleatDepth.Full) full()
        } else {
            AnimatedVisibility(
                visible = depth == ConveyPleatDepth.Peek,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) { peek() }
            AnimatedVisibility(
                visible = depth == ConveyPleatDepth.Full,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) { full() }
        }
    }
}
