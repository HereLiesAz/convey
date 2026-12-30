package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.rememberConveyMotionPolicy
import kotlin.math.hypot
import kotlin.math.max

/*
 * ConveyNucleation — solves mode blindness and accidental mode switches using supercooling
 * nucleation (`hysteresis | phase_transition`).
 *
 * Entering a mode requires a deliberate nucleation point (the exact Subject touched), from which
 * a visible phase-transition front sweeps outward across every pixel of the participating surface.
 * Leaving the mode obeys hysteresis: a partial melt below [ConveyNucleationState.meltThreshold]
 * snaps back into the mode so an accidental graze never drops you out.
 */

/** Everything a nucleation host does (`employment.jobs`). */
val ConveyNucleationJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Separate,
    ConveyJob.Confirm,
    ConveyJob.Interrupt,
    ConveyJob.Locate,
)

private val ConveyNucleationDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Separate, ConveyJob.Confirm, ConveyJob.Interrupt)
private val ConveyNucleationDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Locate)

/** Phase of a [ConveyNucleationState]. */
enum class ConveyNucleationPhase { Liquid, Crystallizing, Solid, Melting }

/**
 * Pure geometry: radius of the phase-transition front originating at [origin] inside [bounds] at
 * progress [t] (`0f..1f`), reaching the farthest corner of [bounds] at `t = 1f`.
 */
fun conveyNucleationRadius(origin: Offset, bounds: Rect, t: Float): Float {
    val p = t.coerceIn(0f, 1f)
    if (p <= 0f) return 0f
    val d1 = hypot(origin.x - bounds.left, origin.y - bounds.top)
    val d2 = hypot(bounds.right - origin.x, origin.y - bounds.top)
    val d3 = hypot(origin.x - bounds.left, bounds.bottom - origin.y)
    val d4 = hypot(bounds.right - origin.x, bounds.bottom - origin.y)
    val maxDist = max(max(d1, d2), max(d3, d4))
    return maxDist * p
}

/**
 * State holder for [ConveyNucleationHost] with built-in hysteresis on exit.
 *
 * @param meltThreshold fraction (`0f..1f`) a melt gesture must cross before the mode actually exits.
 */
@Stable
class ConveyNucleationState<Mode>(
    val meltThreshold: Float = 0.65f,
) {
    init {
        require(meltThreshold in 0.1f..1f) { "meltThreshold must be in 0.1f..1f, was $meltThreshold" }
    }

    var mode by mutableStateOf<Mode?>(null)
        private set

    var phase by mutableStateOf(ConveyNucleationPhase.Liquid)
        private set

    var seedInRoot by mutableStateOf<Offset?>(null)
        private set

    var meltProgress by mutableFloatStateOf(0f)
        private set

    /** True while the surface is crystallized in a mode. */
    val isActive: Boolean get() = mode != null && phase != ConveyNucleationPhase.Liquid

    /** Nucleates [newMode] from [seed] in root coordinates. */
    fun nucleate(newMode: Mode, seed: Offset) {
        mode = newMode
        seedInRoot = seed
        meltProgress = 0f
        phase = ConveyNucleationPhase.Crystallizing
    }

    /** Marks the outward phase front complete. */
    fun finishCrystallizing() {
        if (phase == ConveyNucleationPhase.Crystallizing) {
            phase = ConveyNucleationPhase.Solid
        }
    }

    /**
     * Advances a melt gesture (`0f..1f`). Returns `true` only once [fraction] crosses
     * [meltThreshold], committing the exit back to [ConveyNucleationPhase.Liquid].
     */
    fun pullMelt(fraction: Float): Boolean {
        if (phase == ConveyNucleationPhase.Liquid) return false
        val clamped = fraction.coerceIn(0f, 1f)
        meltProgress = clamped
        return if (clamped >= meltThreshold) {
            mode = null
            seedInRoot = null
            meltProgress = 0f
            phase = ConveyNucleationPhase.Liquid
            true
        } else {
            phase = ConveyNucleationPhase.Melting
            false
        }
    }

    /** Releases a partial melt below [meltThreshold], snapping back to [ConveyNucleationPhase.Solid]. */
    fun cancelMelt() {
        if (phase == ConveyNucleationPhase.Melting) {
            meltProgress = 0f
            phase = ConveyNucleationPhase.Solid
        }
    }

    /** Explicit immediate exit (e.g., Escape key). */
    fun meltImmediately() {
        mode = null
        seedInRoot = null
        meltProgress = 0f
        phase = ConveyNucleationPhase.Liquid
    }
}

