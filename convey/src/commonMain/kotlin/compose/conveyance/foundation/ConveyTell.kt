package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyPracticeRegistry
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyPracticeRegistry
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.decayed
import kotlinx.coroutines.delay
import kotlin.math.pow

/** The direction of the gesture a [ConveyTell] teaches. "End" and "Start" follow the layout direction. */
enum class ConveyTellGesture {
    /** A swipe toward the end edge (right in left-to-right layouts). */
    SwipeEnd,

    /** A swipe toward the start edge (left in left-to-right layouts). */
    SwipeStart,

    /** A swipe down. */
    SwipeDown,

    /** A swipe up. */
    SwipeUp,
}

/**
 * Teaches a gesture, then stops. This is the `tell` meaning (*you can do this*) as a wrapper: a
 * ghost finger drags across [content] in the gesture's direction while [content] itself leans a
 * little the same way, once, then once more. Each time the gesture is genuinely used the tell is
 * shorter, and after [silenceAfter] uses it never plays again. It replaces the coach mark, the
 * "swipe to archive" hint text that is there forever, and the onboarding overlay.
 *
 * It builds on the library's practice machinery rather than keeping its own count:
 * [ConveyPracticeRegistry] remembers how often [practiceKey] was used (so a session, or an
 * app's own persistence through `seed`, can carry it), and the pulse is the grammar's `tell`
 * spec shortened by [decayed], the same transform practice-decay uses elsewhere. What this adds
 * is only what the existing pieces lack: [compose.conveyance.ConveyAffordance.SwipeHint] nudges once with hard-coded
 * springs instead of the `tell` meaning and has no decay, and `conveyPracticedAffordance`
 * silences after a single use instead of a configurable number.
 *
 * The wrapper does not detect the gesture, because [content] owns it. It hands [content] a `used`
 * callback; call it from the real handler, not from composition:
 *
 * ```kotlin
 * val archiveState = rememberConveyStateController()
 *
 * ConveyTell(
 *     practiceKey = "inbox.swipeToArchive",
 *     state = archiveState.state,
 *     labels = ConveyLabels(rest = "Swipe to archive"),
 *     gesture = ConveyTellGesture.SwipeEnd,
 * ) { used ->
 *     Row(
 *         Modifier.conveySwipe(onSwipe = { archive(message); used() }),
 *     ) { Text("Swipe to archive") }
 * }
 * ```
 *
 * The tell plays only while [state] is [ConveyState.Rest], [ConveyState.Focused] or
 * [ConveyState.Selected] (the states that accept the act), the practice count is below
 * [silenceAfter], and the grammar's `tell` is not a snap. Under reduced motion `tell` is a snap,
 * so nothing plays at all. A [ConveyState.Blocked] gesture is not taught (it cannot be done yet):
 * the wrapper leans and, with [ConveyState.Refused], shakes through [conveyStateMotion], and
 * [ConveyState.Settled] gives the one overshoot that says the gesture landed.
 *
 * **Accessibility.** The tell is purely visual, so it publishes only text. While teaching, the
 * wrapper's `stateDescription` is [ConveyLabels.rest] (the hint, if any); while
 * [ConveyState.Blocked] or [ConveyState.Refused] it is the reason ([ConveyLabels.blocked], and
 * for Refused [ConveyLabels.refused] first) and the wrapper merges its descendants so the reason
 * is read with the content, and a refusal is announced in a polite live region. Otherwise it adds
 * nothing and [content] keeps whatever semantics it has; offer a non-gesture route to the act
 * (a button or custom action) inside [content]. Verified only by desktop compile and unit tests of
 * the pure logic (see `ConveyTellTest`); the pulse was not looked at on a display.
 *
 * @param practiceKey Identifies this gesture in [registry]. Two wrappers with the same key share one count.
 * @param modifier Applied to the wrapper. It declares the jobs (`employment.jobs`) Invite, Locate, Confirm and Report.
 * @param state The state to render; see above.
 * @param labels The hint (`rest`) and the reasons (`blocked`, `refused`) published to semantics.
 * @param style Tone only: the ghost finger is drawn in `style.tone.accent`.
 * @param grammar Motion vocabulary; the `tell` meaning is the pulse (the other meanings are read
 *   by [conveyStateMotion]).
 * @param gesture Which way the ghost finger and the nudge go.
 * @param repeatCount How many times the pulse plays each time it is due. The spec's default is two.
 * @param decayRate Each recorded use multiplies the pulse's duration by this (default 0.75, so
 *   1.0, 0.75, 0.56 of the full `tell` duration). In `(0, 1]`.
 * @param silenceAfter The number of recorded uses after which the tell never plays. 0 means never.
 * @param registry Where uses are counted. Defaults to the ambient [LocalConveyPracticeRegistry].
 * @param content The thing that owns the gesture; `used` records one genuine use.
 */
