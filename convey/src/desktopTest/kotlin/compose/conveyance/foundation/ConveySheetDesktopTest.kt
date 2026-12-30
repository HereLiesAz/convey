package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A sheet opened, left, refused, and taken back. */
@OptIn(ExperimentalTestApi::class)
class ConveySheetDesktopTest {
    private fun state(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private val sheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Note")

    @Test
    fun itOpensTakesFocusAndAsksToBeClosed() = runComposeUiTest {
        var open by mutableStateOf(false)
        setContent { ConveySystem { ConveySheet(open, "Note", { open = false }) { Text("body") } } }
        onNodeWithText("body").assertDoesNotExist()
        open = true
        waitForIdle()
        onNodeWithText("body").assertIsDisplayed()
        onNode(sheet).assert(state("open")).assert(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
        onNode(sheet).performKeyInput { keyDown(Key.Escape); keyUp(Key.Escape) }
        waitForIdle()
        onNodeWithText("body").assertDoesNotExist()
    }

    @Test
    fun blockedOrWorkingItSaysWhyAndStays() = runComposeUiTest {
        var closed = 0
        var refused = 0
        var held by mutableStateOf(ConveyState.Blocked)
        setContent {
            // The working bar loops for as long as it works, unless the policy says otherwise.
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                ConveySheet(
                    true, "Note", { closed++ }, state = held,
                    labels = ConveyLabels(blocked = "Needs a title", yielding = "Saving"), onBlockedDismiss = { refused++ },
                ) { Text("body") }
            }
        }
        onNode(sheet).assert(state("Needs a title")).performSemanticsAction(SemanticsActions.Dismiss)
        onNodeWithText("Needs a title").assertIsDisplayed()
        held = ConveyState.Yielding
        onNode(sheet).assert(state("Saving")).performSemanticsAction(SemanticsActions.Dismiss)
        assertEquals(0 to 2, closed to refused)
        held = ConveyState.Rest
        onNode(sheet).performSemanticsAction(SemanticsActions.Dismiss)
        assertEquals(1 to 2, closed to refused)
    }

    @Test
    fun leavingBehindAnUndoThatBringsItBack() = runComposeUiTest {
        var open by mutableStateOf(true)
        var held by mutableStateOf(ConveyState.Rest)
        setContent {
            Box(Modifier.size(400.dp)) {
                ConveySheet(
                    open, "Note", { open = false; held = ConveyState.Residue }, state = held,
                    labels = ConveyLabels(residue = "Note discarded. Undo"),
                    onUndo = { open = true; held = ConveyState.Rest },
                ) { Text("body") }
            }
        }
        val undo = onNodeWithContentDescription("Note discarded. Undo")
        undo.assertDoesNotExist()
        onNode(sheet).performSemanticsAction(SemanticsActions.Dismiss)
        waitForIdle()
        onNodeWithText("body").assertDoesNotExist()
        val b = undo.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(200f, (b.left + b.right).value / 2f, 1f)
        assertEquals(400f * 0.84f, (b.top + b.bottom).value / 2f, 1f)
        undo.performClick()
        waitForIdle()
        onNodeWithText("body").assertIsDisplayed()
        undo.assertDoesNotExist()
    }

    @Test
    fun theUndoStandsBesideTheControlItCameFrom() = runComposeUiTest {
        setContent {
            ConveySystem {
                Box(Modifier.size(400.dp)) {
                    Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
                        Box(Modifier.size(60.dp).testTag("write").conveyOrigin("write"))
                    }
                    ConveySheet(
                        false, "Note", {}, Modifier.fillMaxSize(), state = ConveyState.Residue, originKey = "write", onUndo = {},
                    ) { Text("body") }
                }
            }
        }
        waitForIdle()
        val control = onNodeWithTag("write").getUnclippedBoundsInRoot()
        val undo = onNodeWithContentDescription("Closed. Undo").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(undo.bottom <= control.top, "it does not cover the control")
        assertTrue(control.top - undo.bottom < 20.dp && undo.right <= 400.dp)
    }

    @Test
    fun withoutAnUndoNothingIsLeft() = runComposeUiTest {
        setContent { ConveySheet(false, "Note", {}, state = ConveyState.Residue) { Text("body") } }
        onNodeWithContentDescription("Closed. Undo").assertDoesNotExist()
    }
}
