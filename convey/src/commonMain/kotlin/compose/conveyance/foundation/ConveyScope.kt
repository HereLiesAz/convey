package compose.conveyance.foundation

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyScope — focus tunneling on the active block for Authoring / Composition UIs.
 *
 * Replaces separate "Zen mode" screens: while actively authoring one block, surrounding blocks
 * compress into single-line structural landmarks above and below so the outline stays visible
 * while the full measure belongs to the block under your fingers.
 */

/** Everything a scope tunnel does (`employment.jobs`). */
val ConveyScopeJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Locate,
    ConveyJob.Separate,
    ConveyJob.Invite,
)

private val ConveyScopeDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Separate)
private val ConveyScopeDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Locate, ConveyJob.Invite)

/** State holder tracking which block currently holds authoring focus. */
@Stable
class ConveyScopeState(initialFocusedId: String? = null) {
    var focusedBlockId by mutableStateOf(initialFocusedId)
        private set

    fun focus(id: String) {
        focusedBlockId = id
    }

    fun clear() {
        focusedBlockId = null
    }

    fun isCompressed(id: String): Boolean = focusedBlockId != null && focusedBlockId != id
    fun isFocused(id: String): Boolean = focusedBlockId == id
}

/** Remembers a [ConveyScopeState] across recompositions. */
@Composable
fun rememberConveyScopeState(initialFocusedId: String? = null): ConveyScopeState =
    remember(initialFocusedId) { ConveyScopeState(initialFocusedId) }

/**
 * Renders an authoring block that compresses to its single-line [landmark] while another block
 * holds focus in [state].
 */
@Composable
fun ConveyScopeBlock(
    id: String,
    landmark: String,
    state: ConveyScopeState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val compressed = state.isCompressed(id)
    val focused = state.isFocused(id)
    val shape = RoundedCornerShape(10.dp)
    val borderColor = if (focused) {
        LocalConveyStyle.current.palette.primary
    } else {
        LocalContentColor.current.copy(alpha = 0.18f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyScopeDeclaredJobs,
                derived = ConveyScopeDerivedJobs,
                ambient = false,
            )
            .clip(shape)
            .border(1.dp, borderColor, shape)
            .clickable {
                if (focused) state.clear() else state.focus(id)
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = when {
                    focused -> "focused"
                    compressed -> "landmark"
                    else -> "open"
                }
            }
            .padding(horizontal = 12.dp, vertical = if (compressed) 6.dp else 12.dp),
    ) {
        AnimatedContent(targetState = compressed, transitionSpec = conveyBecome(), label = "conveyScopeBlock") { isLandmark ->
            if (isLandmark) {
                Text(
                    text = landmark,
                    fontSize = 12.sp,
                    color = LocalContentColor.current.copy(alpha = 0.65f),
                )
            } else {
                content()
            }
        }
    }
}
