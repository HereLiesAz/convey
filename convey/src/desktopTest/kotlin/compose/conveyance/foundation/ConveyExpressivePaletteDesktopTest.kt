package compose.conveyance.foundation

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyPalette
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import compose.conveyance.settled
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** The expressive badges, tile and offer draw from the style's palette, not the reference colours. */
class ConveyExpressivePaletteDesktopTest {

    private val palette = ConveyPalette.Default.copy(secondaryContainer = Color(0xFF00C853))

    private fun paints(x: Int, y: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(width = 200, height = 200, density = Density(1f)) {
            ConveySystem(style = ConveyStyle(palette = palette), onViolation = {}) { content() }
        }
        try {
            val argb = scene.settled().getRGB(x, y)
            val want = palette.secondaryContainer.toArgb()
            assertTrue(
                listOf(16, 8, 0).all { abs(((argb shr it) and 0xFF) - ((want shr it) and 0xFF)) <= 6 },
                "painted ${Integer.toHexString(argb)}, palette says ${Integer.toHexString(want)}",
            )
        } finally {
            scene.close()
        }
    }

    @Test
    fun badge() = paints(48, 48) {
        ConveyExpressiveBadge(label = "", shapeName = "circle", weight = ConveyWeight.Secondary, size = 96.dp)
    }

    // Inside the 64dp primary shape, clear of the accent.
    @Test
    fun compoundBadge() = paints(32, 32) {
        ConveyExpressiveCompoundBadge(label = "", shapeName = "circle", weight = ConveyWeight.Secondary)
    }

    @Test
    fun tile() = paints(48, 8) {
        ConveyExpressiveTile(label = "", shapeName = "square", weight = ConveyWeight.Secondary, modifier = Modifier.size(96.dp))
    }

    @Test
    fun offer() = paints(48, 48) {
        ConveyExpressiveOffer(purpose = "Send", phase = ConveyOfferPhase.Invite, onInvoke = {}, weight = ConveyWeight.Secondary, modifier = Modifier.size(96.dp)) {}
    }
}
