package compose.conveyance.foundation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyHorizonLine — draggable/adjustable cut-off bar for ranked catalogs.
 *
 * Replaces pagination ("1 2 3 ... 47") and scrolling past 200 irrelevant items: items above the
 * horizon line stay full-size and live; everything below folds into a calm compressed tail
 * ("42 below your bar") that smoothly unfolds more candidates in place when pulled down.
 */

/** Everything a horizon cut-off bar does (`employment.jobs`). */
val ConveyHorizonLineJobs: Set<ConveyJob> = setOf(
    ConveyJob.Separate,
    ConveyJob.Report,
    ConveyJob.Group,
    ConveyJob.Invite,
)

private val ConveyHorizonLineDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Separate, ConveyJob.Report, ConveyJob.Group)
private val ConveyHorizonLineDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite)

/** Pure partition of [items] into `(aboveBar, belowBar)` at [cutoff]. */
fun <T> conveyHorizonPartition(items: List<T>, cutoff: Int): Pair<List<T>, List<T>> {
    val c = cutoff.coerceIn(0, items.size)
    return items.subList(0, c) to items.subList(c, items.size)
}

/** State holder for [ConveyHorizonLine]. */
@Stable
class ConveyHorizonLineState(
    initialCutoff: Int = 5,
    val step: Int = 5,
) {
    init {
        require(initialCutoff >= 0) { "initialCutoff must be non-negative, was $initialCutoff" }
        require(step >= 1) { "step must be at least 1, was $step" }
    }

    var cutoff by mutableIntStateOf(initialCutoff)
        private set

    fun moveTo(count: Int) {
        cutoff = count.coerceAtLeast(0)
    }

    fun expand(by: Int = step) {
        cutoff = (cutoff + by).coerceAtLeast(0)
    }

    fun collapse(by: Int = step) {
        cutoff = (cutoff - by).coerceAtLeast(0)
    }
}

/** Remembers a [ConveyHorizonLineState] across recompositions. */
@Composable
fun rememberConveyHorizonLineState(
    initialCutoff: Int = 5,
    step: Int = 5,
): ConveyHorizonLineState = remember(initialCutoff, step) { ConveyHorizonLineState(initialCutoff, step) }

/**
 * Renders the compressed tail bar below the horizon line; pressing it unfolds [state.step] more
 * candidates in place.
 */
@Composable
fun ConveyHorizonLine(
    belowCount: Int,
    state: ConveyHorizonLineState,
    modifier: Modifier = Modifier,
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = belowCount > 0,
        enter = androidx.compose.animation.expandVertically(),
        exit = androidx.compose.animation.shrinkVertically(),
    ) {
        val shape = RoundedCornerShape(10.dp)
        val label = "$belowCount below your bar · Show more"

        Row(
            modifier = modifier
                .fillMaxWidth()
                .conveyEmploymentOf(
                    declared = ConveyHorizonLineDeclaredJobs,
                    derived = ConveyHorizonLineDerivedJobs,
                    ambient = false,
                )
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable { state.expand() }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = label
                }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, fontSize = 12.sp)
        }
    }
}
