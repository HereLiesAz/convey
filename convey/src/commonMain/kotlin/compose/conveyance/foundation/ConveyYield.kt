package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.rememberConveyMotionPolicy

/**
 * The framework's replacement for spinners, progress bars, loading skeletons, and "please wait."
 *
 * The engaged element deforms under load, in place, instead of a separate progress object
 * appearing beside it. A separate object severs the link between what a person touched and
 * what is happening — precisely the link they are trying to learn. [conveyYield] keeps that
 * link by having the same pixels the person touched fill and compress as the work proceeds.
 *
 * [ConveyYield.Determinate] deforms proportionally to [ConveyYield.Determinate.progress].
 * [ConveyYield.Indeterminate] deforms rhythmically, looping until the state changes away from
 * it — there is no separate "how long is this" question for the person to ask, because the
 * element visibly keeps working until it stops.
 *
 * ```kotlin
 * var yield by remember { mutableStateOf<ConveyYield>(ConveyYield.Idle) }
 *
 * Button(
 *     onClick = {
 *         scope.launch {
 *             yield = ConveyYield.Indeterminate()
 *             submit()
 *             yield = ConveyYield.Idle
 *         }
 *     },
 *     modifier = Modifier.conveyYield(yield),
 * ) { Text("Submit") }
 * ```
 */
sealed interface ConveyYield {
    /** Not engaged. No deformation. */
    data object Idle : ConveyYield

    /** Engaged, with a known completion fraction. The element deforms proportionally to [progress] (coerced to `0f..1f`). */
    data class Determinate(val progress: Float) : ConveyYield

    /**
     * Engaged, with no known completion fraction. The element deforms rhythmically, one fill and
     * unfill every [period]ms, for as long as the motion policy allows: until the state changes
     * under [ConveyMotionPolicy.Full], one pass under [ConveyMotionPolicy.Economy], none under
     * [ConveyMotionPolicy.Rest]. Where it stops, it rests on a steady half-strength tint until the
     * state changes away from [Indeterminate]. See [conveyYield].
     */
    data class Indeterminate(val period: Long = 1100L) : ConveyYield
}

/**
 * Applies [yield]'s deformation directly to this element: a proportional or rhythmic fill drawn
 * over the element's content as a translucent wash, plus a slight compression while engaged: the
 * same channel (deformation), the same element, for every kind of load. See [ConveyYield] for the
 * states.
 *
 * While engaged the element also publishes a progress range to assistive technology: the
 * fraction for [ConveyYield.Determinate], and an indeterminate range for
 * [ConveyYield.Indeterminate], so the work is not visible only to people who can see the fill.
 *
 * The indeterminate loop follows [ConveyMotionPolicy] (the nearest provider's, else the
 * platform's reduced-motion setting, capped by [maxMotion]): it loops under
 * [ConveyMotionPolicy.Full], plays one pass under [ConveyMotionPolicy.Economy], and under
 * [ConveyMotionPolicy.Rest] does not move at all. Where it may not loop, the fill rests
 * full-width at half its strength, a steady "working" tint, until the state changes, the same
 * rule convey-web's `<convey-yield>` follows. Under Rest nothing animates: the compression and
 * the fill are set at once, on entry and on exit.
 *
 * @param fillColor The deformation's fill color. Unspecified (the default) is the ambient
 *   [LocalContentColor] at a low alpha: always a different colour from the element's own
 *   background, on a light surface and on a dark one.
 * @param shape The element's shape. The fill is clipped to it, so a round or polygonal element
 *   is not washed by a rectangle. Defaults to the full rectangle.
 * @param announce Whether to publish the progress range. Components that already publish their
 *   own state pass false so two descriptions do not compete on one node.
 * @param maxMotion A ceiling on the motion policy for this element. The default leaves the
 *   policy to the provider or the platform.
 */
