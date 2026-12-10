package compose.conveyance.foundation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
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
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy

/*
 * ConveyMargin — breathable in-place annotation and review layer for Authoring UIs.
 *
 * Replaces yellow highlight soup and cramped comment sidebars: at rest an annotated block shows
 * only a quiet marginal tick. Touching the tick parts the document vertically in place (`reveal`)
 * so the review thread lives directly beneath the exact block it is about, then closes cleanly
 * back to pure prose (`dismiss`).
 */

/** Everything a margin annotation does (`employment.jobs`). */
val ConveyMarginJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Group,
    ConveyJob.Confirm,
    ConveyJob.Invite,
    ConveyJob.Locate,
)

private val ConveyMarginDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Group, ConveyJob.Confirm)
private val ConveyMarginDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Locate)

/** One note or review comment attached to a block. */
@Immutable
data class ConveyMarginNote(
    val id: String,
    val author: String,
    val body: String,
)

/** State holder tracking which blocks have their margin thread parted open. */
@Stable
class ConveyMarginState {
    private val openBlocks = mutableStateMapOf<String, Boolean>()

    fun isOpen(blockId: String): Boolean = openBlocks[blockId] == true

    fun toggle(blockId: String) {
        if (isOpen(blockId)) openBlocks.remove(blockId) else openBlocks[blockId] = true
    }

    fun closeAll() {
        openBlocks.clear()
    }
}

/** Remembers a [ConveyMarginState] across recompositions. */
@Composable
fun rememberConveyMarginState(): ConveyMarginState = remember { ConveyMarginState() }

/**
 * Wraps an authored block with a quiet marginal tick that parts the document vertically in place
 * to reveal [notes].
 */
@Composable
fun ConveyMargin(
    blockId: String,
    notes: List<ConveyMarginNote>,
    state: ConveyMarginState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isOpen = state.isOpen(blockId) && notes.isNotEmpty()
    val policy = rememberConveyMotionPolicy()
    val shape = RoundedCornerShape(10.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyMarginDeclaredJobs,
                derived = ConveyMarginDerivedJobs,
                ambient = false,
            ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                content()
            }
            if (notes.isNotEmpty()) {
                Text(
                    text = "│ ${notes.size}",
                    fontSize = 12.sp,
                    color = if (isOpen) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(alpha = 0.6f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { state.toggle(blockId) }
                        .semantics {
                            role = Role.Button
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = if (isOpen) {
                                "Close ${notes.size} margin notes"
                            } else {
                                "Open ${notes.size} margin notes"
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        if (policy == ConveyMotionPolicy.Rest) {
            if (isOpen) MarginThreadBody(notes, shape)
        } else {
            AnimatedVisibility(
                visible = isOpen,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                MarginThreadBody(notes, shape)
            }
        }
    }
}

@Composable
private fun MarginThreadBody(
    notes: List<ConveyMarginNote>,
    shape: RoundedCornerShape,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        notes.forEach { note ->
            Text("${note.author}: ${note.body}", fontSize = 12.sp)
        }
    }
}
