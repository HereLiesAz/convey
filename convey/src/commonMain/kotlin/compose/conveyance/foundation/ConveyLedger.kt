package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyLedger — live running consequence spine for Multi-Step Commitment UIs.
 *
 * Replaces blind "Step 1 of 5" rails and final-screen cost/scope surprises: every choice made
 * anywhere in the commitment updates the ledger in place (`Alter`) so the exact consequence
 * (total cost, arrival date, target environment, blast scope) stays visible while deciding.
 */

/** Everything a consequence ledger does (`employment.jobs`). */
val ConveyLedgerJobs: Set<ConveyJob> = setOf(ConveyJob.Report, ConveyJob.Group, ConveyJob.Identify, ConveyJob.Receive)

private val ConveyLedgerDeclaredJobs: Set<ConveyJob> =
setOf(ConveyJob.Report, ConveyJob.Group)
private val ConveyLedgerDerivedJobs: Set<ConveyJob> =
setOf(ConveyJob.Identify, ConveyJob.Receive)

/** One live consequence line in a [ConveyLedger]. */
@Immutable
data class ConveyLedgerEntry(
    val id: String,
    val label: String,
    val value: String,
    val emphasized: Boolean = false,
)

/** Deterministic plain-text summary of [entries] for assistive technology (`access.semantic-layer`). */
fun conveyLedgerSummary(entries: List<ConveyLedgerEntry>): String =
    entries.joinToString(", ") { "${it.label}: ${it.value}" }

/** State holder for [ConveyLedger]. */
@Stable
class ConveyLedgerState(initialEntries: List<ConveyLedgerEntry> = emptyList()) {
    private val _entries = mutableStateListOf<ConveyLedgerEntry>().apply { addAll(initialEntries) }

    val entries: List<ConveyLedgerEntry> get() = _entries

    /** Inserts or updates [entry] in place without reordering existing lines. */
    fun put(entry: ConveyLedgerEntry) {
        val idx = _entries.indexOfFirst { it.id == entry.id }
        if (idx >= 0) _entries[idx] = entry else _entries.add(entry)
    }

    fun remove(id: String): Boolean = _entries.removeAll { it.id == id }

    fun entry(id: String): ConveyLedgerEntry? = _entries.firstOrNull { it.id == id }
}

/** Remembers a [ConveyLedgerState] across recompositions. */
@Composable
fun rememberConveyLedgerState(
    initialEntries: List<ConveyLedgerEntry> = emptyList(),
): ConveyLedgerState = remember { ConveyLedgerState(initialEntries) }

/**
 * Renders the live running consequence spine for a commitment surface.
 */
@Composable
fun ConveyLedger(
    state: ConveyLedgerState,
    modifier: Modifier = Modifier,
) {
    val entries = state.entries
    if (entries.isEmpty()) return
    val shape = RoundedCornerShape(12.dp)
    val summary = conveyLedgerSummary(entries)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyLedgerDeclaredJobs,
                derived = ConveyLedgerDerivedJobs,
                ambient = false,
            )
            .clip(shape)
            .background(LocalConveyStyle.current.palette.surfaceContainer)
            .border(1.dp, LocalContentColor.current.copy(alpha = 0.2f), shape)
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = summary
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        entries.forEach { entry ->
            // Keyed, or when a line leaves the next one's value animates out of it.
            key(entry.id) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.label,
                        fontSize = if (entry.emphasized) 14.sp else 12.sp,
                        fontWeight = if (entry.emphasized) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    androidx.compose.animation.AnimatedContent(
                        targetState = entry.value,
                        transitionSpec = conveyBecome(),
                        label = "conveyLedgerValue",
                    ) { currentVal ->
                        Text(
                            text = currentVal,
                            fontSize = if (entry.emphasized) 15.sp else 13.sp,
                            fontWeight = if (entry.emphasized) FontWeight.Bold else FontWeight.Medium,
                            color = if (entry.emphasized) LocalConveyStyle.current.palette.primary else LocalContentColor.current,
                        )
                    }
                }
            }
        }
    }
}
