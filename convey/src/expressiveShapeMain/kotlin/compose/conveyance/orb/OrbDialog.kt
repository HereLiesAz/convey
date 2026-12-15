package compose.conveyance.orb

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A dialog the orb opens above or below itself, holding whatever the host composes: a text area, a form, a list, an image,
 * markup. The library draws only the frame (the orb's face colour and rim, rounded) and the box; the content and its
 * format are the host's. Opened with [OrbState.openDialog], closed by [OrbState.collapse], by tapping the orb, or by
 * the `close` the content is handed.
 *
 * @param width the width the developer wants; the dialog never exceeds the horizontal room on the chosen side of the orb.
 * @param height the height the developer wants, clamped to the available room above or below the orb; `null` sizes the dialog to its content (up to what
 *   the layer allows), so it grows and shrinks as the content does. The content scrolls if it needs more than is allowed.
 * @param content the dialog's body, given a function that closes it.
 */
@Immutable
class OrbDialog(
    val width: Dp = 320.dp,
    val height: Dp? = 280.dp,
    val content: @Composable (close: () -> Unit) -> Unit,
)
