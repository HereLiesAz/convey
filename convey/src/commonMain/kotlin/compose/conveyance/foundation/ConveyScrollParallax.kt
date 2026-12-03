package compose.conveyance.foundation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * Which axis a [conveyScrollParallax] entrance travels along: [ConveyBody] sends a `Paragraph`
 * horizontally and a `Quote` vertically.
 *
 * The scroll-linked entrance is infrastructure this library builds for its Body block — neither
 * Compose nor this library had a native primitive for continuously mapping scroll position to a
 * transform (the closest analog CSS has, `scroll-timeline`, has no Compose counterpart). The
 * Conveyance canon does not define it; it is this library's own extension.
 */
enum class ConveyParallaxDirection { Horizontal, Vertical }

/**
 * Pure, platform-independent math for the scroll-linked entrance. Kept free of any
 * Composable/UI dependency so it is directly unit-testable, the same discipline
 * [ConveyDesignSolver] follows.
 */
object ConveyScrollParallax {

    /** How much of the viewport's own height counts as the "entering" zone, measured up from its bottom edge. */
    const val DEFAULT_ENTRANCE_ZONE_FRACTION = 0.5f

    /**
     * 0 when [itemTopInViewport] sits at or below the bottom of the entrance zone (not yet
     * entered), 1 once it has crossed entirely into the settled zone above it, linear in
     * between. Linear, not eased — matches the rest of the framework's preference for a
     * legible, literal relationship between the input (scroll position) and the output
     * (progress) over a stylized curve. [itemTopInViewport] is the item's top edge measured
     * downward from the viewport's own top edge (negative once the item has scrolled above the
     * viewport entirely).
     */
    fun entranceProgress(
        itemTopInViewport: Float,
        viewportHeight: Float,
        entranceZoneFraction: Float = DEFAULT_ENTRANCE_ZONE_FRACTION,
    ): Float {
        if (viewportHeight <= 0f) return 1f
        val zoneHeight = viewportHeight * entranceZoneFraction
        val zoneBottom = viewportHeight
        val zoneTop = viewportHeight - zoneHeight
        return when {
            itemTopInViewport <= zoneTop -> 1f
            itemTopInViewport >= zoneBottom -> 0f
            else -> (zoneBottom - itemTopInViewport) / zoneHeight
        }
    }

    /** The entrance transform's magnitude at [progress] — [distance] at progress 0, 0 at progress 1. */
    fun translation(progress: Float, distance: Float): Float =
        distance * (1f - progress.coerceIn(0f, 1f))
}

/**
 * What a scrolling container tells the items inside it: where its top edge is in the window and
 * how tall it is. Both are snapshot state, so an item that reads them in its draw phase re-draws
 * when the container moves or resizes. Create one with [rememberConveyParallaxViewport], attach it
 * to the scrolling container with [conveyParallaxViewport] and hand it to every
 * [conveyScrollParallax] inside.
 */
@Stable
class ConveyParallaxViewport {
    /** The container's top edge in window coordinates; NaN until it has been laid out. */
    var topInWindow: Float by mutableFloatStateOf(Float.NaN)
        internal set

    /** The container's height in pixels; 0 until it has been laid out. */
    var height: Float by mutableFloatStateOf(0f)
        internal set

    internal val isMeasured: Boolean get() = !topInWindow.isNaN() && height > 0f
}

@Composable
fun rememberConveyParallaxViewport(): ConveyParallaxViewport = remember { ConveyParallaxViewport() }

/** Marks this element as the scrolling container [viewport] describes. Apply it outside the scrolled content. */
fun Modifier.conveyParallaxViewport(viewport: ConveyParallaxViewport): Modifier = onGloballyPositioned {
    if (it.isAttached) {
        viewport.topInWindow = it.positionInWindow().y
        viewport.height = it.size.height.toFloat()
    }
}

/**
 * Applies the scroll-linked entrance: as this element crosses into [viewport]'s entrance zone it
 * translates in from [distancePx] along [direction] and fades up, settling to identity.
 *
 * The item's own top edge is stored as a number in snapshot state each time it is laid out at a
 * new place, which is what a scroll does, and [graphicsLayer] reads that number and the
 * viewport's. The effect therefore updates on every scroll frame with no recomposition. (Storing
 * the item's `LayoutCoordinates` instead never invalidates, because the same instance comes back
 * every time.) Until both positions are known the element is hidden rather than shown at full
 * opacity for a frame.
 *
 * @param enabled false leaves the element untouched: use it when the content fits and nothing can
 *   scroll, so a line low in the viewport is not left faded for good.
 */
fun Modifier.conveyScrollParallax(
    direction: ConveyParallaxDirection,
    viewport: ConveyParallaxViewport,
    distancePx: Float,
    entranceZoneFraction: Float = ConveyScrollParallax.DEFAULT_ENTRANCE_ZONE_FRACTION,
    enabled: Boolean = true,
): Modifier = if (!enabled) this else composed {
    var itemTop by remember { mutableFloatStateOf(Float.NaN) }
    Modifier
        .onGloballyPositioned { if (it.isAttached) itemTop = it.positionInWindow().y }
        .graphicsLayer {
            val top = itemTop
            if (top.isNaN() || !viewport.isMeasured) {
                alpha = 0f
                return@graphicsLayer
            }
            val progress = ConveyScrollParallax.entranceProgress(
                itemTopInViewport = top - viewport.topInWindow,
                viewportHeight = viewport.height,
                entranceZoneFraction = entranceZoneFraction,
            )
            alpha = progress.coerceIn(0f, 1f)
            val offset = ConveyScrollParallax.translation(progress, distancePx)
            when (direction) {
                ConveyParallaxDirection.Horizontal -> translationX = offset
                ConveyParallaxDirection.Vertical -> translationY = offset
            }
        }
}

/**
 * The same effect with the viewport given as a [LayoutCoordinates] supplier.
 *
 * The viewport's size and position are read from [viewportCoordinates] each time the item's own
 * position changes, which every scroll does, so scrolling updates it; resizing the viewport alone
 * does not until something scrolls.
 */
@Deprecated(
    "Pass a ConveyParallaxViewport from rememberConveyParallaxViewport(): it makes the viewport's own " +
        "position and size observable.",
    ReplaceWith("conveyScrollParallax(direction, viewport, distancePx, entranceZoneFraction)"),
)
fun Modifier.conveyScrollParallax(
    direction: ConveyParallaxDirection,
    viewportCoordinates: () -> LayoutCoordinates?,
    distancePx: Float,
    entranceZoneFraction: Float = ConveyScrollParallax.DEFAULT_ENTRANCE_ZONE_FRACTION,
): Modifier = composed {
    var itemTop by remember { mutableFloatStateOf(Float.NaN) }
    Modifier
        .onGloballyPositioned { if (it.isAttached) itemTop = it.positionInWindow().y }
        .graphicsLayer {
            val viewport = viewportCoordinates()
            val top = itemTop
            if (top.isNaN() || viewport == null || !viewport.isAttached) {
                alpha = 0f
                return@graphicsLayer
            }
            val progress = ConveyScrollParallax.entranceProgress(
                top - viewport.positionInWindow().y,
                viewport.size.height.toFloat(),
                entranceZoneFraction,
            )
            alpha = progress.coerceIn(0f, 1f)
            val offset = ConveyScrollParallax.translation(progress, distancePx)
            when (direction) {
                ConveyParallaxDirection.Horizontal -> translationX = offset
                ConveyParallaxDirection.Vertical -> translationY = offset
            }
        }
}
