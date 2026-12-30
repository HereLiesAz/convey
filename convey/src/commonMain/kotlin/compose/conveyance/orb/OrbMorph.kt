package compose.conveyance.orb

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Dp
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.rememberConveyMotionPolicy
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min

/** An icon as the morph sees it: its distance field and its one colour. */
private class Silhouette(val field: FloatArray, val n: Int, val color: Color)

/** A frame of a morph, [t] of the way along. */
private class Blob(val shape: Silhouette, val t: Float)

/** The finest the morph samples an icon. An orb's icon is a few dozen dp; past this nothing more is seen. */
private const val MAX_CELLS = 96

/** From here to the end of a morph the real icon fades in over the liquid one, so detail and colour arrive. */
private const val LANDING = 0.8f

/**
 * [icon], drawn in [ink], in a [size] square. When [icon] changes, the old one flows into the new one:
 * any icon to any other, vector or drawn, because what is morphed is the rendered silhouette.
 *
 * A change mid-morph carries on from the shape on screen. The liquid is one colour (the average of
 * what the icon painted); the icon's own colours and fine detail arrive as it lands. The morph runs on
 * the grammar's `morph`; under [compose.conveyance.ConveyMotionPolicy.Rest] the icon is simply swapped,
 * as it is wherever a layer cannot be read back.
 */
@Composable
fun OrbMorphIcon(icon: OrbIcon, ink: Color, size: Dp, modifier: Modifier = Modifier) {
    val layer = rememberGraphicsLayer()
    val grammar = LocalConveyGrammar.current
    val motion = rememberUpdatedState(rememberConveyMotionPolicy())
    var shown by remember { mutableStateOf(icon) }
    var blob by remember { mutableStateOf<Blob?>(null) }

    LaunchedEffect(icon) {
        if (icon == shown && blob == null) return@LaunchedEffect
        val from = if (motion.value.allowsMotion) blob?.shape ?: layer.silhouette() else null
        if (from == null) {
            shown = icon
            blob = null
            return@LaunchedEffect
        }
        blob = Blob(from, 0f)
        shown = icon
        // One frame to compose the new icon, one to record it.
        withFrameNanos {}
        withFrameNanos {}
        val to = layer.silhouette()
        if (to != null && to.n == from.n) {
            Animatable(0f).animateTo(1f, grammar["morph"]) {
                val t = value.coerceIn(0f, 1f)
                blob = Blob(Silhouette(morphField(from.field, to.field, to.n, t), to.n, lerp(from.color, to.color, t)), t)
            }
        }
        blob = null
    }

    Box(
        modifier
            .size(size)
            .drawWithContent {
                // Recorded every time and drawn from the layer, so it can be read back when the icon changes.
                layer.record { this@drawWithContent.drawContent() }
                val frame = blob
                if (frame == null) {
                    layer.alpha = 1f
                    drawLayer(layer)
                } else {
                    val landed = ((frame.t - LANDING) / (1f - LANDING)).coerceIn(0f, 1f)
                    // One is at full strength while the other comes or goes, so the ink never dims between them.
                    drawSilhouette(frame.shape, (2f - 2f * landed).coerceAtMost(1f))
                    if (landed > 0f) {
                        layer.alpha = (2f * landed).coerceAtMost(1f)
                        drawLayer(layer)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        key(shown) {
            when (val s = shown) {
                is OrbIcon.Vector -> Icon(s.image, contentDescription = null, tint = ink)
                is OrbIcon.Draw -> s.content(ink)
            }
        }
    }
}

private fun DrawScope.drawSilhouette(shape: Silhouette, alpha: Float) {
    val scale = max(size.width, size.height) / shape.n
    val path = Path().apply { fillType = PathFillType.EvenOdd }
    for (loop in contours(shape.field, shape.n)) {
        path.moveTo(loop[0] * scale, loop[1] * scale)
        for (i in 2 until loop.size step 2) path.lineTo(loop[i] * scale, loop[i + 1] * scale)
        path.close()
    }
    drawPath(path, shape.color, alpha = alpha)
}

/** What this layer last painted, or `null` where it cannot be read back. */
private suspend fun GraphicsLayer.silhouette(): Silhouette? {
    alpha = 1f
    val image: ImageBitmap = try {
        toImageBitmap()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (unreadable: Exception) {
        return null
    }
    val width = image.width
    val height = image.height
    val side = max(width, height)
    if (side <= 0) return null
    val pixels = IntArray(width * height)
    image.readPixels(pixels)

    val n = min(MAX_CELLS, side)
    val coverage = FloatArray(n * n)
    val samples = IntArray(n * n)
    var red = 0f
    var green = 0f
    var blue = 0f
    var weight = 0f
    for (y in 0 until height) for (x in 0 until width) {
        val argb = pixels[y * width + x]
        val a = (argb ushr 24) / 255f
        val cell = (y * n / side) * n + x * n / side
        coverage[cell] += a
        samples[cell]++
        red += a * ((argb shr 16) and 0xFF)
        green += a * ((argb shr 8) and 0xFF)
        blue += a * (argb and 0xFF)
        weight += a
    }
    for (i in coverage.indices) if (samples[i] > 0) coverage[i] = (coverage[i] / samples[i]).coerceIn(0f, 1f)
    val color = if (weight > 0f) Color(red / weight / 255f, green / weight / 255f, blue / weight / 255f) else Color.Transparent
    return Silhouette(signedDistance(coverage, n), n, color)
}