/** Remembers a [ConveyNucleationState] across recompositions. */
@Composable
fun <Mode> rememberConveyNucleationState(meltThreshold: Float = 0.65f): ConveyNucleationState<Mode> =
    remember(meltThreshold) { ConveyNucleationState(meltThreshold) }

/**
 * Surface host for [ConveyNucleationState]. Sweeps a visible phase-transition front outward from
 * the nucleation seed across every pixel of the host and announces mode entry/exit in a polite
 * live region.
 */
@Composable
fun <Mode> ConveyNucleationHost(
    state: ConveyNucleationState<Mode>,
    modifier: Modifier = Modifier,
    modeLabel: (Mode) -> String = { it.toString() },
    content: @Composable BoxScope.() -> Unit,
) {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val frontProgress = remember { Animatable(0f) }
    var hostBounds by remember { mutableStateOf<Rect?>(null) }
    val tint = LocalConveyStyle.current.palette.primary

    LaunchedEffect(state.phase, policy) {
        when (state.phase) {
            ConveyNucleationPhase.Crystallizing -> {
                if (policy == ConveyMotionPolicy.Rest) {
                    frontProgress.snapTo(1f)
                } else {
                    frontProgress.snapTo(0f)
                    frontProgress.animateTo(1f, grammar["reveal"])
                }
                state.finishCrystallizing()
            }
            ConveyNucleationPhase.Liquid -> {
                frontProgress.snapTo(0f)
            }
            else -> Unit
        }
    }

    val activeMode = state.mode
    val announcement = if (activeMode != null) {
        "Entered ${modeLabel(activeMode)} mode"
    } else {
        ""
    }

    Box(
        modifier = modifier
            .then(
                // Without a mode this is only where one can start, and it does nothing yet.
                if (activeMode != null) {
                    Modifier.conveyEmploymentOf(
                        declared = ConveyNucleationDeclaredJobs,
                        derived = ConveyNucleationDerivedJobs,
                        ambient = false,
                    )
                } else {
                    Modifier
                },
            )
            .conveyJobEvidence(
                when (state.phase) {
                    ConveyNucleationPhase.Solid -> setOf(ConveyJob.Confirm)
                    ConveyNucleationPhase.Melting -> setOf(ConveyJob.Interrupt)
                    else -> emptySet()
                },
            )
            .onGloballyPositioned { coords ->
                hostBounds = coords.boundsInRoot()
            }
            .then(
                if (state.phase == ConveyNucleationPhase.Solid || state.phase == ConveyNucleationPhase.Melting) {
                    Modifier.border(2.dp, tint.copy(alpha = 1f - state.meltProgress * 0.6f))
                } else {
                    Modifier
                },
            ),
    ) {
        content()

        if (announcement.isNotEmpty()) {
            Box(
                Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                },
            )
        }

        val hb = hostBounds
        val seed = state.seedInRoot
        if (hb != null && seed != null && state.phase != ConveyNucleationPhase.Liquid) {
            val localSeed = seed - hb.topLeft
            val localBounds = Rect(0f, 0f, hb.width, hb.height)
            val radius = conveyNucleationRadius(localSeed, localBounds, frontProgress.value)
            val alpha = (0.08f * (1f - state.meltProgress)).coerceIn(0f, 0.08f)
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    color = tint.copy(alpha = alpha),
                    radius = radius,
                    center = localSeed,
                )
                if (state.phase == ConveyNucleationPhase.Crystallizing) {
                    drawCircle(
                        color = tint.copy(alpha = 0.6f),
                        radius = radius,
                        center = localSeed,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }
    }
}