fun Modifier.conveyYield(
    yield: ConveyYield,
    fillColor: Color = Color.Unspecified,
    shape: Shape = RectangleShape,
    announce: Boolean = true,
    maxMotion: ConveyMotionPolicy = ConveyMotionPolicy.Full,
): Modifier = this.composed {
    val fraction = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    var resting by remember { mutableStateOf(false) }
    val policy = rememberConveyMotionPolicy().atMost(maxMotion)

    LaunchedEffect(yield, policy) {
        val still = policy == ConveyMotionPolicy.Rest
        // Under Rest every change lands at once; otherwise it is the hand-timed transition.
        suspend fun Animatable<Float, *>.go(target: Float, millis: Int) {
            if (still) snapTo(target) else animateTo(target, tween(millis))
        }
        // A resting tint unfills at the strength it was drawn at, so leaving it does not flash.
        if (yield !is ConveyYield.Idle) resting = false
        when (yield) {
            ConveyYield.Idle -> {
                fraction.go(0f, 150)
                resting = false
                scale.go(1f, 150)
            }
            is ConveyYield.Determinate -> {
                scale.go(if (still) 1f else 0.97f, 150)
                fraction.go(yield.progress.coerceIn(0f, 1f), 200)
            }
            is ConveyYield.Indeterminate -> {
                // Compression is motion: under Rest the element keeps its size and only the tint shows.
                scale.go(if (still) 1f else 0.97f, 150)
                val halfPeriod = (yield.period / 2).toInt().coerceAtLeast(1)
                val passes = yieldLoopPasses(policy)
                var done = 0
                while (passes == null || done < passes) {
                    fraction.animateTo(1f, tween(halfPeriod, easing = FastOutSlowInEasing))
                    fraction.animateTo(0f, tween(halfPeriod, easing = FastOutSlowInEasing))
                    done++
                }
                fraction.snapTo(1f)
                resting = true
            }
        }
    }

    val resolvedFill = yieldFillColor(fillColor, LocalContentColor.current)
    val range = if (announce) yieldRangeInfo(yield) else null

    this
        .then(if (range != null) Modifier.semantics { progressBarRangeInfo = range } else Modifier)
        .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .drawWithContent {
            drawContent()
            if (fraction.value > 0f) {
                val fill = if (resting) resolvedFill.copy(alpha = resolvedFill.alpha * YIELD_REST_STRENGTH) else resolvedFill
                clipToShape(shape) { drawYieldFill(fill, fraction.value) }
            }
        }
}

/** The signature before [maxMotion] was added, kept so code compiled against it still links. */
@Deprecated("Kept for binary compatibility", level = DeprecationLevel.HIDDEN)
fun Modifier.conveyYield(
    yield: ConveyYield,
    fillColor: Color = Color.Unspecified,
    shape: Shape = RectangleShape,
    announce: Boolean = true,
): Modifier = conveyYield(yield, fillColor, shape, announce, ConveyMotionPolicy.Full)

/**
 * The fill [conveyYield] draws: [requested], or the ambient content colour washed to a quarter
 * of its strength when none was given. A fixed black wash at 12% was about 1.04:1 against the
 * library's own dark surface; the content colour contrasts with whatever surface it sits on.
 */
internal fun yieldFillColor(requested: Color, ambientContent: Color): Color =
    if (requested.isSpecified) requested else ambientContent.copy(alpha = ambientContent.alpha * YIELD_WASH_ALPHA)

private const val YIELD_WASH_ALPHA = 0.25f

/** How strong the steady "working" tint is, relative to the moving fill, where the loop may not run. */
internal const val YIELD_REST_STRENGTH = 0.5f

/**
 * How many passes (fill then unfill) the indeterminate loop plays under [policy] before it rests
 * on the working tint: null is unbounded ([ConveyMotionPolicy.Full]), 1 under
 * [ConveyMotionPolicy.Economy], 0 under [ConveyMotionPolicy.Rest].
 */
internal fun yieldLoopPasses(policy: ConveyMotionPolicy): Int? = when (policy) {
    ConveyMotionPolicy.Full -> null
    ConveyMotionPolicy.Economy -> 1
    ConveyMotionPolicy.Rest -> 0
}

/** The progress range [conveyYield] announces for [yield], or null while idle. */
internal fun yieldRangeInfo(yield: ConveyYield): ProgressBarRangeInfo? = when (yield) {
    ConveyYield.Idle -> null
    is ConveyYield.Determinate -> ProgressBarRangeInfo(yield.progress.coerceIn(0f, 1f), 0f..1f)
    is ConveyYield.Indeterminate -> ProgressBarRangeInfo.Indeterminate
}

/** Runs [block] with drawing clipped to [shape]'s outline in the current size. */
private fun DrawScope.clipToShape(shape: Shape, block: DrawScope.() -> Unit) {
    when (val outline = shape.createOutline(size, layoutDirection, this)) {
        is Outline.Rectangle -> block()
        is Outline.Rounded -> clipPath(Path().apply { addRoundRect(outline.roundRect) }) { block() }
        is Outline.Generic -> clipPath(outline.path) { block() }
    }
}

/**
 * Draws a yield fill covering [fraction] of the width, anchored at the trailing edge and
 * receding toward the leading one (right to left in a left-to-right layout). Filling from the
 * leading edge toward the trailing one is the universal shape of a download or a load bar; a
 * yield is an element working in place, not a transfer, so it moves the other way.
 */
internal fun DrawScope.drawYieldFill(
    color: Color,
    fraction: Float,
    top: Float = 0f,
    height: Float = size.height,
) {
    val w = size.width * fraction.coerceIn(0f, 1f)
    val x = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - w
    drawRect(color = color, topLeft = Offset(x, top), size = Size(w, height))
}
