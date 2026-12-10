package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The framework's replacement for disabled "Resend code (47s)" countdown buttons and
 * "Rate limit exceeded — try again later" toasts.
 *
 * Implements `gate.gated-vs-dead` and `one-element.per-element`: a rate limit or cooldown is not
 * a Gate (there is no field the person can go fill out) and not a permanent corpse — it is
 * temporarily spent and recovering. Pressing while recovering either reveals the exact remaining
 * time on a `refuse` shake, or (when `latchable = true`) buffers the person's intent so the Act
 * fires automatically the instant recovery completes.
 */

/** Everything a recoil control does (`employment.jobs`). */
val ConveyRecoilJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Warn,
    ConveyJob.Confirm,
    ConveyJob.Interrupt,
    ConveyJob.Invite,
)

private val ConveyRecoilDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Warn, ConveyJob.Confirm, ConveyJob.Interrupt)
private val ConveyRecoilDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite)

/** Where a recoiling control is. */
enum class ConveyRecoilPhase {
    /** Recovered and ready to fire immediately. */
    Ready,

    /** Spent and recovering back toward [Ready]. */
    Recovering,

    /** Spent, recovering, and input-buffered to fire automatically when recovery completes. */
    Latched,
}

/** Pure recovery fraction (`0f` just fired -> `1f` recovered). */
fun conveyRecoilProgress(remainingMillis: Long, totalMillis: Long): Float {
    if (totalMillis <= 0L) return 1f
    val clamped = remainingMillis.coerceIn(0L, totalMillis)
    return 1f - (clamped.toFloat() / totalMillis.toFloat())
}

/** Deterministic screen-reader state description (`access.semantic-layer`). */
fun conveyRecoilStateDescription(phase: ConveyRecoilPhase, remainingMillis: Long): String = when (phase) {
    ConveyRecoilPhase.Ready -> "ready"
    ConveyRecoilPhase.Recovering -> "recovering, ${conveySecondsText(remainingMillis)} remaining"
    ConveyRecoilPhase.Latched -> "queued, fires in ${conveySecondsText(remainingMillis)}. Press to cancel"
}

/** State holder for [ConveyRecoil]. */
@Stable
class ConveyRecoilState {
    var phase by mutableStateOf(ConveyRecoilPhase.Ready)
        private set

    var totalMillis by mutableLongStateOf(0L)
        private set

    var remainingMillis by mutableLongStateOf(0L)
        private set

    /** Recovery fraction in `0f..1f`. */
    val progress: Float
        get() = conveyRecoilProgress(remainingMillis, totalMillis)

    /** Begins a cooldown of [durationMillis]. Zero or negative leaves the control [Ready]. */
    fun recoil(durationMillis: Long) {
        if (durationMillis <= 0L) {
            reset()
            return
        }
        totalMillis = durationMillis
        remainingMillis = durationMillis
        phase = ConveyRecoilPhase.Recovering
    }

    /** Buffers intent while recovering so [ConveyRecoil] fires automatically at `0 ms`. */
    fun latch() {
        if (phase == ConveyRecoilPhase.Recovering) {
            phase = ConveyRecoilPhase.Latched
        }
    }

    /** Cancels a buffered latch without losing recovery progress. */
    fun unlatch() {
        if (phase == ConveyRecoilPhase.Latched) {
            phase = ConveyRecoilPhase.Recovering
        }
    }

    /**
     * Advances the recovery clock by [elapsedMillis]. Returns `true` if a [ConveyRecoilPhase.Latched]
     * press just completed recovery and should now fire.
     */
    fun tick(elapsedMillis: Long): Boolean {
        if (phase == ConveyRecoilPhase.Ready || elapsedMillis <= 0L) return false
        val next = (remainingMillis - elapsedMillis).coerceAtLeast(0L)
        remainingMillis = next
        if (next == 0L) {
            val shouldFire = phase == ConveyRecoilPhase.Latched
            phase = ConveyRecoilPhase.Ready
            totalMillis = 0L
            return shouldFire
        }
        return false
    }

