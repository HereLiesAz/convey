package compose.conveyance.foundation

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * ConveySweep — Triage <-> Deep Work posture shift for Master-Detail surfaces.
 *
 * Built directly on [ConveyNucleationHost]: one surface serves both high-throughput Triage
 * (compact rows, direct-sweep actions, zero editing chrome) and focused Deep work (generous
 * spacing, full inline editing, zero triage chrome) with a visible phase transition between them.
 */

/** The two operational postures of a [ConveySweep] surface. */
enum class ConveyPosture {
    /** High-throughput clearing: compact rows, direct actions, no editing chrome. */
    Triage,

    /** Focused reading and editing: generous spacing, full detail, no triage chrome. */
    Deep,
}

/** Derived layout spacing for [posture]. */
fun conveySweepRowPadding(posture: ConveyPosture): Dp = when (posture) {
    ConveyPosture.Triage -> 6.dp
    ConveyPosture.Deep -> 16.dp
}

/** State holder for [ConveySweep]. */
@Stable
class ConveySweepState(
    initialPosture: ConveyPosture = ConveyPosture.Deep,
) {
    val nucleation: ConveyNucleationState<ConveyPosture> = ConveyNucleationState()

    var posture by mutableStateOf(initialPosture)
        private set

    /** Shifts the surface to [target], nucleating a phase front from [seedInRoot]. */
    fun shiftTo(target: ConveyPosture, seedInRoot: Offset = Offset.Zero) {
        if (posture == target) return
        posture = target
        if (target == ConveyPosture.Triage) {
            nucleation.nucleate(ConveyPosture.Triage, seedInRoot)
        } else {
            nucleation.meltImmediately()
        }
    }

    /** Toggles between [ConveyPosture.Triage] and [ConveyPosture.Deep]. */
    fun toggle(seedInRoot: Offset = Offset.Zero) {
        val next = if (posture == ConveyPosture.Triage) ConveyPosture.Deep else ConveyPosture.Triage
        shiftTo(next, seedInRoot)
    }
}

/** Remembers a [ConveySweepState] across recompositions. */
@Composable
fun rememberConveySweepState(initialPosture: ConveyPosture = ConveyPosture.Deep): ConveySweepState =
    remember(initialPosture) { ConveySweepState(initialPosture) }

/**
 * Hosts a Master-Detail surface whose rows adapt to [state.posture] (`Triage` vs. `Deep`) with a
 * visible [ConveyNucleationHost] phase transition.
 */
@Composable
fun ConveySweep(
    state: ConveySweepState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(ConveyPosture) -> Unit,
) {
    ConveyNucleationHost(
        state = state.nucleation,
        modifier = modifier,
        modeLabel = { it.name },
    ) {
        content(state.posture)
    }
}
