package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.rememberConveyMotionPolicy
import kotlin.math.roundToInt

/*
 * ConveyProse — living, touchable sentences that replace wizards, rule builders, and filter
 * dialogs.
 *
 * Example:
 *   "Send  [$450]  to  [Maya]  every  [Friday]  ."
 *
 * Every noun slot is a live Subject (cyclable [ConveyProseToken.Choice] or horizontally scrubbable
 * [ConveyProseToken.Quantity]), persistently marked per `text.act-decoration`, and the verb
 * ([ConveyProseToken.Action]) is a live Act carrying in-place `Yield`, `confirm`, or `refuse`.
 */

/** Everything a living prose sentence does (`employment.jobs`). */
val ConveyProseJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Progress,
    ConveyJob.Confirm,
    ConveyJob.Invite,
    ConveyJob.Identify,
)

private val ConveyProseDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Progress, ConveyJob.Confirm)
private val ConveyProseDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify)

/** One token inside a [ConveyProse] sentence. */
@Immutable
sealed class ConveyProseToken {
    /** Plain, non-interactive prose text. */
    data class Literal(val text: String) : ConveyProseToken()

    /** A cyclable Subject noun inside the sentence; tapping advances to the next option. */
    data class Choice(
        val id: String,
        val options: List<String>,
        val selectedIndex: Int,
        val onSelect: (Int) -> Unit,
    ) : ConveyProseToken() {
        init {
            require(options.isNotEmpty()) { "Choice '$id' must have at least one option" }
        }

        val currentLabel: String
            get() = options[selectedIndex.coerceIn(0, options.lastIndex)]

        fun nextIndex(): Int = (selectedIndex + 1) % options.size
    }

    /** A horizontally scrubbable numeric Subject inside the sentence. */
    data class Quantity(
        val id: String,
        val value: Float,
        val range: ClosedFloatingPointRange<Float>,
        val step: Float = 1f,
        val format: (Float) -> String = { it.roundToInt().toString() },
        val onChange: (Float) -> Unit,
    ) : ConveyProseToken() {
        init {
            require(step > 0f) { "Quantity '$id' step must be positive, was $step" }
        }

        val formatted: String get() = format(value.coerceIn(range.start, range.endInclusive))
    }

    /** The live verb Act inside the sentence, rendering its own Yield/Success/Failure in place. */
    data class Action(
        val id: String,
        val label: String,
        val phase: ConveyOfferPhase = ConveyOfferPhase.Invite,
        val onInvoke: () -> Unit,
    ) : ConveyProseToken()
}

/** Pure math: steps a [ConveyProseToken.Quantity] by [deltaSteps], snapped and clamped to range. */
fun conveyProseStepQuantity(
    current: Float,
    deltaSteps: Int,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
): Float {
    val raw = current + deltaSteps * step
    val snapped = ((raw - range.start) / step).roundToInt() * step + range.start
    return snapped.coerceIn(range.start, range.endInclusive)
}

/** Whether pressing the sentence's verb runs it: not while it is already running, and not once it has succeeded. */
internal fun conveyProseActionAccepts(phase: ConveyOfferPhase): Boolean =
    phase != ConveyOfferPhase.Progress && phase != ConveyOfferPhase.Success

/** Renders a [ConveyProse] token list as a single plain-text sentence (`access.semantic-layer`). */
fun conveyProsePlainText(tokens: List<ConveyProseToken>): String =
    tokens.joinToString(" ") { token ->
        when (token) {
            is ConveyProseToken.Literal -> token.text.trim()
            is ConveyProseToken.Choice -> token.currentLabel
            is ConveyProseToken.Quantity -> token.formatted
            is ConveyProseToken.Action -> token.label
        }
    }.replace("  ", " ").trim()

