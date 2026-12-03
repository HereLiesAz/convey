package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.LocalConveyGrammar

/**
 * The engine the nine [ConveyState]s run on. Apply it to an element's outermost modifier chain
 * and the element moves the way its state says, using only the grammar's declared meanings:
 *
 * | State | Motion | Meaning |
 * |---|---|---|
 * | [ConveyState.Pressed] | squeezes to 96% | `confirm` |
 * | [ConveyState.Blocked] | leans [lean] toward its gate | `morph` |
 * | [ConveyState.Yielding] | compresses and fills in place ([conveyYield]) | `yield` |
 * | [ConveyState.Refused] | one shake, then rests | `refuse` |
 * | [ConveyState.Settled] | one overshoot, then rests | `confirm` |
 *
 * [ConveyState.Rest], [ConveyState.Selected], [ConveyState.Focused] and [ConveyState.Residue]
 * have no engine motion of their own: what they look like (a fill, a ring, a collapse) belongs
 * to the element, since only it knows what is being filled, ringed or collapsed. Under reduced
 * motion the grammar's meanings are snaps, so the shake and the overshoot do not play at all.
 *
 * @param lean How far a [ConveyState.Blocked] element leans. Toward the gate: the element's
 *   caller decides which way "toward" is by placing the modifier on a layer it has already
 *   mirrored, so this is always +x in the element's own space.
 * @param yieldFill Fill for [ConveyState.Yielding]; see [conveyYield].
 * @param grammar The grammar to read; defaults to [LocalConveyGrammar].
 */
fun Modifier.conveyStateMotion(
    state: ConveyState,
    lean: Dp = 10.dp,
    yieldFill: Color = Color.Unspecified,
    grammar: ConveyGrammar? = null,
): Modifier = composed {
    val g = grammar ?: LocalConveyGrammar.current
    val density = LocalDensity.current
    val shake = remember { Animatable(0f) }
    val leanX = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }
    val leanPx = with(density) { lean.toPx() }
    val shakePx = with(density) { 6.dp.toPx() }

    LaunchedEffect(state, g, leanPx) {
        leanX.animateTo(if (state == ConveyState.Blocked) leanPx else 0f, g["morph"])
    }

    LaunchedEffect(state, g) {
        when (state) {
            ConveyState.Pressed -> scale.animateTo(0.96f, g["confirm"])
            ConveyState.Settled -> {
                scale.animateTo(1.06f, g["confirm"])
                scale.animateTo(1f, g["confirm"])
            }
            else -> scale.animateTo(1f, g["confirm"])
        }
    }

    LaunchedEffect(state, g, shakePx) {
        if (state != ConveyState.Refused) {
            shake.snapTo(0f)
            return@LaunchedEffect
        }
        val total = g.refuseMillis().toInt()
        if (total <= 0) return@LaunchedEffect
        shake.snapTo(0f)
        shake.animateTo(-shakePx, tween((total * 20 / 100).coerceAtLeast(1)))
        shake.animateTo(shakePx, tween((total * 30 / 100).coerceAtLeast(1)))
        shake.animateTo(-shakePx / 2, tween((total * 25 / 100).coerceAtLeast(1)))
        shake.animateTo(0f, tween((total * 25 / 100).coerceAtLeast(1)))
    }

    this
        .graphicsLayer {
            translationX = shake.value + leanX.value
            scaleX = scale.value
            scaleY = scale.value
        }
        .conveyYield(
            yield = if (state == ConveyState.Yielding) ConveyYield.Indeterminate(g.yieldPeriodMillis()) else ConveyYield.Idle,
            fillColor = yieldFill,
            // Whatever carries the motion publishes its own state description.
            announce = false,
        )
}

/**
 * A ring that breathes in around the element while it has keyboard or switch focus — the
 * [ConveyState.Focused] look. It is drawn inside the element's bounds so a parent's clip can't
 * cut it, and its appearance and disappearance use the grammar's `morph`.
 *
 * @param shape The element's shape, so the ring follows its corners.
 * @param color Ring colour. Defaults to the ambient content colour.
 */
fun Modifier.conveyFocusRing(
    shape: Shape,
    color: Color = Color.Unspecified,
    grammar: ConveyGrammar? = null,
): Modifier = composed {
    val g = grammar ?: LocalConveyGrammar.current
    var focused by remember { mutableStateOf(false) }
    val t by animateFloatAsState(if (focused) 1f else 0f, g["morph"], label = "ConveyFocusRing")
    val ringColor = if (color == Color.Unspecified) LocalContentColor.current else color

    this
        .onFocusChanged { focused = it.isFocused }
        .drawWithContent {
            drawContent()
            if (t > 0f) {
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(outline, ringColor.copy(alpha = ringColor.alpha * t.coerceIn(0f, 1f)), style = Stroke(width = 3.dp.toPx()))
            }
        }
}

/** The period of this grammar's `yield` motion in milliseconds. A snap (reduced motion) falls back to the library's 1100 ms. */
internal fun ConveyGrammar.yieldPeriodMillis(): Long = when (val spec = this["yield"]) {
    is TweenSpec -> spec.durationMillis.toLong().coerceAtLeast(1L)
    is SnapSpec -> 1100L
    else -> 1100L
}
