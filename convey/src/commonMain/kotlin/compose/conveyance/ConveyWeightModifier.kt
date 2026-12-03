package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.debugInspectorInfo
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics

/**
 * The [ConveyWeightRegistry] of the nearest [ConveySystem], or null outside one. Public so a
 * consumer can read [ConveyWeightRegistry.snapshot] for its own debug UI or logging. There is no
 * shared fallback: without a [ConveySystem] a weight is simply not tracked.
 */
val LocalConveyWeightRegistry: ProvidableCompositionLocal<ConveyWeightRegistry?> =
    staticCompositionLocalOf { null }

/**
 * The emphasis level the nearest enclosing weighted component presents, after hero-of-the-hill
 * demotion (`emphasis.declared-vs-resolved`), or null outside one. [compose.conveyance.foundation.ConveyOffer]
 * provides it to its content, and so do the compatibility claims of
 * [compose.conveyance.foundation.ConveyCard], [compose.conveyance.foundation.ConveyListItem] and
 * [compose.conveyance.foundation.ConveyTopBar]'s title. There is no declared counterpart: content
 * that styles itself from emphasis reads this, so a demoted Act looks demoted and is restored when
 * the contender leaves. The library draws nothing from it; how a level looks is the product's call.
 */
val LocalConveyResolvedWeight: ProvidableCompositionLocal<ConveyWeight?> =
    compositionLocalOf { null }

/**
 * Semantics key for the emphasis level an element presents, after demotion. The components that
 * claim a weight publish it, so a test or a tool can read what the outline let the element present.
 */
val ConveyResolvedWeightKey: SemanticsPropertyKey<ConveyWeight> = SemanticsPropertyKey("ConveyResolvedWeight")

/** The emphasis level this element presents, after demotion. See [ConveyResolvedWeightKey]. */
var SemanticsPropertyReceiver.conveyResolvedWeight by ConveyResolvedWeightKey

/**
 * An element's standing in its surface's emphasis outline: what it declared, and what the outline
 * can present for it now.
 *
 * Make one with [rememberConveyWeightClaim] and attach it with [Modifier.conveyWeight]. A component
 * that styles itself from emphasis should read [resolved], not the weight it was given: while two
 * Heroic elements contest the surface, [resolved] is one rung lower than [declared].
 */
@Stable
class ConveyWeightClaim internal constructor(
    private val registry: ConveyWeightRegistry?,
    internal val id: Any,
    val declared: ConveyWeight,
) {
    /** The level the outline can present for this element now; [declared] outside a [ConveySystem]. */
    val resolved: ConveyWeight get() = registry?.resolvedWeight(id) ?: declared

    internal fun place(placed: Boolean) {
        registry?.setPlaced(id, placed)
    }
}

/**
 * Declares [weight] for the calling element in the surrounding [ConveySystem] and returns its
 * [ConveyWeightClaim]. The claim is withdrawn when the caller leaves the composition. Attach it to
 * the element it describes with [Modifier.conveyWeight] so the registry knows when it is on screen.
 *
 * Emphasis belongs to Acts, so a component that offers an Act is the right place to call this, not
 * an arbitrary container. [compose.conveyance.foundation.ConveyOffer] already claims its own
 * `weight`: do not claim again around it, or the one Act counts twice.
 */
@Composable
fun rememberConveyWeightClaim(weight: ConveyWeight): ConveyWeightClaim {
    val registry = LocalConveyWeightRegistry.current
    val id = remember { Any() }
    // The withdrawal is keyed on the registry alone so a changed weight updates the claim in
    // place instead of removing it and losing whether it is placed.
    DisposableEffect(registry) { onDispose { registry?.unregister(id) } }
    DisposableEffect(registry, weight) {
        registry?.register(id, weight)
        onDispose { }
    }
    return remember(registry, weight) { ConveyWeightClaim(registry, id, weight) }
}

/**
 * What a component presents for its emphasis: only the [resolved] level, and the [modifier] that
 * places the claim and publishes that level. The declared weight is not here, so a component that
 * builds its presentation from this cannot present the declaration by mistake.
 */
internal class ConveyPresentedWeight(val resolved: ConveyWeight, val modifier: Modifier)

/**
 * Claims [weight] (as [rememberConveyWeightClaim] does) and returns what to present: the resolved
 * level, read in composition so the caller recomposes when a contest starts or ends (and only
 * then), and a modifier to put on the claimed element that places the claim
 * ([Modifier.conveyWeight]) and publishes [ConveyResolvedWeightKey].
 */
@Composable
internal fun presentedConveyWeight(weight: ConveyWeight): ConveyPresentedWeight {
    val claim = rememberConveyWeightClaim(weight)
    val level by remember(claim) { derivedStateOf { claim.resolved } }
    val resolved = level
    return ConveyPresentedWeight(
        resolved = resolved,
        modifier = Modifier
            .conveyWeight(claim)
            .semantics { conveyResolvedWeight = resolved },
    )
}

/**
 * Declares this element's [weight] in the surrounding [ConveySystem]. A second visible
 * [ConveyWeight.Heroic] demotes the outline and is reported once through the system's violation
 * handler; nothing is thrown unless the system is `strict`.
 *
 * ```kotlin
 * Button(
 *     modifier = Modifier.conveyWeight(ConveyWeight.Heroic),
 *     onClick = { startCheckout() }
 * ) {
 *     Text("Complete Purchase")
 * }
 * ```
 */
fun Modifier.conveyWeight(weight: ConveyWeight): Modifier = composed(
    inspectorInfo = debugInspectorInfo {
        name = "conveyWeight"
        value = weight
    }
) {
    Modifier.conveyWeight(rememberConveyWeightClaim(weight))
}

/**
 * Attaches an existing [claim] to this element: the registry counts the claim only while the
 * element is placed on screen with a non-empty visible area.
 */
fun Modifier.conveyWeight(claim: ConveyWeightClaim): Modifier = onGloballyPositioned { coordinates ->
    claim.place(coordinates.isAttached && !coordinates.boundsInWindow().isEmpty)
}
