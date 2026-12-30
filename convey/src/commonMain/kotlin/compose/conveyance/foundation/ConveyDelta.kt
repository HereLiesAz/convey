package compose.conveyance.foundation

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * ConveyDelta — baseline-relative reading for Exploration / Comparison UIs.
 *
 * Setting any item as your current anchor re-expresses every other item's numeric attributes
 * relative to that anchor ("-$40", "+12 min", "Same") so differences are read at a glance without
 * leaving the catalog or opening a comparison table.
 */

/** Everything a delta readout does (`employment.jobs`). */
val ConveyDeltaJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Confirm,
    ConveyJob.Warn,
    ConveyJob.Identify,
)

private val ConveyDeltaDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Warn)
private val ConveyDeltaDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Identify)

/** Pure formatting of [candidate] relative to [baseline]. */
fun conveyDeltaText(
    candidate: Float,
    baseline: Float,
    prefix: String = "",
    suffix: String = "",
): String {
    val diff = candidate - baseline
    if (abs(diff) < 0.005f) return "Same"
    val sign = if (diff > 0f) "+" else "-"
    val mag = conveyDeltaMagnitude(abs(diff))
    return "$sign$prefix$mag$suffix"
}

/** Whole numbers from 1 up; under 1, up to two decimals, so a real difference never reads "+0". */
internal fun conveyDeltaMagnitude(value: Float): String {
    val hundredths = (value * 100f).roundToInt()
    if (hundredths >= 100) return value.roundToInt().toString()
    return "0." + hundredths.toString().padStart(2, '0').trimEnd('0')
}

/** State holder tracking the current comparison anchor item. */
@Stable
class ConveyDeltaState<Item> {
    var anchor by mutableStateOf<Item?>(null)
        private set

    fun selectAnchor(item: Item?) {
        anchor = item
    }

    fun toggleAnchor(item: Item) {
        anchor = if (anchor == item) null else item
    }
}

/** Remembers a [ConveyDeltaState] across recompositions. */
@Composable
fun <Item> rememberConveyDeltaState(): ConveyDeltaState<Item> = remember { ConveyDeltaState() }

/**
 * Displays a numeric value either raw (when no anchor is set) or relative to [baseline].
 */
@Composable
fun ConveyDeltaReadout(
    candidate: Float,
    baseline: Float?,
    prefix: String = "",
    suffix: String = "",
    lowerIsBetter: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val text = if (baseline == null) {
        "$prefix${candidate.roundToInt()}$suffix"
    } else {
        conveyDeltaText(candidate, baseline, prefix, suffix)
    }
    val favorable = baseline != null && (
        (lowerIsBetter && candidate < baseline - 0.005f) ||
            (!lowerIsBetter && candidate > baseline + 0.005f)
        )
    val color = when {
        baseline == null -> LocalContentColor.current
        favorable -> LocalConveyStyle.current.palette.primary
        text == "Same" -> LocalContentColor.current.copy(alpha = 0.7f)
        else -> LocalConveyStyle.current.palette.error
    }
    val shape = RoundedCornerShape(6.dp)

    androidx.compose.animation.AnimatedContent(targetState = text, transitionSpec = conveyBecome(), label = "conveyDeltaText") { labelText ->
        Text(
            text = labelText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = color,
            modifier = modifier
                .conveyEmploymentOf(
                    declared = ConveyDeltaDeclaredJobs,
                    derived = ConveyDeltaDerivedJobs,
                    ambient = false,
                )
                .conveyJobEvidence(
                    when {
                        baseline == null || text == "Same" -> emptySet()
                        favorable -> setOf(ConveyJob.Confirm)
                        else -> setOf(ConveyJob.Warn)
                    },
                )
                .clip(shape)
                .border(1.dp, color.copy(alpha = 0.35f), shape)
                .semantics { contentDescription = labelText }
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
