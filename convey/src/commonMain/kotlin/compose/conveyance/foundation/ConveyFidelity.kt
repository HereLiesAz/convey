package compose.conveyance.foundation

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyFidelity — continuous Raw <-> Rendered morph for Authoring / Composition UIs.
 *
 * Replaces Edit-mode vs. Preview-mode tabs: a continuous fidelity value (`0f` raw structure/markup
 * to `1f` finished rendered output) lets you peek under the hood of any block in place without
 * switching tabs or losing cursor position.
 */

/** Everything a fidelity surface does (`employment.jobs`). */
val ConveyFidelityJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Navigate,
    ConveyJob.Confirm,
    ConveyJob.Invite,
)

private val ConveyFidelityDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Navigate, ConveyJob.Confirm)
private val ConveyFidelityDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite)

/** State holder for [ConveyFidelity]. `0f` = raw source, `1f` = rendered artifact. */
@Stable
class ConveyFidelityState(initial: Float = 1f) {
    var fidelity by mutableFloatStateOf(initial.coerceIn(0f, 1f))
        private set

    val isRaw: Boolean get() = fidelity < 0.5f

    fun adjustTo(value: Float) {
        fidelity = value.coerceIn(0f, 1f)
    }

    fun toggle() {
        fidelity = if (isRaw) 1f else 0f
    }
}

/** Remembers a [ConveyFidelityState] across recompositions. */
@Composable
fun rememberConveyFidelityState(initial: Float = 1f): ConveyFidelityState =
    remember(initial) { ConveyFidelityState(initial) }

/**
 * Morphs smoothly in place between [raw] and [rendered] representations based on [state.fidelity].
 */
@Composable
fun ConveyFidelity(
    state: ConveyFidelityState,
    raw: @Composable () -> Unit,
    rendered: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .conveyEmploymentOf(
                declared = ConveyFidelityDeclaredJobs,
                derived = ConveyFidelityDerivedJobs,
                ambient = false,
            )
            .clip(shape)
            .border(1.dp, LocalContentColor.current.copy(alpha = 0.22f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (state.isRaw) "Raw · tap for Rendered" else "Rendered · tap for Raw",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable { state.toggle() }
                    .semantics {
                        role = Role.Button
                        contentDescription = if (state.isRaw) "Switch to rendered view" else "Switch to raw view"
                    },
            )
        }
        AnimatedContent(targetState = state.isRaw, label = "conveyFidelityMorph") { showRaw ->
            if (showRaw) raw() else rendered()
        }
    }
}
