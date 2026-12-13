package compose.conveyance

import androidx.compose.ui.graphics.Color
import compose.conveyance.tokens.ConveyColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ConveyPaletteTest {
    @Test
    fun theDefaultPaletteIsTheReferenceColours() {
        val p = ConveyPalette.Default
        assertEquals(ConveyColor.Primary, p.primary)
        assertEquals(ConveyColor.SurfaceContainer, p.surfaceContainer)
        assertEquals(ConveyColor.SurfaceContainerHigh, p.surfaceContainerHigh)
        assertEquals(ConveyColor.InverseSurface, p.inverseSurface)
        assertEquals(ConveyColor.InverseOnSurface, p.inverseOnSurface)
        assertEquals(ConveyColor.ErrorContainer, p.errorContainer)
        assertEquals(ConveyColor.Scrim, p.scrim)
    }

    @Test
    fun aStyleWithoutAPaletteUsesTheDefault() {
        assertEquals(ConveyPalette.Default, ConveyStyle().palette)
    }

    @Test
    fun aRoleCanBeOverriddenWithoutTouchingTheRest() {
        val dark = Color(0xFF0B0B0B)
        val palette = ConveyPalette.Default.copy(inverseSurface = dark)
        assertEquals(dark, palette.inverseSurface)
        assertNotEquals(ConveyPalette.Default, palette)
        assertEquals(ConveyColor.SurfaceContainer, palette.surfaceContainer)
        assertEquals(dark, ConveyStyle(palette = palette).palette.inverseSurface)
    }
}
