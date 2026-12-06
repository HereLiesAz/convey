package compose.conveyance.tokens

import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.font.FontFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Composes [conveyTypeFontFamily] for real. [ConveyFontResourceTest] only reads the font files off
 * disk; this goes through Compose Resources' own ID lookup, which is where a resource ID that
 * resolves to more than one file (for example a `.ttf` and a `.woff2` sharing a stem) throws.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConveyTypeFontFamilyTest {

    @Test
    fun conveyTypeFontFamilyComposesAndRendersForEveryPreset() = runComposeUiTest {
        val families = mutableListOf<FontFamily>()
        setContent {
            for (preset in listOf(
                ConveyTypePreset.Thin, ConveyTypePreset.Regular, ConveyTypePreset.Bold,
                ConveyTypePreset.Condensed, ConveyTypePreset.Slab, ConveyTypePreset.Sans, ConveyTypePreset.Mono,
                ConveyTypePreset.ExtraLight, ConveyTypePreset.Light, ConveyTypePreset.SemiBold, ConveyTypePreset.ExtraBold,
            )) {
                val family = conveyTypeFontFamily(preset)
                families += family
                Text("Azrienoch", fontFamily = family)
            }
        }
        waitForIdle()

        assertEquals(11, families.size)
        families.forEach { assertNotNull(it) }
    }

    @Test
    fun defaultVariationComposes() = runComposeUiTest {
        var family: FontFamily? = null
        setContent {
            family = conveyTypeFontFamily()
            Text("Azrienoch", fontFamily = family)
        }
        waitForIdle()
        assertNotNull(family)
    }
}
