package compose.conveyance.orb

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyPalette
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OrbShellDesktopTest {
    private val two = listOf(
        OrbButton("a", "A", ConveyWeight.Heroic, OrbIcon.Draw { }),
        OrbButton("b", "B", ConveyWeight.Secondary, OrbIcon.Draw { }),
    )

    private fun clickLabelled(label: String) = SemanticsMatcher("click label $label") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == label
    }

    @Test
    fun aDoubleTapBringsAFadedOrbBack() = runComposeUiTest {
        val state = OrbState()
        setContent { OrbShell(state, sheetClearance = 0.dp, atFullHeight = false, actions = two, onAction = {}, onSubmitPrompt = {}) }
        state.appTouched()
        waitForIdle()
        assertTrue(state.faded)

        onNode(clickLabelled("Bring the orb back")).performTouchInput { doubleClick() }
        waitForIdle()
        assertFalse(state.faded)
    }

    @Test
    fun aSingleTapLeavesAFadedOrbFaded() = runComposeUiTest {
        val state = OrbState()
        setContent { OrbShell(state, sheetClearance = 0.dp, atFullHeight = false, actions = two, onAction = {}, onSubmitPrompt = {}) }
        state.appTouched()
        waitForIdle()
        onNode(clickLabelled("Bring the orb back")).performTouchInput { click() }
        waitForIdle()
        assertTrue(state.faded)
    }

    @Test
    fun theDialogShowsWhatTheHostComposesAndCloses() = runComposeUiTest {
        val state = OrbState()
        val dialog = OrbDialog(width = 300.dp, height = 200.dp) { _ -> Text("anything at all") }
        setContent { OrbShell(state, sheetClearance = 0.dp, atFullHeight = false, actions = two, onAction = {}, onSubmitPrompt = {}, dialog = dialog) }
        onNodeWithText("anything at all").assertDoesNotExist()
        state.openDialog()
        waitForIdle()
        onNodeWithText("anything at all").assertIsDisplayed()
        state.collapse()
        waitForIdle()
        onNodeWithText("anything at all").assertDoesNotExist()
    }

    @Test
    fun aDialogWithNoHeightSizesToItsContent() = runComposeUiTest {
        val state = OrbState()
        val dialog = OrbDialog(width = 300.dp, height = null) { _ -> Text("short") }
        setContent { OrbShell(state, sheetClearance = 0.dp, atFullHeight = false, actions = two, onAction = {}, onSubmitPrompt = {}, dialog = dialog) }
        state.openDialog()
        waitForIdle()
        onNodeWithText("short").assertIsDisplayed()
    }
    @Test
    fun captionsFlipAtTopStartWithoutMovingTheOrb() = runComposeUiTest {
        val state = OrbState()
        state.dragBy(Offset(-10_000f, -10_000f), OrbBounds(1000f, 1000f, 56f, 16f, 0f))
        val actions = listOf(two.first().copy(caption = "I'm signed in"), two.last())
        setContent { OrbShell(state, sheetClearance = 0.dp, atFullHeight = false, actions = actions, onAction = {}, onSubmitPrompt = {}) }
        val before = onNode(clickLabelled("Open actions")).fetchSemanticsNode().boundsInRoot
        state.toggle()
        waitForIdle()
        val after = onNode(clickLabelled("Close actions")).fetchSemanticsNode().boundsInRoot
        val action = onNodeWithContentDescription("A").fetchSemanticsNode().boundsInRoot
        val hint = onNodeWithText("I'm signed in").fetchSemanticsNode().boundsInRoot
        assertEquals(before, after)
        assertEquals(before.center.x, action.center.x, absoluteTolerance = 1f)
        assertTrue(action.top >= before.bottom)
        assertTrue(hint.left >= action.right)
    }

    @Test
    fun promptExpandsRightAtTheStartEdgeWithoutMovingTheFace() = runComposeUiTest {
        val state = OrbState()
        state.dragBy(Offset(-10_000f, 0f), OrbBounds(1000f, 1000f, 56f, 16f, 0f))
        setContent { OrbShell(state, sheetClearance = 0.dp, atFullHeight = false, actions = two, onAction = {}, onSubmitPrompt = {}) }
        val before = onNode(clickLabelled("Open actions")).fetchSemanticsNode().boundsInRoot
        state.openPrompt()
        waitForIdle()
        val anchor = onNode(clickLabelled("Close prompt")).fetchSemanticsNode().boundsInRoot
        assertEquals(before, anchor)
    }
    @Test
    fun completedDragNotifiesHostOnce() = runComposeUiTest {
        val state = OrbState()
        var drops = 0
        setContent { OrbShell(state, 0.dp, false, two, {}, {}, onDrop = { drops++ }) }
        onNode(clickLabelled("Open actions")).performTouchInput { swipe(center, center - Offset(160f, 0f)) }
        waitForIdle()
        assertEquals(1, drops)
        assertTrue(state.dropPoint != null)
        state.returnHome()
        waitForIdle()
        assertEquals(1, drops)
    }

    @Test
    fun hostOwnedReviewIsNotErasedBySubmit() = runComposeUiTest {
        val state = OrbState()
        var submitted = ""
        setContent { OrbShell(state, 0.dp, false, two, {}, { submitted = it }, promptText = "A review", onPromptTextChange = {}) }
        state.openPrompt()
        waitForIdle()
        onNode(clickLabelled("Send")).performClick()
        waitForIdle()
        assertEquals("A review", submitted)
        onNodeWithText("A review").assertIsDisplayed()
    }

    @Test
    fun theOrbWearsTheConveyPaletteUnlessAskedForMaterials() = runComposeUiTest {
        val noir = ConveyPalette(surface = Color(0xFF010101), onSurface = Color(0xFFFEFEFE), outline = Color(0xFF777777), error = Color(0xFFAA0000))
        lateinit var orb: OrbColors
        lateinit var material: OrbColors
        setContent {
            MaterialTheme(darkColorScheme(background = Color.Blue, onBackground = Color.Yellow)) {
                ConveySystem(style = ConveyStyle(palette = noir)) {
                    orb = orbColors()
                    material = orbMaterialColors()
                }
            }
        }
        waitForIdle()
        assertEquals(listOf(noir.surface, noir.onSurface, noir.onSurfaceVariant, noir.outline, noir.error), listOf(orb.face, orb.rim, orb.quiet, orb.quietRim, orb.destructive))
        assertEquals(OrbAmber to Color.Black, orb.hero to orb.onHero)
        assertEquals(Color.Blue to Color.Yellow, material.face to material.rim)
    }
}
