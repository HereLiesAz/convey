package compose.conveyance

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The wiggle registry of the surface: one idle wiggle at a time, and a quiet gap after each, so
 * that no two idle motions ever coincide or follow on each other's heels.
 *
 * An element that wants to wiggle asks [tryBegin]; it gets a turn only when nothing else is
 * wiggling and the last wiggle ended at least [quiet] ago. A refused element simply tries again
 * later. Whoever begins must call [end].
 *
 * Outside any provider this is one registry shared by everything in the process, which is the
 * right scope for "on the screen" when there is one screen.
 */
class ConveyWiggleRegistry(
    val quiet: Duration = 2.seconds,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    init {
        require(quiet >= Duration.ZERO) { "ConveyWiggleRegistry: quiet must not be negative, was $quiet." }
    }

    private var active = false
    private var lastEnd: TimeMark? = null

    /** Whether a wiggle is in progress right now. */
    val isWiggling: Boolean get() = active

    /** Takes the turn if nothing is wiggling and the quiet gap has passed; false means not now. */
    fun tryBegin(): Boolean {
        if (active) return false
        val ended = lastEnd
        if (ended != null && ended.elapsedNow() < quiet) return false
        active = true
        return true
    }

    /** Gives the turn back and starts the quiet gap. Harmless if no turn was taken. */
    fun end() {
        if (!active) return
        active = false
        lastEnd = clock.markNow()
    }
}

/** The ambient [ConveyWiggleRegistry]. */
val LocalConveyWiggleRegistry: ProvidableCompositionLocal<ConveyWiggleRegistry> =
    staticCompositionLocalOf { ConveyWiggleRegistry() }

/** Shortest wait between one element's wiggles, in milliseconds. */
internal const val ConveyWiggleMinWaitMillis: Long = 7_000L

/** Longest wait between one element's wiggles, in milliseconds. */
internal const val ConveyWiggleMaxWaitMillis: Long = 15_000L

/** How long an element waits before its next wiggle attempt: [unit] (0..1) across the min..max span. */
internal fun conveyWiggleWaitMillis(unit: Float): Long =
    ConveyWiggleMinWaitMillis +
        ((ConveyWiggleMaxWaitMillis - ConveyWiggleMinWaitMillis) * unit.coerceIn(0f, 1f)).toLong()
