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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence

/*
 * ConveyReceipt — living post-commit Subject for Multi-Step Commitment UIs.
 *
 * Replaces dead "Thank you! Order #8492 Confirmed!" confirmation screens: once [ConveySeal]
 * completes, the commitment surface folds in place into a living Subject carrying its live status,
 * optional reversal/cancel affordance, and direct follow-up Acts (`one-element.identity`).
 */

/** Everything a living receipt does (`employment.jobs`). */
val ConveyReceiptJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Confirm,
    ConveyJob.Interrupt,
    ConveyJob.Invite,
    ConveyJob.Identify,
    ConveyJob.Receive,
)

private val ConveyReceiptDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Interrupt)
private val ConveyReceiptDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Receive)

/** Lifecycle phase of a [ConveyReceiptState]. */
enum class ConveyReceiptPhase { Drafting, Sealed, Settled, Reversed }

/** State holder for [ConveyReceipt]. */
@Stable
class ConveyReceiptState(initialPhase: ConveyReceiptPhase = ConveyReceiptPhase.Drafting) {
    var phase by mutableStateOf(initialPhase)
        private set

    var statusLine by mutableStateOf("")
        private set

    fun seal(status: String) {
        phase = ConveyReceiptPhase.Sealed
        statusLine = status
    }

    fun settle(status: String) {
        phase = ConveyReceiptPhase.Settled
        statusLine = status
    }

    fun reverse(status: String = "Reversed") {
        phase = ConveyReceiptPhase.Reversed
        statusLine = status
    }

    fun reset() {
        phase = ConveyReceiptPhase.Drafting
        statusLine = ""
    }
}

/** Remembers a [ConveyReceiptState] across recompositions. */
@Composable
fun rememberConveyReceiptState(
    initialPhase: ConveyReceiptPhase = ConveyReceiptPhase.Drafting,
): ConveyReceiptState = remember(initialPhase) { ConveyReceiptState(initialPhase) }

/**
 * Hosts a commitment surface that folds in place into a living receipt once sealed.
 */
@Composable
fun ConveyReceipt(
    state: ConveyReceiptState,
    title: String,
    draftingContent: @Composable () -> Unit,
    onReverse: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    androidx.compose.animation.AnimatedContent(
        targetState = state.phase == ConveyReceiptPhase.Drafting,
        transitionSpec = conveyBecome(),
        label = "conveyReceiptFold",
    ) { isDrafting ->
        if (isDrafting) {
            draftingContent()
        } else {
            val shape = RoundedCornerShape(14.dp)
            val borderColor = when (state.phase) {
                ConveyReceiptPhase.Reversed -> LocalContentColor.current.copy(alpha = 0.3f)
                else -> LocalConveyStyle.current.palette.primary
            }

            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .conveyEmploymentOf(
                        declared = ConveyReceiptDeclaredJobs,
                        derived = ConveyReceiptDerivedJobs,
                        ambient = false,
                    )
                    .conveyJobEvidence(
                        when (state.phase) {
                            ConveyReceiptPhase.Drafting -> emptySet()
                            ConveyReceiptPhase.Sealed ->
                                if (onReverse != null) setOf(ConveyJob.Confirm, ConveyJob.Interrupt) else setOf(ConveyJob.Confirm)
                            ConveyReceiptPhase.Settled, ConveyReceiptPhase.Reversed -> setOf(ConveyJob.Confirm)
                        },
                    )
                    .clip(shape)
                    .background(LocalConveyStyle.current.palette.surfaceContainerHigh)
                    .border(1.dp, borderColor, shape)
                    .semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = "$title: ${state.statusLine}"
                        stateDescription = state.phase.name.lowercase()
                    }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (onReverse != null && state.phase == ConveyReceiptPhase.Sealed) {
                        Text(
                            text = "Undo",
                            fontSize = 12.sp,
                            color = LocalConveyStyle.current.palette.primary,
                            modifier = Modifier
                                .clickable {
                                    state.reverse()
                                    onReverse()
                                }
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Undo $title"
                                },
                        )
                    }
                }
                if (state.statusLine.isNotBlank()) {
                    Text(state.statusLine, fontSize = 13.sp)
                }
            }
        }
    }
}