/**
 * Renders an executable living sentence whose noun tokens can be cycled or scrubbed in place and
 * whose verb token executes directly.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConveyProse(
    tokens: List<ConveyProseToken>,
    modifier: Modifier = Modifier,
) {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val density = LocalDensity.current
    val stepPx = with(density) { 18.dp.toPx() }
    val shakeAmpPx = with(density) { 5.dp.toPx() }
    val sentence = conveyProsePlainText(tokens)

    FlowRow(
        modifier = modifier
            .conveyEmploymentOf(
                declared = ConveyProseDeclaredJobs,
                derived = ConveyProseDerivedJobs,
                ambient = false,
            )
            .conveyJobEvidence(
                tokens.filterIsInstance<ConveyProseToken.Action>()
                    .flatMapTo(mutableSetOf()) { conveyOfferEvidence(it.phase, canInterrupt = false) },
            )
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = sentence
            },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        tokens.forEach { token ->
            when (token) {
                is ConveyProseToken.Literal -> {
                    Text(
                        text = token.text,
                        fontSize = 18.sp,
                    )
                }
                is ConveyProseToken.Choice -> {
                    Text(
                        text = token.currentLabel,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        color = LocalConveyStyle.current.palette.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClickLabel = "Change") { token.onSelect(token.nextIndex()) }
                            .semantics {
                                role = Role.Button
                                contentDescription = token.currentLabel
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                is ConveyProseToken.Quantity -> {
                    val latest by rememberUpdatedState(token)
                    Text(
                        text = token.formatted,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        textDecoration = TextDecoration.Underline,
                        color = LocalConveyStyle.current.palette.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClickLabel = "More") {
                                token.onChange(conveyProseStepQuantity(token.value, 1, token.range, token.step))
                            }
                            .pointerInput(token.id, stepPx) {
                                // Not keyed on the value: every step changes it, and a restarted
                                // detector would drop the drag that is still under the finger.
                                var accum = 0f
                                var value = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        accum = 0f
                                        value = latest.value
                                    },
                                    onDragEnd = { accum = 0f },
                                    onDragCancel = { accum = 0f },
                                ) { change, dragAmount ->
                                    change.consume()
                                    accum += dragAmount
                                    val steps = (accum / stepPx).toInt()
                                    if (steps != 0) {
                                        accum -= steps * stepPx
                                        val next = conveyProseStepQuantity(value, steps, latest.range, latest.step)
                                        if (next != value) {
                                            value = next
                                            latest.onChange(next)
                                        }
                                    }
                                }
                            }
                            .semantics {
                                contentDescription = token.id
                                stateDescription = token.formatted
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    current = token.value.coerceIn(token.range.start, token.range.endInclusive),
                                    range = token.range,
                                )
                                setProgress { target ->
                                    val steps = ((target - latest.value) / latest.step).roundToInt()
                                    val next = conveyProseStepQuantity(latest.value, steps, latest.range, latest.step)
                                    (next != latest.value).also { if (it) latest.onChange(next) }
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
                is ConveyProseToken.Action -> {
                    val shake = remember(token.id) { Animatable(0f) }
                    LaunchedEffect(token.phase) {
                        if (token.phase == ConveyOfferPhase.Failure && policy != ConveyMotionPolicy.Rest) {
                            shake.playRefuseShake(grammar)
                        }
                    }
                    val shape = RoundedCornerShape(10.dp)
                    val yieldState = if (token.phase == ConveyOfferPhase.Progress) {
                        ConveyYield.Indeterminate()
                    } else {
                        ConveyYield.Idle
                    }
                    val borderColor = when (token.phase) {
                        ConveyOfferPhase.Failure -> LocalConveyStyle.current.palette.error
                        ConveyOfferPhase.Success -> LocalConveyStyle.current.palette.primary
                        else -> LocalContentColor.current.copy(alpha = 0.35f)
                    }
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationX = conveyRefuseShakeOffset(shake.value, shakeAmpPx)
                            }
                            .clip(shape)
                            .border(1.dp, borderColor, shape)
                            .conveyYield(yieldState, shape = shape)
                            .clickable { if (conveyProseActionAccepts(token.phase)) token.onInvoke() }
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = token.label
                                stateDescription = token.phase.name.lowercase()
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = token.label,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}
