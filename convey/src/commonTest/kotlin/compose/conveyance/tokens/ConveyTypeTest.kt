package compose.conveyance.tokens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConveyTypeTest {

    @Test
    fun theAxesAreTheFontsPublishedRanges() {
        assertEquals(ConveyTypeAxis("wght", 100f, 900f, 400f), ConveyTypeAxis.Weight)
        assertEquals(ConveyTypeAxis("wdth", 0f, 100f, 100f), ConveyTypeAxis.Width)
        assertEquals(ConveyTypeAxis("SERF", 0f, 100f, 0f), ConveyTypeAxis.Serif)
        assertEquals(ConveyTypeAxis("GRAD", -50f, 50f, 0f), ConveyTypeAxis.Grade)
    }

    @Test
    fun presetsCoverEveryWeightAndBothSerifSettings() {
        val weights = listOf(
            ConveyTypePreset.Thin, ConveyTypePreset.ExtraLight, ConveyTypePreset.Light, ConveyTypePreset.Regular,
            ConveyTypePreset.Medium, ConveyTypePreset.SemiBold, ConveyTypePreset.Bold, ConveyTypePreset.ExtraBold,
            ConveyTypePreset.Black,
        ).map { it.weight }
        assertEquals(listOf(100f, 200f, 300f, 400f, 500f, 600f, 700f, 800f, 900f), weights)
        assertEquals(0f, ConveyTypePreset.Sans.serif)
        assertEquals(100f, ConveyTypePreset.Slab.serif)
        assertEquals(0f, ConveyTypePreset.Mono.width)
    }

    @Test
    fun everyPresetLiesInsideItsAxes() {
        listOf(
            ConveyTypePreset.Thin, ConveyTypePreset.Black, ConveyTypePreset.Condensed, ConveyTypePreset.Mono,
            ConveyTypePreset.Sans, ConveyTypePreset.Slab,
        ).forEach {
            assertEquals(it.weight, ConveyTypeAxis.Weight.clamp(it.weight))
            assertEquals(it.width, ConveyTypeAxis.Width.clamp(it.width))
            assertEquals(it.serif, ConveyTypeAxis.Serif.clamp(it.serif))
        }
        assertEquals(0f, ConveyTypeAxis.Width.clamp(-5f))
        assertTrue(ConveyTypeAxis.Weight.clamp(50f) == 100f)
    }
}
