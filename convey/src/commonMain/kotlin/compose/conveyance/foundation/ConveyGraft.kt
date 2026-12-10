package compose.conveyance.foundation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyGraft — cut-free structural relocation for Authoring / Composition UIs.
 *
 * Replaces Cut/Paste clipboard anxiety: lifting a block leaves a faint ghost outline at its origin
 * while its live body rides lightly at the viewport edge. Tapping any insertion seam grafts it
 * cleanly into its new home (`morph`); cancelling snaps it back into its origin (`Return`).
 */

/** Everything a graft relocation does (`employment.jobs`). */
val ConveyGraftJobs: Set<ConveyJob> = setOf(
    ConveyJob.Navigate,
    ConveyJob.Report,
    ConveyJob.Confirm,
    ConveyJob.Interrupt,
    ConveyJob.Invite,
    ConveyJob.Receive,
)

private val ConveyGraftDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Navigate, ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Interrupt)
private val ConveyGraftDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Receive)

/** One lifted block currently riding in [ConveyGraftState]. */
@Immutable
data class ConveyGraftPayload<T>(
    val id: String,
    val label: String,
    val originIndex: Int,
    val value: T,
)

/** Pure list relocation helper: moves the item at [fromIndex] to [toIndex]. */
fun <T> conveyGraftRelocate(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
    if (fromIndex !in items.indices) return items
    val clampedTo = toIndex.coerceIn(0, items.lastIndex)
    if (fromIndex == clampedTo) return items
    val out = items.toMutableList()
    val moved = out.removeAt(fromIndex)
    out.add(clampedTo, moved)
    return out
}

/** State holder for [ConveyGraftSeam] and [ConveyGraftBanner]. */
@Stable
class ConveyGraftState<T> {
    var lifted by mutableStateOf<ConveyGraftPayload<T>?>(null)
        private set

    val isLifted: Boolean get() = lifted != null

    fun lift(id: String, label: String, originIndex: Int, value: T) {
        lifted = ConveyGraftPayload(id, label, originIndex, value)
    }

    /** Grafts the lifted payload into [items] at [targetIndex] and clears the lifted state. */
    fun graftInto(items: List<T>, targetIndex: Int): List<T> {
        val payload = lifted ?: return items
        lifted = null
        return conveyGraftRelocate(items, payload.originIndex, targetIndex)
    }

    /** Returns the lifted block cleanly back to its origin. */
    fun cancel() {
        lifted = null
    }
}

/** Remembers a [ConveyGraftState] across recompositions. */
@Composable
fun <T> rememberConveyGraftState(): ConveyGraftState<T> = remember { ConveyGraftState() }

/**
 * Animated insertion seam that appears between blocks only while a block is lifted in [state].
 */
@Composable
fun <T> ConveyGraftSeam(
    state: ConveyGraftState<T>,
    targetIndex: Int,
    onGraft: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = state.isLifted,
        enter = expandVertically(),
        exit = shrinkVertically(),
        modifier = modifier,
    ) {
        val label = state.lifted?.label.orEmpty()
        val shape = RoundedCornerShape(8.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .conveyEmploymentOf(
                    declared = ConveyGraftDeclaredJobs,
                    derived = ConveyGraftDerivedJobs,
                    ambient = false,
                )
                .clip(shape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), shape)
                .clickable { onGraft(targetIndex) }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "Graft $label here"
                }
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Place \"$label\" here",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
