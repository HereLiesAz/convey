package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import kotlinx.coroutines.delay

/*
 * ConveyBurn — prevents workspace rot (400 open tabs, 1,200 stale drafts) using prescribed burning
 * (`prescribed_burning`: `buffering`).
 *
 * Items with recent living contact remain untouched; cold underbrush older than [coldAfterMillis]
 * is periodically composted into a single calm, reversible Ghost strip (`behavior.ghost`) at the
 * edge of the surface so the workspace stays breathable without silent auto-deletion or manual
 * "tab bankruptcy".
 */

/** Everything a prescribed burn edge does (`employment.jobs`). */
val ConveyBurnJobs: Set<ConveyJob> = setOf(ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Interrupt, ConveyJob.Invite, ConveyJob.Receive)

private val ConveyBurnDeclaredJobs: Set<ConveyJob> =
setOf(ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Interrupt)
private val ConveyBurnDerivedJobs: Set<ConveyJob> =
setOf(ConveyJob.Invite, ConveyJob.Receive)

/** One workspace item tracked for living contact. */
@Immutable
data class ConveyBurnItem<T>(
    val id: String,
    val value: T,
    val label: String,
    val lastTouchedAtMillis: Long,
)

/**
 * Pure partition of [items] at [nowMillis] into `(living, underbrush)`: items untouched for at
 * least [coldAfterMillis] are underbrush; everything else stays living.
 */
fun <T> conveyBurnPartition(
    items: List<ConveyBurnItem<T>>,
    nowMillis: Long,
    coldAfterMillis: Long,
): Pair<List<ConveyBurnItem<T>>, List<ConveyBurnItem<T>>> {
    require(coldAfterMillis > 0L) { "coldAfterMillis must be positive, was $coldAfterMillis" }
    return items.partition { (nowMillis - it.lastTouchedAtMillis) < coldAfterMillis }
}

/** Deterministic screen-reader announcement for the composted Ghost strip. */
fun conveyBurnAnnouncement(compostedCount: Int): String {
    if (compostedCount <= 0) return ""
    val noun = if (compostedCount == 1) "cold item" else "cold items"
    return "$compostedCount $noun composted. Press to restore"
}

/** State holder for [ConveyBurnEdge]. */
@Stable
class ConveyBurnState<T>(
    val coldAfterMillis: Long,
    val ghostWindowMillis: Long = 10_000L,
) {
    init {
        require(coldAfterMillis > 0L) { "coldAfterMillis must be positive, was $coldAfterMillis" }
        require(ghostWindowMillis >= 0L) { "ghostWindowMillis must be non-negative, was $ghostWindowMillis" }
    }

    private val _composted = mutableStateListOf<ConveyBurnItem<T>>()

    /** Cold items currently held in the reversible Ghost strip. */
    val compostedItems: List<ConveyBurnItem<T>> get() = _composted

    /**
     * Runs a prescribed burn over [items] at [nowMillis]. Moves cold underbrush into
     * [compostedItems] and returns the remaining living items untouched.
     */
    fun runBurn(items: List<ConveyBurnItem<T>>, nowMillis: Long): List<ConveyBurnItem<T>> {
        val (living, cold) = conveyBurnPartition(items, nowMillis, coldAfterMillis)
        if (cold.isNotEmpty()) {
            val existingIds = _composted.mapTo(mutableSetOf()) { it.id }
            cold.filterTo(_composted) { it.id !in existingIds }
        }
        return living
    }

    /** Restores all composted items from the Ghost strip and returns them. */
    fun restoreAll(): List<ConveyBurnItem<T>> {
        if (_composted.isEmpty()) return emptyList()
        val restored = _composted.toList()
        _composted.clear()
        return restored
    }

    /** Restores a single composted item by [id], or returns null if absent. */
    fun restore(id: String): ConveyBurnItem<T>? {
        val idx = _composted.indexOfFirst { it.id == id }
        if (idx < 0) return null
        return _composted.removeAt(idx)
    }

    /** Commits the composted batch once the reversal window ends. */
    fun commitCompost(): List<ConveyBurnItem<T>> {
        if (_composted.isEmpty()) return emptyList()
        val committed = _composted.toList()
        _composted.clear()
        return committed
    }
}

/** Remembers a [ConveyBurnState] across recompositions. */
@Composable
fun <T> rememberConveyBurnState(
    coldAfterMillis: Long,
    ghostWindowMillis: Long = 10_000L,
): ConveyBurnState<T> = remember(coldAfterMillis, ghostWindowMillis) {
    ConveyBurnState(coldAfterMillis, ghostWindowMillis)
}

/**
 * Calm, single reversible Ghost strip at the edge of a workspace holding composted cold items.
 *
 * @param onCommit Called with the batch when its window ends, to let it go for good. Without one there
 *   is nobody to hand the items to, so the strip keeps them, restorable, for as long as it is shown:
 *   a default never loses a person's work.
 */
@Composable
fun <T> ConveyBurnEdge(
    state: ConveyBurnState<T>,
    onRestore: (List<ConveyBurnItem<T>>) -> Unit,
    onCommit: ((List<ConveyBurnItem<T>>) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val held = state.compostedItems.size
    val grammar = LocalConveyGrammar.current
    // The strip keeps its words while it closes, instead of closing on "0 cold items".
    var count by remember { mutableIntStateOf(held) }
    if (held > 0) count = held

    val commit by rememberUpdatedState(onCommit)
    LaunchedEffect(held, state.ghostWindowMillis, onCommit != null) {
        if (held > 0 && state.ghostWindowMillis > 0L && commit != null) {
            delay(state.ghostWindowMillis)
            val committed = state.commitCompost()
            if (committed.isNotEmpty()) commit?.invoke(committed)
        }
    }

    val shape = RoundedCornerShape(12.dp)
    val announcement = conveyBurnAnnouncement(count)

    androidx.compose.animation.AnimatedVisibility(
        visible = held > 0,
        enter = androidx.compose.animation.expandVertically(grammar["reveal"].retyped()),
        exit = androidx.compose.animation.shrinkVertically(grammar["dismiss"].retyped()),
    ) {
        Box(
            modifier = modifier
                .conveyEmploymentOf(
                    declared = ConveyBurnDeclaredJobs,
                    derived = ConveyBurnDerivedJobs,
                    ambient = false,
                )
                .conveyJobEvidence(setOf(ConveyJob.Confirm, ConveyJob.Interrupt))
                .clip(shape)
                .background(LocalConveyStyle.current.palette.surfaceContainerLow)
                .border(1.dp, LocalContentColor.current.copy(alpha = 0.35f), shape)
                .clickable {
                    val restored = state.restoreAll()
                    if (restored.isNotEmpty()) onRestore(restored)
                }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                }
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            val noun = if (count == 1) "cold item" else "cold items"
            Text(
                text = "$count $noun composted · Restore",
                fontSize = 13.sp,
            )
        }
    }
}
