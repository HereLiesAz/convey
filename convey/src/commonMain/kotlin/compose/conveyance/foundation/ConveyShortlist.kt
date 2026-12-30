package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import kotlinx.coroutines.delay

/*
 * ConveyShortlist — live convergence pool for Exploration / Comparison UIs.
 *
 * Replaces "Favorites" heart graveyards and "Compare" checkboxes: keeps active candidates right on
 * the surface so you can narrow from 8 -> 3 -> 1 in one continuous flow. Knocking a candidate out
 * leaves a 10 s reversible Ghost in place (`behavior.ghost`).
 */

/** Everything a shortlist does (`employment.jobs`). */
val ConveyShortlistJobs: Set<ConveyJob> = setOf(
    ConveyJob.Group,
    ConveyJob.Report,
    ConveyJob.Confirm,
    ConveyJob.Invite,
    ConveyJob.Identify,
    ConveyJob.Receive,
)

private val ConveyShortlistDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Group, ConveyJob.Report, ConveyJob.Confirm)
private val ConveyShortlistDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Receive)

/** One candidate inside a [ConveyShortlistState]. */
@Immutable
data class ConveyShortlistItem<T>(
    val id: String,
    val label: String,
    val value: T,
)

/** State holder for [ConveyShortlist]. */
@Stable
class ConveyShortlistState<T>(val ghostWindowMillis: Long = 10_000L) {
    private val _active = mutableStateListOf<ConveyShortlistItem<T>>()
    private val _ghosts = mutableStateListOf<ConveyShortlistItem<T>>()

    val activeItems: List<ConveyShortlistItem<T>> get() = _active
    val ghostItems: List<ConveyShortlistItem<T>> get() = _ghosts

    /** Non-null once the pool has converged to a single remaining candidate. */
    val winner: ConveyShortlistItem<T>? get() = if (_active.size == 1) _active.first() else null

    fun add(item: ConveyShortlistItem<T>) {
        _ghosts.removeAll { it.id == item.id }
        if (_active.none { it.id == item.id }) _active.add(item)
    }

    /** Knocks [id] out of the active pool into a reversible Ghost. */
    fun knockOut(id: String): Boolean {
        val idx = _active.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val removed = _active.removeAt(idx)
        _ghosts.add(removed)
        return true
    }

    /** Restores a knocked-out Ghost back into the active pool. */
    fun restoreGhost(id: String): Boolean {
        val idx = _ghosts.indexOfFirst { it.id == id }
        if (idx < 0) return false
        val restored = _ghosts.removeAt(idx)
        _active.add(restored)
        return true
    }

    fun expireGhost(id: String) {
        _ghosts.removeAll { it.id == id }
    }
}

/** Remembers a [ConveyShortlistState] across recompositions. */
@Composable
fun <T> rememberConveyShortlistState(ghostWindowMillis: Long = 10_000L): ConveyShortlistState<T> =
    remember(ghostWindowMillis) { ConveyShortlistState(ghostWindowMillis) }

/**
 * Renders the live convergence pool and any recoverable knocked-out Ghosts.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> ConveyShortlist(
    state: ConveyShortlistState<T>,
    modifier: Modifier = Modifier,
) {
    if (state.activeItems.isEmpty() && state.ghostItems.isEmpty()) return

    state.ghostItems.forEach { ghost ->
        LaunchedEffect(ghost.id) {
            delay(state.ghostWindowMillis)
            state.expireGhost(ghost.id)
        }
    }

    val shape = RoundedCornerShape(10.dp)
    FlowRow(
        modifier = modifier
            .conveyEmploymentOf(
                declared = ConveyShortlistDeclaredJobs,
                derived = ConveyShortlistDerivedJobs,
                ambient = false,
            )
            .conveyJobEvidence(if (state.winner != null) setOf(ConveyJob.Confirm) else emptySet())
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = state.winner?.let { "Converged on ${it.label}" }
                    ?: "Shortlist with ${state.activeItems.size} candidates"
            },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.activeItems.forEach { item ->
            val isWinner = state.winner?.id == item.id
            Text(
                text = if (isWinner) "${item.label} ★" else "${item.label} ×",
                fontSize = 13.sp,
                modifier = Modifier
                    .clip(shape)
                    .background(
                        if (isWinner) LocalConveyStyle.current.palette.primaryContainer
                        else LocalConveyStyle.current.palette.surfaceContainerHigh,
                    )
                    .border(1.dp, LocalConveyStyle.current.palette.primary.copy(alpha = 0.4f), shape)
                    .clickable(onClickLabel = "Remove from shortlist") { state.knockOut(item.id) }
                    .semantics {
                        role = Role.Button
                        contentDescription = item.label
                        if (isWinner) stateDescription = "the last one left"
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        state.ghostItems.forEach { ghost ->
            Text(
                text = "Undo ${ghost.label}",
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(shape)
                    .border(1.dp, LocalContentColor.current.copy(alpha = 0.35f), shape)
                    .clickable { state.restoreGhost(ghost.id) }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Restore ${ghost.label} to shortlist"
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}
