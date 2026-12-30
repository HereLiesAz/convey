package compose.conveyance.orb

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The room the orb moves in, in pixels.
 *
 * @param widthPx width of the layer the orb floats in.
 * @param heightPx height of that layer.
 * @param orbPx the orb's diameter.
 * @param marginPx the gap the orb keeps from every edge.
 * @param bottomClearancePx how far up from the bottom edge the orb must stay: a sheet or the
 * keyboard, whichever reaches higher (see [OrbShell]).
 */
data class OrbBounds(
    val widthPx: Float,
    val heightPx: Float,
    val orbPx: Float,
    val marginPx: Float,
    val bottomClearancePx: Float,
) {
    private val minX get() = marginPx
    private val minY get() = marginPx

    // Never below the minimum: a sheet taller than the layer pins the orb to the top margin rather
    // than pushing it off-screen.
    private val maxX get() = maxOf(minX, widthPx - orbPx - marginPx)
    private val maxY get() = maxOf(minY, heightPx - orbPx - marginPx - bottomClearancePx)

    /** [point] (the orb's top-left corner) moved to the nearest spot the orb is allowed to be. */
    fun clamp(point: Offset): Offset =
        Offset(point.x.coerceIn(minX, maxX), point.y.coerceIn(minY, maxY))

    /** Where the orb rests when nobody has moved it: the bottom-end corner, above the clearance. */
    fun home(): Offset = Offset(maxX, maxY)

    /** Whether the whole orb, margins included, fits above the clearance. */
    fun fits(): Boolean = heightPx - bottomClearancePx >= orbPx + 2 * marginPx

    /**
     * Whether the orb is drawn. It is not when the host says it need not be seen ([atFullHeight]:
     * a sheet at its tallest), and not when it does not [fit][fits]: a sheet draws above every
     * layer, so an orb pinned into the space it covers would be a half-hidden drag target.
     */
    fun shown(atFullHeight: Boolean): Boolean = !atFullHeight && fits()
}

/**
 * A pointer drag's delta in layout coordinates. Pointer deltas are physical, but placement goes
 * through `Modifier.offset { }`, which mirrors x under right-to-left layout, so x is flipped there
 * for a rightward drag to move the orb rightward.
 */
fun Offset.toLayoutDelta(rtl: Boolean): Offset = if (rtl) Offset(-x, y) else this

/**
 * Where the user last dropped the orb, or nothing, which means home; and whether its panel is open.
 *
 * The drop point is kept as dropped and clamped at read time, so a sheet or keyboard that rises
 * over the orb pushes it up, and the orb settles back to where it was dropped when they leave.
 * [dragBy] stores a point already clamped to the bounds in force at that moment, so a drag can
 * never store a spot the orb could not have been shown at.
 */
class OrbState {
    /** The regions that have named an icon for the orb (see [orbBackdrop]). */
    internal val backdrops = mutableStateMapOf<Any, OrbBackdrop>()

    /** The last drop point, or `null` while the orb is at home. */
    var dropPoint: Offset? by mutableStateOf(null)
        private set

    /** Where to draw the orb now, in [bounds]. */
    fun position(bounds: OrbBounds): Offset = bounds.clamp(dropPoint ?: bounds.home())

    /** Move the orb by a drag's [delta] within [bounds]. */
    fun dragBy(delta: Offset, bounds: OrbBounds) {
        faded = false
        dropPoint = bounds.clamp(position(bounds) + delta)
    }

    /**
     * Whether the orb is see-through because the user is working in the app beneath it. A faded orb
     * ignores single taps; a double tap or a drag makes it solid again, as does opening its panel.
     */
    var faded: Boolean by mutableStateOf(false)
        private set

    /**
     * A double tap landed on the orb. Only a faded orb answers it, and the caller then opens the
     * orb as a tap would: returns whether it should. A solid orb is left to its ordinary taps, so
     * they never wait out a double-tap window.
     */
    fun doubleTapOpens(): Boolean = faded

    /** The user touched the app under the orb: fade the orb, unless its panel is open. */
    fun appTouched() {
        if (!expanded) faded = true
    }

    /** Whether the orb's button panel is open. */
    var expanded: Boolean by mutableStateOf(false)
        private set

    /** Whether the prompt input is showing. Only meaningful while [expanded]. */
    var promptOpen: Boolean by mutableStateOf(false)
        private set

    /** Whether the app's secondary list ("places") is showing. Only meaningful while [expanded]. */
    var placesOpen: Boolean by mutableStateOf(false)
        private set

    /** Whether the host's dialog (see [OrbDialog]) is showing above or below the orb. Only meaningful while [expanded]. */
    var dialogOpen: Boolean by mutableStateOf(false)
        private set

