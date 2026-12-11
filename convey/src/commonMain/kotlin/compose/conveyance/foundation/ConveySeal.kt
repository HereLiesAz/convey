package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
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
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.HapticVoice
import com.hereliesaz.conveyance.Weight
import compose.conveyance.ConveyJob
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyHaptics
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * ConveySeal — inertia-derived commitment gesture for Multi-Step Commitment UIs.
 *
 * Replaces "Are you sure?" modals and accidental 1-tap submits: derives its physical resistance
 * directly from conveyance-core's [Act.weight] and [Act.reversible] (`weight.inertia`):
 * - Light: 0 ms (crisp tap)
 * - Medium: 450 ms press
 * - Heavy (reversible): 900 ms press
 * - Heavy (irreversible): 1600 ms press
 */

/** Everything a commitment seal does (`employment.jobs`). */
val ConveySealJobs: Set<ConveyJob> = setOf(
    ConveyJob.Confirm,
    ConveyJob.Warn,
    ConveyJob.Progress,
    ConveyJob.Interrupt,
    ConveyJob.Invite,
)

private val ConveySealDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Confirm, ConveyJob.Warn, ConveyJob.Progress, ConveyJob.Interrupt)
private val ConveySealDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite)

/**
 * Derives the hold duration in milliseconds required to seal [act] from its inertia [Weight] and
 * reversibility (`weight.inertia`, `reversibility.irreversible-opt-out`).
 */
fun conveySealDurationMillis(act: Act): Long = when (act.weight) {
    Weight.Light -> 0L
    Weight.Medium -> 450L
    Weight.Heavy -> if (act.reversible) 900L else 1600L
}

/** State holder for [ConveySeal]. */
@Stable
class ConveySealState {
    var progress by mutableFloatStateOf(0f)
        private set

    var sealed by mutableStateOf(false)
        private set

    fun updateProgress(fraction: Float) {
        progress = fraction.coerceIn(0f, 1f)
    }

    fun markSealed() {
        progress = 1f
        sealed = true
    }

    fun cancel() {
        if (!sealed) progress = 0f
    }

    fun reset() {
        progress = 0f
        sealed = false
    }
}

/** Remembers a [ConveySealState] across recompositions. */
@Composable
fun rememberConveySealState(): ConveySealState = remember { ConveySealState() }

/**
 * Commitment control whose physical press duration is derived from [act].
 */
@Composable
fun ConveySeal(
    act: Act,
    label: String,
    state: ConveySealState,
    onSeal: (Act) -> Unit,
    modifier: Modifier = Modifier,
) {
    val holdMs = conveySealDurationMillis(act)
    val haptics = rememberConveyHaptics()
    val scope = rememberCoroutineScope()
    var holdJob by remember { mutableStateOf<Job?>(null) }
    val shape = RoundedCornerShape(12.dp)
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    val border = MaterialTheme.colorScheme.primary

    val animatedProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = state.progress,
        animationSpec = compose.conveyance.LocalConveyGrammar.current["confirm"],
        label = "conveySealProgress",
    )

    Box(
        modifier = modifier
            .conveyEmploymentOf(
                declared = ConveySealDeclaredJobs,
                derived = ConveySealDerivedJobs,
                ambient = false,
            )
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .drawBehind {
                if (animatedProgress > 0f) {
                    drawRect(
                        color = fill,
                        topLeft = Offset.Zero,
                        size = Size(size.width * animatedProgress, size.height),
                    )
                }
            }
            .border(1.dp, border, shape)
            .then(
                if (holdMs == 0L) {
                    Modifier.clickable(enabled = !state.sealed) {
                        state.markSealed()
                        haptics.speak(HapticVoice.Commit, act)
                        onSeal(act)
                    }
                } else {
                    Modifier.pointerInput(act, holdMs, state.sealed) {
                        detectTapGestures(
                            onPress = {
                                if (state.sealed) return@detectTapGestures
                                holdJob?.cancel()
                                holdJob = scope.launch {
                                    val stepMs = 30L
                                    var elapsed = 0L
                                    while (elapsed < holdMs) {
                                        delay(stepMs)
                                        elapsed += stepMs
                                        state.updateProgress(elapsed.toFloat() / holdMs.toFloat())
                                    }
                                    state.markSealed()
                                    haptics.speak(HapticVoice.Commit, act)
                                    onSeal(act)
                                }
                                tryAwaitRelease()
                                holdJob?.cancel()
                                if (!state.sealed) state.cancel()
                            },
                        )
                    }
                },
            )
            .semantics(mergeDescendants = true) {
                role = Role.Button
                liveRegion = LiveRegionMode.Polite
                contentDescription = if (holdMs == 0L) label else "$label, hold to seal"
                stateDescription = if (state.sealed) "sealed" else "ready"
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (state.sealed) "$label · Sealed" else label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
