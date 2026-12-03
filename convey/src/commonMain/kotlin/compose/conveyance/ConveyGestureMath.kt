package compose.conveyance

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign

/** The drag directions [conveySwipe] can be restricted to. */
enum class SwipeDirection { Horizontal, Vertical, Left, Right, Up, Down }

/**
 * The arithmetic behind [conveySwipe], kept free of Compose so it can be tested on its own.
 *
 * Displayed offset is a function of the finger's *total* travel from where the drag began, not an
 * accumulation of per-event deltas: the same finger position always shows the same offset, a
 * reversed finger moves the element back, and a thousand one-pixel events equal one thousand-pixel
 * event.
 */
internal object ConveySwipeMath {

    fun isHorizontal(direction: SwipeDirection): Boolean =
        direction == SwipeDirection.Horizontal || direction == SwipeDirection.Left || direction == SwipeDirection.Right

    /** Finger travel the [direction] allows: `Left`/`Up` only ever go negative, `Right`/`Down` positive. */
    fun permit(direction: SwipeDirection, travel: Float): Float = when (direction) {
        SwipeDirection.Left, SwipeDirection.Up -> travel.coerceAtMost(0f)
        SwipeDirection.Right, SwipeDirection.Down -> travel.coerceAtLeast(0f)
        SwipeDirection.Horizontal, SwipeDirection.Vertical -> travel
    }

    /**
     * Offset shown for [travel] of finger movement. It starts at [resistance] times the finger's
     * speed and stiffens until it cannot pass [maxPx]: `maxPx * (1 - e^(-resistance * |travel| / maxPx))`.
     */
    fun offsetFor(travel: Float, resistance: Float, maxPx: Float): Float =
        sign(travel) * maxPx * (1f - exp(-resistance * abs(travel) / maxPx))

    /** The finger travel that shows [offset]: the inverse of [offsetFor], so a drag can resume from an element still in flight. */
    fun travelFor(offset: Float, resistance: Float, maxPx: Float): Float {
        if (offset == 0f) return 0f
        // An offset at the asymptote has no finite travel; a spring overshoot can land there.
        val magnitude = abs(offset).coerceAtMost(maxPx * 0.9999f)
        return sign(offset) * -maxPx * ln(1f - magnitude / maxPx) / resistance
    }

    fun fires(offset: Float, threshold: Float, maxPx: Float): Boolean = abs(offset) >= threshold * maxPx

    /** The concrete direction a swipe reported when [direction] allows more than one. */
    fun directionOf(direction: SwipeDirection, offset: Float): SwipeDirection = when (direction) {
        SwipeDirection.Horizontal -> if (offset < 0f) SwipeDirection.Left else SwipeDirection.Right
        SwipeDirection.Vertical -> if (offset < 0f) SwipeDirection.Up else SwipeDirection.Down
        else -> direction
    }
}

/** The timing of [conveyLongPress], measured from the moment of the press. */
internal object ConveyLongPressMath {

    fun progress(elapsedMs: Long, durationMs: Long): Float = (elapsedMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** The arc appears once [initiationDelayMs] has passed, so a tap never flashes it, and goes when the press completes. */
    fun showsArc(elapsedMs: Long, initiationDelayMs: Long, durationMs: Long): Boolean =
        elapsedMs >= initiationDelayMs && elapsedMs < durationMs

    fun fires(elapsedMs: Long, durationMs: Long): Boolean = elapsedMs >= durationMs
}
