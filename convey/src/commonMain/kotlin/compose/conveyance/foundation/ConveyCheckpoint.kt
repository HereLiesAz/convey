package compose.conveyance.foundation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.rememberConveyMotionPolicy

/*
 * ConveyCheckpoint — non-linear, gate-aware commitment stages.
 *
 * Replaces rigid linear wizards ("Step 1 of 5") and Back-button data loss: any stage can be opened
 * in any order, satisfied stages compress into a single crisp summary line of the committed fact,
 * and revisiting an earlier stage never discards downstream work.
 */

/** Everything a checkpoint stage does (`employment.jobs`). */
val ConveyCheckpointJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Navigate,
    ConveyJob.Confirm,
    ConveyJob.Warn,
    ConveyJob.Invite,
    ConveyJob.Locate,
)

private val ConveyCheckpointDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Navigate, ConveyJob.Confirm, ConveyJob.Warn)
private val ConveyCheckpointDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Locate)

/** Metadata for one stage in a [ConveyCheckpointState]. */
@Immutable
data class ConveyCheckpointStage(
    val id: String,
    val label: String,
    val satisfied: Boolean,
    val committedSummary: String? = null,
    val missingReason: String? = null,
)

/** State holder for non-linear commitment stages. */
@Stable
class ConveyCheckpointState(initialOpenId: String? = null) {
    var openStageId by mutableStateOf(initialOpenId)
        private set

    fun open(id: String) {
        openStageId = id
    }

    fun toggle(id: String) {
        openStageId = if (openStageId == id) null else id
    }

    /** Escorts directly to the first unsatisfied stage in [stages], returning its id or null if all are ready. */
    fun escortToFirstUnmet(stages: List<ConveyCheckpointStage>): String? {
        val unmet = stages.firstOrNull { !it.satisfied } ?: return null
        openStageId = unmet.id
        return unmet.id
    }

    fun allSatisfied(stages: List<ConveyCheckpointStage>): Boolean = stages.all { it.satisfied }
}

/** Remembers a [ConveyCheckpointState] across recompositions. */
@Composable
fun rememberConveyCheckpointState(initialOpenId: String? = null): ConveyCheckpointState =
    remember(initialOpenId) { ConveyCheckpointState(initialOpenId) }

/**
 * Renders one non-linear commitment stage. When collapsed and satisfied, shows its committed fact;
 * when open, reveals [content] in place without losing any other stage's state.
 */
@Composable
fun ConveyCheckpoint(
    stage: ConveyCheckpointStage,
    state: ConveyCheckpointState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isOpen = state.openStageId == stage.id
    val policy = rememberConveyMotionPolicy()
    val shape = RoundedCornerShape(12.dp)
    val borderColor = when {
        isOpen -> LocalConveyStyle.current.palette.primary
        stage.satisfied -> LocalConveyStyle.current.palette.primary.copy(alpha = 0.4f)
        else -> LocalContentColor.current.copy(alpha = 0.25f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyCheckpointDeclaredJobs,
                derived = ConveyCheckpointDerivedJobs,
                ambient = false,
            )
            .conveyJobEvidence(setOf(if (stage.satisfied) ConveyJob.Confirm else ConveyJob.Warn))
            .clip(shape)
            .border(1.dp, borderColor, shape)
            .clickable { state.toggle(stage.id) }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = when {
                    stage.satisfied -> "ready: ${stage.committedSummary.orEmpty()}"
                    else -> stage.missingReason ?: "incomplete"
                }
            }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stage.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            val badge = when {
                stage.satisfied -> stage.committedSummary ?: "Ready"
                else -> stage.missingReason ?: "Needed"
            }
            Text(
                text = badge,
                fontSize = 12.sp,
                color = if (stage.satisfied) LocalConveyStyle.current.palette.primary else LocalConveyStyle.current.palette.error,
            )
        }

        if (policy == ConveyMotionPolicy.Rest) {
            if (isOpen) content()
        } else {
            AnimatedVisibility(
                visible = isOpen,
                enter = conveyUnfold(),
                exit = conveyFold(),
            ) {
                content()
            }
        }
    }
}
