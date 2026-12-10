package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyReturnPin — spatial edge tabs for half-finished work in Master-Detail surfaces.
 *
 * Replaces separate "Drafts" folders and losing your place: leaving an item mid-read or mid-edit
 * pins a quiet tactile tab at its normalized scroll position (`0f..1f`). Pressing the tab glides
 * straight back to the exact item and position; finishing it flattens the tab away.
 */

/** Everything a return pin does (`employment.jobs`). */
val ConveyReturnPinJobs: Set<ConveyJob> = setOf(
    ConveyJob.Navigate,
    ConveyJob.Report,
    ConveyJob.Confirm,
    ConveyJob.Invite,
    ConveyJob.Locate,
    ConveyJob.Identify,
)

private val ConveyReturnPinDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Navigate, ConveyJob.Report, ConveyJob.Confirm)
private val ConveyReturnPinDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Locate, ConveyJob.Identify)

/** One pinned half-finished item on the surface margin. */
@Immutable
data class ConveyReturnPinEntry(
    val id: String,
    val label: String,
    val scrollFraction: Float,
)

/** State holder for [ConveyReturnPinRail]. */
@Stable
class ConveyReturnPinState {
    private val _pins = mutableStateListOf<ConveyReturnPinEntry>()

    /** All active return pins ordered by their [ConveyReturnPinEntry.scrollFraction]. */
    val pins: List<ConveyReturnPinEntry>
        get() = _pins.sortedBy { it.scrollFraction }

    /** Pins [id] at [scrollFraction] (`0f..1f`). Updates position if already pinned. */
    fun pin(id: String, label: String, scrollFraction: Float) {
        require(id.isNotBlank()) { "Pin id must not be blank" }
        require(label.isNotBlank()) { "Pin label must not be blank" }
        val entry = ConveyReturnPinEntry(
            id = id,
            label = label.trim(),
            scrollFraction = scrollFraction.coerceIn(0f, 1f),
        )
        val idx = _pins.indexOfFirst { it.id == id }
        if (idx >= 0) _pins[idx] = entry else _pins.add(entry)
    }

    /** Flattens and removes a pin once the work is finished or returned to. */
    fun flatten(id: String): Boolean = _pins.removeAll { it.id == id }

    fun isPinned(id: String): Boolean = _pins.any { it.id == id }
}

/** Remembers a [ConveyReturnPinState] across recompositions. */
@Composable
fun rememberConveyReturnPinState(): ConveyReturnPinState = remember { ConveyReturnPinState() }

/**
 * Margin rail of tactile return tabs for half-finished items.
 */
@Composable
fun ConveyReturnPinRail(
    state: ConveyReturnPinState,
    onReturnTo: (ConveyReturnPinEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activePins = state.pins
    if (activePins.isEmpty()) return

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        activePins.forEach { pin ->
            val shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp)
            Box(
                modifier = Modifier
                    .conveyEmploymentOf(
                        declared = ConveyReturnPinDeclaredJobs,
                        derived = ConveyReturnPinDerivedJobs,
                        ambient = false,
                    )
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), shape)
                    .clickable { onReturnTo(pin) }
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = "Return to ${pin.label}"
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = pin.label,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}
