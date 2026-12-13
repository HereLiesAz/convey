package compose.conveyance

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class ConveyStyleTest {

    @Test
    fun defaultStyleIsMonoPillComfortableAtNormalSpeed() {
        val style = ConveyStyle()
        assertEquals(ConveyTone.Mono, style.tone)
        assertEquals(ConveyShapeSet.Pill, style.shape)
        assertEquals(ConveyDensity.Comfortable, style.density)
        assertEquals(1f, style.motionSpeed)
        assertEquals(false, style.reduceMotion)
    }

    @Test
    fun monoCarriesEmphasisByInversion() {
        assertEquals(ConveyColor.OnSurface, ConveyTone.Mono.accent)
        assertEquals(ConveyColor.Surface, ConveyTone.Mono.onAccent)
        assertNotEquals(ConveyTone.Mono.accent, ConveyTone.Mono.onAccent)
    }

    @Test
    fun anAccentToneCarriesItsOwnOnAccent() {
        val tone = ConveyTone.Accent(Color(0xFF8C5CFF), Color.White)
        assertEquals(Color(0xFF8C5CFF), tone.accent)
        assertEquals(Color.White, tone.onAccent)
    }

    @Test
    fun densityHeightsAre44And52And64() {
        assertEquals(44.dp, ConveyDensity.Compact.controlHeight)
        assertEquals(52.dp, ConveyDensity.Comfortable.controlHeight)
        assertEquals(64.dp, ConveyDensity.Spacious.controlHeight)
    }

    @Test
    fun shapeSetsNameTheLibraryShapes() {
        assertEquals(ConveyShape.Circle, ConveyShapeSet.Pill.control)
        assertEquals(ConveyShape.Large, ConveyShapeSet.Soft.control)
        assertEquals(ConveyShape.Squircle, ConveyShapeSet.Organic.surface)
        assertEquals(ConveyShape.None, ConveyShapeSet.Rectangle.control)
        assertEquals(ConveyShape.None, ConveyShapeSet.Rectangle.surface)
    }

    @Test
    fun aShapeSetCanBeBuiltFromAnyTwoShapes() {
        val set = ConveyShapeSet(control = ConveyShape.Cut, surface = ConveyShape.Small)
        assertEquals(ConveyShape.Cut, set.control)
        assertEquals(ConveyShape.Small, set.surface)
        assertEquals(ConveyShapeSet.Pill, ConveyShapeSet(ConveyShape.Circle, ConveyShape.ExtraLarge))
    }

    @Test
    fun aNonPositiveMotionSpeedIsRejected() {
        assertFailsWith<IllegalArgumentException> { ConveyStyle(motionSpeed = 0f) }
    }

    @Test
    fun aStyleHasNoFontFamilyUnlessGivenOne() {
        assertEquals(null, ConveyStyle().fontFamily)
        assertEquals(androidx.compose.ui.text.font.FontFamily.Serif, ConveyStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif).fontFamily)
    }
}
