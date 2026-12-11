package compose.conveyance.orb

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyWeight
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OrbShellDesktopTest {
    private val two = listOf(
        OrbButton("a", "A", ConveyWeight.Heroic, OrbIcon.Vector(Icons.Filled.Check)),
        OrbButton("b", "B", ConveyWeight.Secondary, OrbIcon.Vector(Icons.Filled.Check)),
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
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertDoesNotExist() = assertDoesNotExist()
