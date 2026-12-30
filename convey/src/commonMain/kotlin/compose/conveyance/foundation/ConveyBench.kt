package compose.conveyance.foundation

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyBench — temporary side-by-side working surface for Master-Detail UIs.
 *
 * Replaces opening 12 browser tabs and back-and-forth flipping: pull 2-3 items onto the bench to
 * compare or work between them without leaving the collection; releasing an item returns it to its
 * exact slot (`Return`).
 */

/** Everything a working bench does (`employment.jobs`). */
val ConveyBenchJobs: Set<ConveyJob> = setOf(
    ConveyJob.Group,
    ConveyJob.Report,
    ConveyJob.Separate,
    ConveyJob.Invite,
    ConveyJob.Identify,
    ConveyJob.Receive,
)

private val ConveyBenchDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Group, ConveyJob.Report, ConveyJob.Separate)
private val ConveyBenchDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Receive)

/** One item temporarily placed on a [ConveyBench]. */
@Immutable
data class ConveyBenchItem<T>(
    val id: String,
    val label: String,
    val value: T,
)

/**
 * State holder for [ConveyBench]. Holds up to [capacity] items side-by-side (default `3`);
 * pinning a new item when full evicts the oldest one cleanly back to the collection.
 */
@Stable
class ConveyBenchState<T>(val capacity: Int = 3) {
    init {
        require(capacity >= 1) { "ConveyBench capacity must be at least 1, was $capacity" }
    }

    private val _items = mutableStateListOf<ConveyBenchItem<T>>()

    val items: List<ConveyBenchItem<T>> get() = _items

    fun isOnBench(id: String): Boolean = _items.any { it.id == id }

    /** Places [item] on the bench. No-op if already present; evicts oldest if at [capacity]. */
    fun place(item: ConveyBenchItem<T>) {
        if (isOnBench(item.id)) return
        if (_items.size >= capacity) _items.removeAt(0)
        _items.add(item)
    }

    /** Returns the item with [id] back to the collection. */
    fun release(id: String): ConveyBenchItem<T>? {
        val idx = _items.indexOfFirst { it.id == id }
        if (idx < 0) return null
        return _items.removeAt(idx)
    }

    fun clear() {
        _items.clear()
    }
}

/** Remembers a [ConveyBenchState] across recompositions. */
@Composable
fun <T> rememberConveyBenchState(capacity: Int = 3): ConveyBenchState<T> =
    remember(capacity) { ConveyBenchState(capacity) }

/**
 * Renders all items currently placed on [state] side-by-side. Clicking a slot's release target
 * returns it to its collection slot.
 */
@Composable
fun <T> ConveyBench(
    state: ConveyBenchState<T>,
    itemContent: @Composable (ConveyBenchItem<T>, onRelease: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.items.isEmpty()) return
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(LocalConveyGrammar.current["morph"].retyped())
            .conveyEmploymentOf(
                declared = ConveyBenchDeclaredJobs,
                derived = ConveyBenchDerivedJobs,
                ambient = false,
            )
            .clip(shape)
            .background(LocalConveyStyle.current.palette.surfaceContainer)
            .border(1.dp, LocalConveyStyle.current.palette.primary.copy(alpha = 0.35f), shape)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "Working bench with ${state.items.size} items"
            }
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.items.forEach { item ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(LocalConveyStyle.current.palette.surface)
                    .clickable(onClickLabel = "Return to list") { state.release(item.id) }
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = "${item.label} on bench"
                    }
                    .padding(8.dp),
            ) {
                itemContent(item) { state.release(item.id) }
            }
        }
    }
}