@Composable
fun ConveyTell(
    practiceKey: Any,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    gesture: ConveyTellGesture = ConveyTellGesture.SwipeEnd,
    repeatCount: Int = 2,
    decayRate: Float = 0.75f,
    silenceAfter: Int = 3,
    registry: ConveyPracticeRegistry = LocalConveyPracticeRegistry.current,
    content: @Composable (used: () -> Unit) -> Unit,
) {
    require(decayRate > 0f && decayRate <= 1f) { "ConveyTell: decayRate must be in (0, 1], was $decayRate." }

    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val (dirX, dirY) = tellDirection(gesture, rtl)

    val count = registry.operationCount(practiceKey)
    val tellSpec = grammar["tell"]
    val teaching = tellShouldTeach(state, count, silenceAfter, snapped = tellSpec is SnapSpec)
    val decay = tellDecay(count, decayRate, silenceAfter)

    val progress = remember { Animatable(0f) }
    LaunchedEffect(teaching, count, decay, repeatCount, tellSpec) {
        progress.snapTo(0f)
        if (!teaching) return@LaunchedEffect
        // After a real use, give the result a moment to be seen before teaching again.
        if (count > 0) delay(TELL_REPLAY_DELAY_MILLIS)
        val pulse = tellSpec.decayed(decay)
        repeat(repeatCount.coerceAtLeast(0)) {
            progress.snapTo(0f)
            progress.animateTo(1f, pulse)
        }
        progress.snapTo(0f)
    }

    val used: () -> Unit = remember(registry, practiceKey) { { registry.recordOperation(practiceKey) } }

    val accent = style.tone.accent
    val dotRadiusPx = with(density) { TELL_DOT_RADIUS_DP.dp.toPx() }
    val dotInsetPx = with(density) { (TELL_DOT_INSET_DP + TELL_DOT_RADIUS_DP).dp.toPx() }
    val nudgePx = with(density) { TELL_NUDGE_DP.dp.toPx() }

    val description = tellDescription(state, teaching, labels)
    val mergesReason = state == ConveyState.Blocked || state == ConveyState.Refused

    Box(
        modifier = modifier
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Confirm, ConveyJob.Report),
                derived = setOf(ConveyJob.Invite, ConveyJob.Locate),
                ambient = false,
            )
            .conveyStateMotion(state = state, grammar = grammar)
            .semantics(mergeDescendants = mergesReason && description != null) {
                if (description != null) stateDescription = description
                if (state == ConveyState.Refused) liveRegion = LiveRegionMode.Polite
            }
            .drawWithContent {
                drawContent()
                val frame = tellFrame(progress.value)
                if (frame.dotAlpha > 0f) {
                    val (cx, cy) = tellDotPosition(
                        width = size.width,
                        height = size.height,
                        dirX = dirX,
                        dirY = dirY,
                        advance = frame.dotAdvance,
                        inset = dotInsetPx,
                    )
                    drawCircle(
                        color = accent.copy(alpha = accent.alpha * frame.dotAlpha),
                        radius = dotRadiusPx * frame.dotScale,
                        center = Offset(cx, cy),
                    )
                }
            },
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                val nudge = tellFrame(progress.value).nudge * nudgePx
                translationX = nudge * dirX
                translationY = nudge * dirY
            },
        ) {
            content(used)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pure logic. Everything below is `internal` so `ConveyTellTest` can pin it down without a UI.
// ---------------------------------------------------------------------------------------------

/** The ghost finger's radius, in dp. */
internal const val TELL_DOT_RADIUS_DP: Int = 14

/** Gap between the content's edge and the ghost finger's start, in dp. */
internal const val TELL_DOT_INSET_DP: Int = 14

/** How far the content leans the way the gesture goes, at the peak of the pulse, in dp. */
internal const val TELL_NUDGE_DP: Int = 26

/** How long to wait after a real use before the tell plays again, in milliseconds. A pause, not an animation. */
internal const val TELL_REPLAY_DELAY_MILLIS: Long = 900L

/** Fraction of the content's extent along the gesture that the ghost finger travels, at its farthest. */
internal const val TELL_TRAVEL_FRACTION: Float = 0.667f

/**
 * One instant of the pulse, for a `progress` in `0f..1f`.
 *
 * @property dotAlpha The ghost finger's opacity.
 * @property dotScale The ghost finger's size relative to rest.
 * @property dotAdvance How far along its path the finger is: 0 at the start, 1 at the end of the
 *   drag, a little past 1 while it fades out.
 * @property nudge How far the content leans the gesture's way, 0 to 1.
 */
internal data class TellFrame(
    val dotAlpha: Float,
    val dotScale: Float,
    val dotAdvance: Float,
    val nudge: Float,
)

private const val TELL_LANDS = 0.15f
private const val TELL_PEAK = 0.70f

/**
 * The pulse's keyframes, ported from the spec board: the finger appears and grows over the first
 * 15%, drags until 70%, then fades out while drifting 10% farther; the content leans in step with
 * the drag and returns by the end. The shaping across the whole pulse is the `tell` spec's own
 * easing, applied by the caller to `progress`.
 */
internal fun tellFrame(progress: Float): TellFrame {
    val p = progress.coerceIn(0f, 1f)
    return when {
        p <= TELL_LANDS -> {
            val t = p / TELL_LANDS
            TellFrame(dotAlpha = t, dotScale = 0.6f + 0.4f * t, dotAdvance = 0f, nudge = 0f)
        }
        p <= TELL_PEAK -> {
            val t = (p - TELL_LANDS) / (TELL_PEAK - TELL_LANDS)
            TellFrame(dotAlpha = 1f, dotScale = 1f, dotAdvance = t, nudge = t)
        }
        else -> {
            val t = (p - TELL_PEAK) / (1f - TELL_PEAK)
            TellFrame(dotAlpha = 1f - t, dotScale = 1f, dotAdvance = 1f + 0.1f * t, nudge = 1f - t)
        }
    }
}

/**
 * The multiplier on the pulse's duration after [count] recorded uses: `rate^count`, so each use
 * makes the tell shorter, and `0f` (never plays) once [count] reaches [silenceAfter].
 */
internal fun tellDecay(count: Int, rate: Float = 0.75f, silenceAfter: Int = 3): Float {
    require(rate > 0f && rate <= 1f) { "tellDecay: rate must be in (0, 1], was $rate." }
    return if (count >= silenceAfter) 0f else rate.pow(count.coerceAtLeast(0))
}

/**
 * Whether the pulse should play: only in a state that accepts the act and is not mid-press (Rest,
 * Focused, Selected), while fewer than [silenceAfter] uses have been recorded, and not under a
 * snap (reduced motion), where a "pulse" would be a flash.
 */
internal fun tellShouldTeach(state: ConveyState, count: Int, silenceAfter: Int, snapped: Boolean): Boolean =
    !snapped && count < silenceAfter &&
        (state == ConveyState.Rest || state == ConveyState.Focused || state == ConveyState.Selected)

/** The unit direction (x, y) of [gesture] in screen space; "end" and "start" flip in right-to-left layouts. */
internal fun tellDirection(gesture: ConveyTellGesture, rtl: Boolean): Pair<Float, Float> {
    val end = if (rtl) -1f else 1f
    return when (gesture) {
        ConveyTellGesture.SwipeEnd -> end to 0f
        ConveyTellGesture.SwipeStart -> -end to 0f
        ConveyTellGesture.SwipeDown -> 0f to 1f
        ConveyTellGesture.SwipeUp -> 0f to -1f
    }
}

/**
 * Where the ghost finger's centre is, in the content's own pixels. It starts [inset] from the edge
 * the gesture leaves from, centred across the other axis, and has travelled
 * `advance * TELL_TRAVEL_FRACTION` of the extent along the gesture's axis.
 */
internal fun tellDotPosition(
    width: Float,
    height: Float,
    dirX: Float,
    dirY: Float,
    advance: Float,
    inset: Float,
): Pair<Float, Float> {
    val horizontal = dirX != 0f
    val extent = if (horizontal) width else height
    val dir = if (horizontal) dirX else dirY
    val start = if (dir > 0f) inset else extent - inset
    val along = start + dir * advance * TELL_TRAVEL_FRACTION * extent
    return if (horizontal) along to height / 2f else width / 2f to along
}

/**
 * The text published for [state]: the hint while teaching, the reason when Blocked or Refused
 * (Refused prefers its own words), otherwise null.
 */
internal fun tellDescription(state: ConveyState, teaching: Boolean, labels: ConveyLabels): String? = when (state) {
    ConveyState.Blocked -> labels.blocked
    ConveyState.Refused -> labels.refused ?: labels.blocked
    ConveyState.Rest, ConveyState.Focused, ConveyState.Selected -> if (teaching) labels.rest else null
    else -> null
}
