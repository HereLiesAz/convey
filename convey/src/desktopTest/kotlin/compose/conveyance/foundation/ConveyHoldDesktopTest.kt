package compose.conveyance.foundation

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** A hold, however it is started: the same time to change your mind, whoever is asking. */
@OptIn(ExperimentalTestApi::class)
class ConveyHoldDesktopTest {
    private fun state(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    @Test
    fun heldShortItIsLetGoAndHeldFullItConfirmsOnce() = runComposeUiTest {
        var confirmed = 0
        var cancelled = 0
        setContent { ConveyHold({ confirmed++ }, Modifier.testTag("row"), holdMillis = 600L, onCancel = { cancelled++ }) }
        val hold = onNodeWithTag("row", useUnmergedTree = true)
        mainClock.autoAdvance = false
        hold.performTouchInput { down(center) }
        mainClock.advanceTimeBy(300)
        hold.performTouchInput { up() }
        mainClock.advanceTimeBy(1_000)
        assertEquals(0 to 1, confirmed to cancelled)
        hold.performTouchInput { down(center) }
        mainClock.advanceTimeBy(700)
        hold.performTouchInput { up() }
        mainClock.advanceTimeBy(500)
        assertEquals(1 to 1, confirmed to cancelled)
    }

    @Test
    fun aScreenReaderStartsTheHoldAndDoesNotSkipIt() = runComposeUiTest {
        var confirmed = 0
        setContent { ConveyHold({ confirmed++ }, holdMillis = 600L, confirmActionLabel = "Delete") }
        val hold = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        fun action() = hold.fetchSemanticsNode().config[SemanticsActions.OnLongClick].label
        assertEquals("Delete", action())
        mainClock.autoAdvance = false
        hold.performSemanticsAction(SemanticsActions.OnLongClick)
        mainClock.advanceTimeBy(300)
        assertEquals(0, confirmed, "asking is not confirming")
        assertEquals("Stop", action())
        hold.assert(state("Holding"))
        mainClock.advanceTimeBy(500)
        assertEquals(1, confirmed)
    }

    @Test
    fun aScreenReaderCanLetGo() = runComposeUiTest {
        var confirmed = 0
        var cancelled = 0
        setContent { ConveyHold({ confirmed++ }, holdMillis = 600L, onCancel = { cancelled++ }) }
        val hold = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        mainClock.autoAdvance = false
        hold.performSemanticsAction(SemanticsActions.OnLongClick)
        mainClock.advanceTimeBy(300)
        hold.performSemanticsAction(SemanticsActions.OnLongClick)
        mainClock.advanceTimeBy(2_000)
        assertEquals(0 to 1, confirmed to cancelled)
    }

    @Test
    fun aKeyHoldsAndLosingFocusLetsGo() = runComposeUiTest {
        var confirmed = 0
        setContent {
            Column {
                ConveyHold({ confirmed++ }, holdMillis = 600L)
                Box(Modifier.testTag("other").size(20.dp).focusable())
            }
        }
        val hold = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        mainClock.autoAdvance = false
        hold.requestFocus()
        hold.performKeyInput { keyDown(Key.Enter) }
        mainClock.advanceTimeBy(300)
        onNodeWithTag("other").requestFocus()
        mainClock.advanceTimeBy(2_000)
        assertEquals(0, confirmed, "the key's release would have gone elsewhere")
        onNodeWithTag("other").performKeyInput { keyUp(Key.Enter) }
        hold.requestFocus()
        hold.performKeyInput { keyDown(Key.Enter) }
        mainClock.advanceTimeBy(700)
        hold.performKeyInput { keyUp(Key.Enter) }
        assertEquals(1, confirmed)
    }

    @Test
    fun blockedItRefusesAndResidueUndoes() = runComposeUiTest {
        var refused = 0
        var undone = 0
        var confirmed = 0
        var held by mutableStateOf(ConveyState.Blocked)
        setContent {
            ConveyHold(
                { confirmed++ }, state = held, labels = ConveyLabels(blocked = "Needs a name", residue = "Deleted. Undo"),
                onRefused = { refused++ }, onUndo = { undone++ },
            )
        }
        val hold = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
        hold.assert(state("Needs a name")).performSemanticsAction(SemanticsActions.OnLongClick)
        waitForIdle()
        assertEquals(1, refused)
        held = ConveyState.Residue
        waitForIdle()
        onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Deleted. Undo"))).performClick()
        waitForIdle()
        assertEquals(1, undone)
        assertEquals(0, confirmed)
    }
}
