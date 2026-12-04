package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import compose.conveyance.conveyWeight
import compose.conveyance.settled
import compose.conveyance.tokens.ConveyColor
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Composed regression checks for the known bugs cleared together (see `ConveyKnownBugsTest`). */
@OptIn(ExperimentalTestApi::class)
class ConveyKnownBugsDesktopTest {

    @Test
    fun theNavigationBarIsAGroupOfTabsThatSaysWhichIsSelected() = runComposeUiTest {
        setContent {
            ConveyNavigationBar(
                destinations = listOf("Inbox", "Sent"),
                selected = "Sent",
                onSelect = {},
                icon = { _, _ -> },
                label = { dest, _ -> Text(dest) },
            )
        }
        val tabs = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        assertEquals(2, tabs.fetchSemanticsNodes().size, "every destination is a tab")
        onNodeWithText("Sent", useUnmergedTree = false).assertIsSelected()
        onNodeWithText("Inbox", useUnmergedTree = false).assertIsNotSelected()
    }

    /** The centre pixel of a 96dp heroic expressive offer, with or without a second Heroic on screen. */
    private fun offerFill(contender: Boolean): Int {
        val scene = ImageComposeScene(width = 200, height = 200, density = Density(1f)) {
            ConveySystem(onViolation = {}) {
                Column {
                    ConveyExpressiveOffer(
                        purpose = "Send",
                        phase = ConveyOfferPhase.Invite,
                        onInvoke = {},
                        weight = ConveyWeight.Heroic,
                        modifier = Modifier.size(96.dp),
                    ) { }
                    if (contender) Box(Modifier.size(40.dp).conveyWeight(ConveyWeight.Heroic))
                }
            }
        }
        try {
            return scene.settled().getRGB(48, 48)
        } finally {
            scene.close()
        }
    }

    private fun near(argb: Int, color: Color): Boolean {
        val want = color.toArgb()
        return listOf(16, 8, 0).all { shift -> abs(((argb shr shift) and 0xFF) - ((want shr shift) and 0xFF)) <= 6 }
    }

    @Test
    fun anExpressiveOfferPaintsTheWeightItResolvesToNotTheOneItDeclared() {
        val alone = offerFill(contender = false)
        assertTrue(near(alone, ConveyColor.containerFor(ConveyWeight.Heroic)), "alone it paints Heroic: ${Integer.toHexString(alone)}")
        val demoted = offerFill(contender = true)
        assertTrue(
            near(demoted, ConveyColor.containerFor(ConveyWeight.Primary)),
            "a second Heroic demotes it, and it repaints one rung down: ${Integer.toHexString(demoted)}",
        )
    }
}