    /** Open the host's dialog in the (open) panel's place. */
    fun openDialog() {
        faded = false
        expanded = true
        promptOpen = false
        placesOpen = false
        dialogOpen = true
    }

    /** Show the secondary list in the (open) panel. */
    fun openPlaces() {
        faded = false
        expanded = true
        placesOpen = true
    }

    /** Open the panel if closed, close it (and the prompt input) if open. */
    fun toggle() {
        if (expanded) collapse() else { faded = false; expanded = true }
    }

    /** Close the panel and the prompt input. */
    fun collapse() {
        expanded = false
        promptOpen = false
        placesOpen = false
        dialogOpen = false
    }

    /** Show the prompt input in the (open) panel. */
    fun openPrompt() {
        faded = false
        expanded = true
        promptOpen = true
    }

    /** Forget the drop point: the orb goes back to its home corner. */
    fun returnHome() {
        dropPoint = null
    }

    companion object {
        /** Keeps where the orb was dropped. What was open is not kept: it was the moment's. */
        val Saver: Saver<OrbState, Any> = listSaver(
            save = { s -> s.dropPoint?.let { listOf(it.x, it.y) } ?: emptyList() },
            restore = { saved -> OrbState().also { if (saved.size == 2) it.dropPoint = Offset(saved[0], saved[1]) } },
        )
    }
}

/** An [OrbState] that survives the screen being recreated (a rotation, a process death), drop point and all. */
@Composable
fun rememberOrbState(): OrbState = rememberSaveable(saver = OrbState.Saver) { OrbState() }

/**
 * Room a host leaves above its bottom for the orb's home corner: the orb and a gap, or nothing
 * while the orb is hidden, so the host is not squeezed for an orb that is not drawn.
 */
fun orbReservation(orbHidden: Boolean, orbSize: Dp = OrbDefaults.Size): Dp =
    if (orbHidden) 0.dp else orbSize + 8.dp

/**
 * Where to put the orb's panel (top-left, px) given the orb's top-left [orb].
 *
 * End-aligned to the orb, clamped inside [marginPx] of the sides; above the orb if it fits, else
 * below it. Callers constrain height with [panelRoomAt] so the panel never overlaps the orb.
 *
 * @param bottomLimit the lowest y the panel may reach: the layer's height less the sheet/keyboard.
 */
fun panelOrigin(
    orb: Offset,
    orbPx: Float,
    panelW: Float,
    panelH: Float,
    areaW: Float,
    bottomLimit: Float,
    gapPx: Float,
    marginPx: Float,
): Offset {
    val maxX = maxOf(marginPx, areaW - panelW - marginPx)
    val x = (orb.x + orbPx - panelW).coerceIn(marginPx, maxX)
    val above = orb.y - gapPx - panelH
    val below = orb.y + orbPx + gapPx
    val y = when {
        above >= marginPx -> above
        below + panelH <= bottomLimit - marginPx -> below
        else -> marginPx
    }
    return Offset(x, y)
}

/**
 * The tallest the orb's panel may be: the layer's height less the sheet/keyboard clearance and a
 * margin above and below, so a panel pinned to the top margin still ends above the sheet. Taller
 * content scrolls.
 */
fun panelMaxHeight(areaH: Float, bottomClearancePx: Float, marginPx: Float): Float =
    maxOf(0f, areaH - bottomClearancePx - 2 * marginPx)

/**
 * Whether an anchored surface should grow toward layout end. Prefer start when the requested width
 * fits there; otherwise use the roomier side. Both available widths include the original orb.
 */
internal fun OrbBounds.growsTowardEnd(orb: Offset, desiredWidth: Float): Boolean {
    val startRoom = orb.x + orbPx - marginPx
    val endRoom = widthPx - marginPx - orb.x
    return startRoom < desiredWidth && endRoom > startRoom
}

/** Available width including the orb, with the anchor kept on its original edge. */
internal fun OrbBounds.anchoredWidth(orb: Offset, towardEnd: Boolean): Float =
    (if (towardEnd) widthPx - marginPx - orb.x else orb.x + orbPx - marginPx).coerceAtLeast(0f)

/** Start coordinate of an anchored surface; its orb-sized end (or start) stays at the drop point. */
internal fun OrbBounds.anchoredX(orb: Offset, width: Float, towardEnd: Boolean): Float =
    if (towardEnd) orb.x else orb.x + orbPx - width

/** Maximum non-overlapping height above or below the orb, with the edge margins and gap reserved. */
internal fun OrbBounds.panelRoomAt(orb: Offset, gapPx: Float): Float =
    maxOf(0f, orb.y - gapPx - marginPx,
        heightPx - bottomClearancePx - marginPx - orb.y - orbPx - gapPx)
