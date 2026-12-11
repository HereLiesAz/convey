package compose.conveyance.foundation

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.conveyEmploymentOf

/*
 * ConveyTradeoff — multi-axis live ranking for Exploration / Comparison UIs.
 *
 * Replaces single-column "Sort by" dropdowns: tilt weight across any combination of declared axes
 * and the catalog continuously re-ranks in place, surfacing each item's strongest contributing axis.
 */

/** Everything a tradeoff bar does (`employment.jobs`). */
val ConveyTradeoffJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Group,
    ConveyJob.Confirm,
    ConveyJob.Invite,
)

private val ConveyTradeoffDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Group, ConveyJob.Confirm)
private val ConveyTradeoffDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite)

/** One normalized scoring axis (`0f..1f`, higher is better) over [Item]. */
@Immutable
data class ConveyTradeoffAxis<Item>(
    val id: String,
    val label: String,
    val score: (Item) -> Float,
)

/** One ranked result with its composite score and winning axis id. */
@Immutable
data class ConveyTradeoffRanked<Item>(
    val item: Item,
    val compositeScore: Float,
    val winningAxisId: String?,
)

/** Pure multi-axis weighted ranking over [items]. */
fun <Item> conveyTradeoffRank(
    items: List<Item>,
    axes: List<ConveyTradeoffAxis<Item>>,
    weights: Map<String, Float>,
): List<ConveyTradeoffRanked<Item>> {
    if (axes.isEmpty()) return items.map { ConveyTradeoffRanked(it, 0f, null) }
    val totalWeight = axes.sumOf { (weights[it.id] ?: 1f).coerceAtLeast(0f).toDouble() }.toFloat()
    val norm = if (totalWeight > 0f) totalWeight else 1f
    return items.map { item ->
        var sum = 0f
        var bestAxis: String? = null
        var bestContribution = -1f
        axes.forEach { axis ->
            val w = (weights[axis.id] ?: 1f).coerceAtLeast(0f) / norm
            val s = axis.score(item).coerceIn(0f, 1f)
            val contrib = w * s
            sum += contrib
            if (contrib > bestContribution) {
                bestContribution = contrib
                bestAxis = axis.id
            }
        }
        ConveyTradeoffRanked(item, sum, bestAxis)
    }.sortedByDescending { it.compositeScore }
}

/** State holder for [ConveyTradeoff]. */
@Stable
class ConveyTradeoffState<Item>(
    val axes: List<ConveyTradeoffAxis<Item>>,
) {
    private val _weights = mutableStateMapOf<String, Float>().apply {
        axes.forEach { put(it.id, 1f) }
    }

    fun weightOf(axisId: String): Float = _weights[axisId] ?: 1f

    fun setWeight(axisId: String, weight: Float) {
        _weights[axisId] = weight.coerceIn(0f, 3f)
    }

    /** Cycles an axis weight `1f -> 2f -> 3f -> 0f -> 1f` for quick one-tap leaning. */
    fun lean(axisId: String): Float {
        val next = when (weightOf(axisId).toInt()) {
            0 -> 1f
            1 -> 2f
            2 -> 3f
            else -> 0f
        }
        setWeight(axisId, next)
        return next
    }

    fun rank(items: List<Item>): List<ConveyTradeoffRanked<Item>> =
        conveyTradeoffRank(items, axes, _weights)
}

/** Remembers a [ConveyTradeoffState] across recompositions. */
@Composable
fun <Item> rememberConveyTradeoffState(
    axes: List<ConveyTradeoffAxis<Item>>,
): ConveyTradeoffState<Item> = remember(axes) { ConveyTradeoffState(axes) }

/**
 * Renders interactive multi-axis tradeoff pills whose in-body fill reflects each axis's weight.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <Item> ConveyTradeoff(
    state: ConveyTradeoffState<Item>,
    modifier: Modifier = Modifier,
) {
    val fill = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val border = LocalContentColor.current.copy(alpha = 0.28f)
    val shape = RoundedCornerShape(10.dp)

    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        state.axes.forEach { axis ->
            val w = state.weightOf(axis.id)
            val frac by androidx.compose.animation.core.animateFloatAsState(
                targetValue = (w / 3f).coerceIn(0f, 1f),
                animationSpec = compose.conveyance.LocalConveyGrammar.current["morph"],
                label = "conveyTradeoffWeight",
            )
            Text(
                text = "${axis.label} ×${w.toInt()}",
                fontSize = 13.sp,
                modifier = Modifier
                    .conveyEmploymentOf(
                        declared = ConveyTradeoffDeclaredJobs,
                        derived = ConveyTradeoffDerivedJobs,
                        ambient = false,
                    )
                    .clip(shape)
                    .drawBehind {
                        if (frac > 0f) {
                            drawRect(fill, Offset.Zero, Size(size.width * frac, size.height))
                        }
                    }
                    .border(1.dp, border, shape)
                    .clickable { state.lean(axis.id) }
                    .semantics {
                        role = Role.Button
                        contentDescription = "${axis.label} weight ${w.toInt()} of 3. Press to adjust"
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}
