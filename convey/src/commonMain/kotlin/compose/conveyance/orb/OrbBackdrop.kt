package compose.conveyance.orb

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo

/** A region of the app that has told the orb which icon to wear while it is over it. */
internal data class OrbBackdrop(val bounds: Rect, val icon: OrbIcon)

/** The icon of the smallest region holding [point]; among equals, the one that arrived last. */
internal fun backdropIconAt(point: Offset, backdrops: Collection<OrbBackdrop>): OrbIcon? {
    var best: OrbBackdrop? = null
    var bestArea = Float.MAX_VALUE
    for (b in backdrops) {
        if (!b.bounds.contains(point)) continue
        val area = b.bounds.width * b.bounds.height
        if (area <= bestArea) {
            best = b
            bestArea = area
        }
    }
    return best?.icon
}

/**
 * While the orb of [state] is over this element, it wears [icon].
 *
 * The orb cannot see the pixels beneath it, so what is "behind" it is what says so here. Where regions
 * nest or overlap, the smallest one under the orb's centre wins. A region scrolled or clipped out of
 * sight does not count. The orb and the region must be in the same window.
 */
fun Modifier.orbBackdrop(state: OrbState, icon: OrbIcon): Modifier = this then OrbBackdropElement(state, icon)

private data class OrbBackdropElement(val state: OrbState, val icon: OrbIcon) : ModifierNodeElement<OrbBackdropNode>() {
    override fun create() = OrbBackdropNode(state, icon)

    override fun update(node: OrbBackdropNode) = node.update(state, icon)

    override fun InspectorInfo.inspectableProperties() {
        name = "orbBackdrop"
    }
}

private class OrbBackdropNode(private var state: OrbState, private var icon: OrbIcon) :
    Modifier.Node(), GlobalPositionAwareModifierNode {
    private var bounds: Rect? = null

    fun update(newState: OrbState, newIcon: OrbIcon) {
        if (newState !== state) state.backdrops.remove(this)
        state = newState
        icon = newIcon
        publish()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        bounds = coordinates.boundsInWindow()
        publish()
    }

    override fun onDetach() {
        state.backdrops.remove(this)
        bounds = null
    }

    private fun publish() {
        val next = OrbBackdrop(bounds ?: return, icon)
        if (state.backdrops[this] != next) state.backdrops[this] = next
    }
}