    /** Immediately returns to [ConveyRecoilPhase.Ready]. */
    fun reset() {
        phase = ConveyRecoilPhase.Ready
        totalMillis = 0L
        remainingMillis = 0L
    }
}

/** Remembers a [ConveyRecoilState] across recompositions. */
@Composable
fun rememberConveyRecoilState(): ConveyRecoilState = remember { ConveyRecoilState() }

/**
 * A control that recoils after firing and recovers silently in place.
 *
 * @param latchable when true, pressing while recovering latches intent (a leading-edge notch) and
 *   automatically invokes [onFire] when recovery finishes; pressing again unlatches. When false,
 *   pressing while recovering plays a `refuse` shake and momentarily shows the remaining seconds.
 */
@Composable
fun ConveyRecoil(
    state: ConveyRecoilState,
    onFire: () -> Unit,
    modifier: Modifier = Modifier,
    latchable: Boolean = true,
    shape: Shape = RoundedCornerShape(12.dp),
    content: @Composable (ConveyRecoilPhase) -> Unit,
) {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val shake = remember { Animatable(0f) }
    val shakeAmpPx = with(density) { 5.dp.toPx() }
    var showInquiry by remember { mutableStateOf(false) }

    // Drive recovery clock: smooth under Full, 1 s steps under Economy/Rest.
    LaunchedEffect(state.phase, policy) {
        if (state.phase == ConveyRecoilPhase.Ready) {
            showInquiry = false
            return@LaunchedEffect
        }
        val stepMs = if (policy == ConveyMotionPolicy.Full) 50L else 1000L
        while (state.phase != ConveyRecoilPhase.Ready) {
            delay(stepMs)
            val shouldFire = state.tick(stepMs)
            if (shouldFire) {
                onFire()
                break
            }
        }
    }

    val targetScale = if (state.phase == ConveyRecoilPhase.Ready || policy == ConveyMotionPolicy.Rest) {
        1f
    } else {
        0.97f + 0.03f * state.progress
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = grammar["confirm"],
        label = "conveyRecoilScale",
    )

    val depletedColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val latchColor = MaterialTheme.colorScheme.primary
    val stateDesc = conveyRecoilStateDescription(state.phase, state.remainingMillis)

    Box(
        modifier = modifier
            .conveyEmploymentOf(
                declared = ConveyRecoilDeclaredJobs,
                derived = ConveyRecoilDerivedJobs,
                ambient = false,
            )
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = conveyRefuseShakeOffset(shake.value, shakeAmpPx)
            }
            .clip(shape)
            .drawBehind {
                if (state.phase != ConveyRecoilPhase.Ready) {
                    val remainingFrac = 1f - state.progress
                    val w = size.width * remainingFrac
                    drawRect(
                        color = depletedColor,
                        topLeft = Offset(size.width - w, 0f),
                        size = Size(w, size.height),
                    )
                }
                if (state.phase == ConveyRecoilPhase.Latched) {
                    drawRect(
                        color = latchColor,
                        topLeft = Offset.Zero,
                        size = Size(4.dp.toPx(), size.height),
                    )
                }
            }
            .clickable {
                when (state.phase) {
                    ConveyRecoilPhase.Ready -> onFire()
                    ConveyRecoilPhase.Recovering -> {
                        if (latchable) {
                            state.latch()
                        } else {
                            showInquiry = true
                            if (policy != ConveyMotionPolicy.Rest) {
                                scope.launch { shake.playRefuseShake(grammar) }
                            }
                        }
                    }
                    ConveyRecoilPhase.Latched -> state.unlatch()
                }
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = stateDesc
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            content(state.phase)
            if (showInquiry && state.phase == ConveyRecoilPhase.Recovering) {
                Text(
                    text = " · ${conveySecondsText(state.remainingMillis)}",
                    fontSize = 12.sp,
                    modifier = Modifier.semantics {
                        contentDescription = conveySecondsText(state.remainingMillis)
                    },
                )
            }
        }
    }
}
