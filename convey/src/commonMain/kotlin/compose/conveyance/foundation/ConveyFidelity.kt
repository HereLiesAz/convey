package compose.conveyance.foundation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy
import kotlin.math.roundToInt

/*
 * ConveyFidelity — continuous Raw <-> Rendered morph for Authoring / Composition UIs.
 *
 * Replaces Edit-mode vs. Preview-mode tabs: a continuous fidelity value (`0f` raw structure/markup
 * to `1f` finished rendered output) lets you peek under the hood of any block in place without
 * switching tabs or losing cursor position.
 */

/** Everything a fidelity surface does (`employment.jobs`). */
val ConveyFidelityJobs: Set<ConveyJob> = setOf(ConveyJob.Report, ConveyJob.Navigate, ConveyJob.Invite, ConveyJob.Locate)

private val ConveyFidelityDeclaredJobs: Set<ConveyJob> =
setOf(ConveyJob.Report, ConveyJob.Navigate)
private val ConveyFidelityDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite, ConveyJob.Locate)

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
 * Holds [raw] and [rendered] in one place and shows them by [ConveyFidelityState.fidelity]: at `0f` only the source,
 * at `1f` only the artifact, and in between the one dissolving into the other while the box takes the
 * height between theirs. Drive it from a gesture or a slider with [ConveyFidelityState.adjustTo]; the control in the corner goes all
 * the way to the other side.
 *
 * Whichever of the two is more present is the one that can be used and read; the other is only seen.
 * A change that arrives as a jump travels on the grammar's `morph`, and at once where nothing may move.
 */
@Composable
fun ConveyFidelity(
    state: ConveyFidelityState,
    raw: @Composable () -> Unit,
    rendered: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = LocalConveyStyle.current.palette
    val still = !rememberConveyMotionPolicy().allowsMotion
    val shown by animateFloatAsState(
        targetValue = state.fidelity,
        animationSpec = if (still) snap() else LocalConveyGrammar.current["morph"],
        label = "conveyFidelity",
    )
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
            modifier = Modifier
                .align(Alignment.End)
                .clickable(
                    onClickLabel = if (state.isRaw) "Show rendered" else "Show raw",
                    role = Role.Button,
                ) { state.toggle() }
                .semantics(mergeDescendants = true) {
                    stateDescription = if (state.isRaw) "raw" else "rendered"
                },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Both ends are always named, and the ink says how far along it is.
            Text("Raw", fontSize = 11.sp, color = lerp(palette.primary, palette.onSurfaceVariant, shown.coerceIn(0f, 1f)))
            Text("Rendered", fontSize = 11.sp, color = lerp(palette.onSurfaceVariant, palette.primary, shown.coerceIn(0f, 1f)))
        }
        Layout(
            content = {
                FidelityLayer(presence = { 1f - shown }, live = state.isRaw, content = raw)
                FidelityLayer(presence = { shown }, live = !state.isRaw, content = rendered)
                // Between the two: a press that misses the live one stops here and not in what is only seen.
                // It is not consumed, so a page this sits on still scrolls from anywhere on it.
                Box(Modifier.pointerInput(Unit) { })
            },
            modifier = Modifier.fillMaxWidth().clipToBounds(),
        ) { measurables, constraints ->
            val (from, to) = measurables.take(2).map { it.measure(constraints.copy(minHeight = 0)) }
            val f = shown.coerceIn(0f, 1f)
            val height = (from.height + (to.height - from.height) * f).roundToInt()
            val width = maxOf(from.width, to.width)
            val shield = measurables[2].measure(Constraints.fixed(width, maxOf(from.height, to.height)))
            layout(width, constraints.constrainHeight(height)) {
                // The live one is on top, or a press meant for it would land on the one fading out.
                from.placeRelative(0, 0, zIndex = if (state.isRaw) 2f else 0f)
                shield.placeRelative(0, 0, zIndex = 1f)
                to.placeRelative(0, 0, zIndex = if (state.isRaw) 0f else 2f)
            }
        }
    }
}

/** One side of a [ConveyFidelity]: as opaque as it is present, and out of reach while it is not [live]. */
@Composable
private fun FidelityLayer(presence: () -> Float, live: Boolean, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = presence().coerceIn(0f, 1f) }
            .then(
                if (live) {
                    Modifier
                } else {
                    Modifier.clearAndSetSemantics { }.focusProperties { canFocus = false }
                },
            ),
    ) { content() }
}
