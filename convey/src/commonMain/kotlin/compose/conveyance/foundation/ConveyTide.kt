package compose.conveyance.foundation

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy

/*
 * The framework's replacement for "5 new posts — Tap to refresh" floating pills, silent
 * scroll-jumping feeds, and "Updated 14m ago" captions paired with detached reload icons.
 *
 * Implements `channels.reference-map` (`Channel.Chroma` = heat: how live, recent, or urgent) and
 * `continuity.antecedent`:
 * - For live streams, new items arriving while scrolled away thicken the container's leading edge
 *   into a meniscus (`conveyTideMeniscusDp`). Returning to the edge or pressing the meniscus breaks
 *   surface tension (`reveal`) and releases the queued items without teleporting the viewport.
 * - For live datums, [conveyTideHeat] cools chroma smoothly as age exceeds `staleAfterMillis`
 *   without touching opacity (`channels.opacity-transition`).
 */

/** Everything a tide container does (`employment.jobs`). */
val ConveyTideJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Progress,
    ConveyJob.Confirm,
    ConveyJob.Separate,
    ConveyJob.Invite,
    ConveyJob.Receive,
)

private val ConveyTideDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Separate)
private val ConveyTideDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Receive)

/**
 * Pure chroma-heat multiplier (`1f` while fresh, cooling linearly toward [floor] over
 * `[staleAfterMillis, 3 * staleAfterMillis]`).
 */
fun conveyTideHeat(
    ageMillis: Long,
    staleAfterMillis: Long,
    floor: Float = 0.25f,
): Float {
    require(floor in 0f..1f) { "floor must be in 0f..1f, was $floor" }
    if (staleAfterMillis <= 0L || ageMillis <= staleAfterMillis) return 1f
    val over = (ageMillis - staleAfterMillis).toFloat()
    val span = (staleAfterMillis * 2L).toFloat()
    val cooled = 1f - (over / span).coerceIn(0f, 1f) * (1f - floor)
    return cooled.coerceIn(floor, 1f)
}

/**
 * Pure leading-edge meniscus thickness in dp for [queuedCount] held-back arrivals:
 * `0 dp` when empty, otherwise `4 dp + 2 dp * queuedCount`, capped at `24 dp`.
 */
fun conveyTideMeniscusDp(queuedCount: Int): Dp {
    if (queuedCount <= 0) return 0.dp
    return (4 + queuedCount * 2).coerceAtMost(24).dp
}

/**
 * Applies chroma heat [heat] (`0f..1f`) to [color] by blending toward its luminance grey without
 * altering alpha (`channels.opacity-transition`).
 */
fun Color.withConveyTideHeat(heat: Float): Color {
    val h = heat.coerceIn(0f, 1f)
    val luma = 0.2126f * red + 0.7152f * green + 0.0722f * blue
    return Color(
        red = luma + (red - luma) * h,
        green = luma + (green - luma) * h,
        blue = luma + (blue - luma) * h,
        alpha = alpha,
    )
}

/** State holder for [ConveyTide]. */
@Stable
class ConveyTideState<T>(initialUpdatedAtMillis: Long = 0L) {
    private val _queued = mutableStateListOf<T>()

    val queuedCount: Int get() = _queued.size

    var isRefreshing by mutableStateOf(false)
        private set

    var lastUpdatedAtMillis by mutableLongStateOf(initialUpdatedAtMillis)
        private set

    fun enqueue(items: List<T>) {
        if (items.isNotEmpty()) _queued.addAll(items)
    }

    fun release(): List<T> {
        if (_queued.isEmpty()) return emptyList()
        val out = _queued.toList()
        _queued.clear()
        return out
    }

    fun markRefreshing(refreshing: Boolean) {
        isRefreshing = refreshing
    }

    fun markFresh(nowMillis: Long) {
        lastUpdatedAtMillis = nowMillis
        isRefreshing = false
    }
}

/** Remembers a [ConveyTideState] across recompositions. */
@Composable
fun <T> rememberConveyTideState(initialUpdatedAtMillis: Long = 0L): ConveyTideState<T> =
    remember { ConveyTideState(initialUpdatedAtMillis) }

/**
 * Wraps a scrollable live surface. When [state.queuedCount] > 0 and the person is scrolled away
 * (`!atLeadingEdge`), a curved leading-edge meniscus thickens proportionally; returning to the
 * leading edge or pressing the meniscus releases the queued items via [onRelease].
 */
@Composable
fun <T> ConveyTide(
    state: ConveyTideState<T>,
    atLeadingEdge: Boolean,
    onRelease: (List<T>) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val targetHeightDp = if (atLeadingEdge) 0f else conveyTideMeniscusDp(state.queuedCount).value
    val meniscusHeightDp by androidx.compose.animation.core.animateFloatAsState(
        targetValue = targetHeightDp,
        animationSpec = if (policy == ConveyMotionPolicy.Rest) grammar.reduced()["reveal"] else grammar["reveal"],
        label = "conveyTideMeniscus",
    )
    val meniscusHeight = meniscusHeightDp.dp

    if (atLeadingEdge && state.queuedCount > 0) {
        onRelease(state.release())
    }

    Box(
        modifier = modifier.conveyEmploymentOf(
            declared = ConveyTideDeclaredJobs,
            derived = ConveyTideDerivedJobs,
            ambient = false,
        ),
    ) {
        content()

        if (meniscusHeight > 0.dp) {
            val count = state.queuedCount
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(meniscusHeight)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                    .clickable {
                        val released = state.release()
                        if (released.isNotEmpty()) onRelease(released)
                    }
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = "$count new ${if (count == 1) "update" else "updates"} waiting. Press to reveal"
                    },
            )
        }
    }
}
