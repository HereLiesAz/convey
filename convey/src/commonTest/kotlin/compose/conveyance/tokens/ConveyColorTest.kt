package compose.conveyance.tokens

import androidx.compose.ui.graphics.Color
import compose.conveyance.ConveyWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ConveyColorTest {

    @Test
    fun theDarkSurfaceAndItsContainersAreTheirPublishedM3Values() {
        assertEquals(Color(0xFF141218), ConveyColor.Surface)
        assertEquals(Color(0xFF0F0D13), ConveyColor.SurfaceContainerLowest)
        assertEquals(Color(0xFF1D1B20), ConveyColor.SurfaceContainerLow)
        assertEquals(Color(0xFF211F26), ConveyColor.SurfaceContainer)
        assertEquals(Color(0xFF2B2930), ConveyColor.SurfaceContainerHigh)
        assertEquals(Color(0xFF36343B), ConveyColor.SurfaceContainerHighest)
        assertEquals(Color(0xFF3B383E), ConveyColor.SurfaceBright)
        assertEquals(Color(0xFFE6E0E9), ConveyColor.OnSurface)
        assertEquals(Color(0xFFE6E0E9), ConveyColor.InverseSurface)
        assertEquals(Color(0xFF322F35), ConveyColor.InverseOnSurface)
    }

    @Test
    fun containersGetLighterWithElevation() {
        val steps = listOf(
            ConveyColor.SurfaceContainerLowest, ConveyColor.SurfaceContainerLow, ConveyColor.SurfaceContainer,
            ConveyColor.SurfaceContainerHigh, ConveyColor.SurfaceContainerHighest,
        )
        for (i in 1 until steps.size) {
            assertTrue(steps[i].red + steps[i].green + steps[i].blue > steps[i - 1].red + steps[i - 1].green + steps[i - 1].blue)
        }
    }

    @Test
    fun everyWeightsContentIsReadableOnItsContainer() {
        for (weight in ConveyWeight.entries) {
            val ratio = ConveyColor.contrastRatio(ConveyColor.containerFor(weight), ConveyColor.contentFor(weight))
            assertTrue(ratio >= 4.5f, "$weight: contrast $ratio is below WCAG AA for text")
        }
    }

    @Test
    fun everyWeightHasItsOwnContainer() {
        val containers = ConveyWeight.entries.map { ConveyColor.containerFor(it) }
        assertEquals(ConveyWeight.entries.size, containers.toSet().size, "two weights share a container: $containers")
        assertEquals(ConveyColor.Primary, ConveyColor.containerFor(ConveyWeight.Heroic))
        assertEquals(ConveyColor.TertiaryContainer, ConveyColor.containerFor(ConveyWeight.Tertiary))
    }

    @Test
    fun contrastRatioSpansOneToTwentyOne() {
        assertEquals(21f, ConveyColor.contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, ConveyColor.contrastRatio(Color.Red, Color.Red), 0.001f)
    }

    @Test
    fun onColorIsBlackOnLightAndWhiteOnDark() {
        assertEquals(Color.Black, ConveyColor.onColor(Color.White))
        assertEquals(Color.White, ConveyColor.onColor(Color.Black))
        assertEquals(Color.Black, ConveyColor.onColor(ConveyColor.Primary))
        assertEquals(Color.White, ConveyColor.onColor(ConveyColor.PrimaryContainer))
    }

    @Test
    fun onColorNeverMatchesItsBackgroundAndAlwaysReadsAcrossTheScheme() {
        val backgrounds = listOf(
            ConveyColor.Primary, ConveyColor.PrimaryContainer, ConveyColor.Surface, ConveyColor.Error,
            ConveyColor.Warning, ConveyColor.Success, ConveyColor.SurfaceContainerHighest, Color.Gray,
        )
        for (background in backgrounds) {
            val on = ConveyColor.onColor(background)
            assertNotEquals(background, on)
            assertTrue(ConveyColor.contrastRatio(background, on) >= 4.5f, "$background gets only ${ConveyColor.contrastRatio(background, on)}")
        }
    }
}
