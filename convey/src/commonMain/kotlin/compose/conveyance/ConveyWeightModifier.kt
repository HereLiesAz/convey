package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.debugInspectorInfo

/**
 * The [ConveyWeightRegistry] of the nearest [ConveySystem], or null outside one. Public so a
 * consumer can read [ConveyWeightRegistry.snapshot] for its own debug UI or logging. There is no
 * shared fallback: without a [ConveySystem] a weight is simply not tracked.
 */
val LocalConveyWeightRegistry: ProvidableCompositionLocal<ConveyWeightRegistry?> =
    staticCompositionLocalOf { null }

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
 * Emphasis belongs to Acts, so a component that offers an Act ([compose.conveyance.foundation.ConveyOffer],
 * a FAB) is the right place to call this, not an arbitrary container.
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
