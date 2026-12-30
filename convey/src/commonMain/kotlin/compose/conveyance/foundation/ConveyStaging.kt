package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence

/*
 * ConveyStaging — partial readiness and hold-back for multi-item commitments.
 *
 * Replaces all-or-nothing Submit blocks: when one item in a cart, deploy, or batch is blocked,
 * ready items can commit immediately while blocked items detach cleanly into a held lane beside
 * their gate.
 */

/** Everything a staging surface does (`employment.jobs`). */
val ConveyStagingJobs: Set<ConveyJob> = setOf(
    ConveyJob.Group,
    ConveyJob.Separate,
    ConveyJob.Report,
    ConveyJob.Warn,
    ConveyJob.Invite,
    ConveyJob.Locate,
)

private val ConveyStagingDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Group, ConveyJob.Separate, ConveyJob.Report, ConveyJob.Warn)
private val ConveyStagingDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Locate)

/** One item in a multi-item commitment. */
@Immutable
data class ConveyStagingItem<T>(
    val id: String,
    val label: String,
    val value: T,
    val ready: Boolean,
    val blockedReason: String? = null,
)

/** Pure partition of [items] into `(readyItems, heldItems)`. */
fun <T> conveyStagingPartition(
    items: List<ConveyStagingItem<T>>,
): Pair<List<ConveyStagingItem<T>>, List<ConveyStagingItem<T>>> =
    items.partition { it.ready }

/** State holder for [ConveyStaging]. */
@Stable
class ConveyStagingState<T>(items: List<ConveyStagingItem<T>>) {
    private var _items by mutableStateOf(items)

    fun updateItems(items: List<ConveyStagingItem<T>>) {
        _items = items
    }

    val readyItems: List<ConveyStagingItem<T>> get() = conveyStagingPartition(_items).first
    val heldItems: List<ConveyStagingItem<T>> get() = conveyStagingPartition(_items).second
    val canCommitReady: Boolean get() = readyItems.isNotEmpty()
}

/** Remembers a [ConveyStagingState] across recompositions. */
@Composable
fun <T> rememberConveyStagingState(items: List<ConveyStagingItem<T>>): ConveyStagingState<T> {
    val state = remember { ConveyStagingState(items) }
    state.updateItems(items)
    return state
}

/**
 * Separates ready items from held-back items so ready work is never frozen by one blocked item.
 */
@Composable
fun <T> ConveyStaging(
    state: ConveyStagingState<T>,
    onResolveHeld: (ConveyStagingItem<T>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ready = state.readyItems
    val held = state.heldItems
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyStagingDeclaredJobs,
                derived = ConveyStagingDerivedJobs,
                ambient = false,
            )
            .conveyJobEvidence(if (held.isNotEmpty()) setOf(ConveyJob.Warn) else emptySet())
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "${ready.size} ready, ${held.size} held back"
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (ready.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(LocalConveyStyle.current.palette.surfaceContainer)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("Ready to commit (${ready.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                ready.forEach { item ->
                    Text(item.label, fontSize = 13.sp)
                }
            }
        }

        if (held.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .border(1.dp, LocalConveyStyle.current.palette.error.copy(alpha = 0.5f), shape)
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Held back (${held.size})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LocalConveyStyle.current.palette.error,
                )
                held.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClickLabel = "Resolve") { onResolveHeld(item) }
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "${item.label} held: ${item.blockedReason ?: "blocked"}"
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.label, fontSize = 13.sp)
                        Text(
                            text = item.blockedReason ?: "Blocked",
                            fontSize = 11.sp,
                            color = LocalConveyStyle.current.palette.error,
                        )
                    }
                }
            }
        }
    }
}
