package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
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
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyEscortIdentity
import compose.conveyance.forAct
import compose.conveyance.rememberConveyHaptics
import compose.conveyance.tokens.ConveySize
import kotlinx.coroutines.Job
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

/** What a seal says about itself, published as its `stateDescription`. */
internal fun conveySealStateDescription(sealed: Boolean, sealing: Boolean, unmetGate: String?): String = when {
    sealed -> "sealed"
    unmetGate != null -> "needs $unmetGate"
    sealing -> "sealing"
    else -> "ready"
}

/** What activating a seal does, for assistive technology: the `onClick` label. Null when it does nothing. */
internal fun conveySealActionLabel(label: String, sealed: Boolean, sealing: Boolean, holds: Boolean): String? = when {
    sealed -> null
    sealing -> "stop"
    holds -> "begin: $label"
    else -> label
}

/**
 * Commitment control whose physical press duration is derived from [act].
 *
 * - **Pointer:** a [Weight.Light] act seals on a tap. A heavier one fills while it is held and seals
 *   when full; letting go early springs the fill back and nothing has happened.
 * - **Keyboard:** Enter and Space do the same, held the same length of time.
 * - **Assistive technology:** a screen reader cannot hold, so its activation starts the fill, which
 *   then runs by itself for the act's own length; activating again before it is full stops it. The
 *   weight of the act and the chance to back out are kept, whoever is asking.
 *
 * An unmet gate in [Act.requires] refuses: one shake, then an escort to the gate's `livesAt`, as
 * [ConveyOffer] does. A sealed control does nothing when pressed and says so; it is not marked disabled.
 *
 * @param registry Where gate locations are looked up.
 */
@Composable
fun ConveySeal(
    act: Act,
    label: String,
    state: ConveySealState,
    onSeal: (Act) -> Unit,
    modifier: Modifier = Modifier,
    registry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
) {
    val holdMs = conveySealDurationMillis(act)
    val haptics = rememberConveyHaptics()
    val scope = rememberCoroutineScope()
    val ambient = LocalConveyGrammar.current
    val grammar = remember(ambient, act.weight, act.reversible) { ambient.forAct(act) }
    val style = LocalConveyStyle.current
    val palette = style.palette
    val shape = style.shape.control
    val fill = palette.primary.copy(alpha = 0.28f)

    val shake = remember { Animatable(0f) }
    val shakePx = with(LocalDensity.current) { RefuseShakeAmplitude.toPx() }
    var job by remember { mutableStateOf<Job?>(null) }
    var keyHeld by remember { mutableStateOf(false) }
    val sealing = job != null && !state.sealed

    val animatedProgress by animateFloatAsState(
        targetValue = state.progress,
        animationSpec = grammar["confirm"],
        label = "conveySealProgress",
    )

    val commit by rememberUpdatedState {
        state.markSealed()
        haptics.speak(HapticVoice.Commit, act)
        onSeal(act)
    }

    /** Whether the act may go ahead; when it may not, refuses and escorts. */
    fun admitted(): Boolean {
        val gating = actOfferGating(act)
        if (gating.satisfied) return true
        scope.launch {
            shake.playRefuseShake(grammar, shakePx)
            gating.escortTo?.let { registry.escortTo(it) }
        }
        return false
    }

    fun release() {
        job?.cancel()
        job = null
        state.cancel()
    }

    fun begin() {
        if (state.sealed || job != null || !admitted()) return
        if (holdMs == 0L) {
            commit()
            return
        }
        job = scope.launch {
            val start = withFrameMillis { it }
            var elapsed = 0L
            while (elapsed < holdMs) {
                elapsed = withFrameMillis { it } - start
                state.updateProgress(elapsed.toFloat() / holdMs.toFloat())
            }
            job = null
            // A gate can close while the finger is down.
            if (act.blockingGate() == null) commit() else state.cancel()
        }
    }

    // A hold is for the act it began on, and does not outlive the control.
    DisposableEffect(act.id, state) {
        onDispose {
            job?.cancel()
            job = null
            state.cancel()
        }
    }

    val beginNow by rememberUpdatedState(::begin)
    val releaseNow by rememberUpdatedState(::release)

    Box(
        modifier = modifier
            .conveyEmploymentOf(
                declared = ConveySealDeclaredJobs,
                derived = ConveySealDerivedJobs,
                ambient = false,
            )
            .graphicsLayer { translationX = shake.value }
            .defaultMinSize(minHeight = ConveySize.Component.MinTouchTarget)
            .clip(shape)
            .background(palette.surfaceContainerHigh)
            .drawBehind {
                if (animatedProgress > 0f) {
                    drawRect(
                        color = fill,
                        topLeft = Offset.Zero,
                        size = Size(size.width * animatedProgress, size.height),
                    )
                }
            }
            .border(1.dp, palette.primary, shape)
            .conveyFocusRing(shape = shape, color = palette.onSurface, grammar = grammar)
            .pointerInput(holdMs == 0L) {
                if (holdMs == 0L) {
                    detectTapGestures(onTap = { beginNow() })
                } else {
                    detectTapGestures(
                        onPress = {
                            beginNow()
                            try {
                                tryAwaitRelease()
                            } finally {
                                releaseNow()
                            }
                        },
                    )
                }
            }
            .onKeyEvent { event ->
                val activates = event.key == Key.Enter || event.key == Key.NumPadEnter || event.key == Key.Spacebar
                when {
                    !activates -> false
                    event.type == KeyEventType.KeyDown -> {
                        if (!keyHeld) {
                            keyHeld = true
                            begin()
                        }
                        true
                    }
                    event.type == KeyEventType.KeyUp -> {
                        keyHeld = false
                        release()
                        true
                    }
                    else -> false
                }
            }
            .onFocusChanged {
                // The key's release goes wherever focus went, so a hold must not run on without it.
                if (!it.isFocused && keyHeld) {
                    keyHeld = false
                    release()
                }
            }
            .focusable()
            .semantics(mergeDescendants = true) {
                role = Role.Button
                liveRegion = LiveRegionMode.Polite
                contentDescription = label
                stateDescription = conveySealStateDescription(state.sealed, sealing, act.blockingGate()?.conveyEscortIdentity)
                conveySealActionLabel(label, state.sealed, sealing, holds = holdMs > 0L)?.let { action ->
                    onClick(label = action) {
                        if (sealing) release() else begin()
                        true
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (state.sealed) "$label · Sealed" else label,
            color = palette.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
