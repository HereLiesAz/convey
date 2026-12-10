package compose.conveyance.foundation

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy

/*
 * ConveyLens — whole-catalog attribute spotlight for Exploration / Comparison UIs.
 *
 * Replaces opening 10 detail pages just to check one spec: selecting any attribute (e.g.,
 * "Battery", "License", "Cancellation") brings that one attribute forward across every visible
 * item simultaneously while secondary details recede.
 */

/** Everything a lens control does (`employment.jobs`). */
val ConveyLensJobs: Set<ConveyJob> = setOf(
    ConveyJob.Report,
    ConveyJob.Group,
    ConveyJob.Locate,
    ConveyJob.Invite,
)

private val ConveyLensDeclaredJobs: Set<ConveyJob> = setOf(ConveyJob.Report, ConveyJob.Group)
private val ConveyLensDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Locate, ConveyJob.Invite)

/** State holder tracking which attribute is currently spotlighted across the catalog. */
@Stable
class ConveyLensState {
    var activeAttribute by mutableStateOf<String?>(null)
        private set

    fun focus(attribute: String) {
        activeAttribute = attribute
    }

    fun toggle(attribute: String) {
        activeAttribute = if (activeAttribute == attribute) null else attribute
    }

    fun clear() {
        activeAttribute = null
    }

    fun isHighlighted(attribute: String): Boolean = activeAttribute == attribute
    fun isReceded(attribute: String): Boolean = activeAttribute != null && activeAttribute != attribute
}

/** Remembers a [ConveyLensState] across recompositions. */
@Composable
fun rememberConveyLensState(): ConveyLensState = remember { ConveyLensState() }

/**
 * Applies whole-catalog spotlighting to an attribute slot on any catalog item.
 */
fun Modifier.conveyLensAttribute(
    state: ConveyLensState,
    attribute: String,
): Modifier = composed {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val highlighted = state.isHighlighted(attribute)
    val receded = state.isReceded(attribute)

    val targetScale = when {
        highlighted -> 1.08f
        receded -> 0.94f
        else -> 1f
    }
    val scale by animateFloatAsState(
        targetValue = if (policy == ConveyMotionPolicy.Rest) 1f else targetScale,
        animationSpec = if (receded) grammar["dismiss"] else grammar["reveal"],
        label = "conveyLensScale",
    )

    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }.then(
        if (highlighted) {
            Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
        } else {
            Modifier
        },
    )
}

/**
 * Selector strip for choosing which attribute to spotlight across the catalog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConveyLensBar(
    attributes: List<String>,
    state: ConveyLensState,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        attributes.forEach { attr ->
            val active = state.isHighlighted(attr)
            Text(
                text = attr,
                fontSize = 12.sp,
                color = if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                modifier = Modifier
                    .conveyEmploymentOf(
                        declared = ConveyLensDeclaredJobs,
                        derived = ConveyLensDerivedJobs,
                        ambient = false,
                    )
                    .clip(shape)
                    .border(
                        1.dp,
                        if (active) MaterialTheme.colorScheme.primary else LocalContentColor.current.copy(alpha = 0.25f),
                        shape,
                    )
                    .clickable { state.toggle(attr) }
                    .semantics {
                        role = Role.Button
                        contentDescription = if (active) "Clear $attr spotlight" else "Spotlight $attr across catalog"
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}
