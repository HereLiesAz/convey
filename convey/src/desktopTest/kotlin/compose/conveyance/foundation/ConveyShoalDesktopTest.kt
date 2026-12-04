package compose.conveyance.foundation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveyShoal] composed headlessly on the desktop: a long press starts a selection, a tap then
 * toggles without reaching the row's own click, the acts appear with the selection, and a bulk
 * destroy leaves one Ghost that restores. Not a judgement of how the lean looks.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConveyShoalDesktopTest {

    private fun hasLiveText(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    @Test
    fun longPressSelectsThenATapTogglesInsteadOfClicking() = runComposeUiTest {
        var selected by mutableStateOf(emptySet<String>())
        var rowClicks = 0
        setContent {
            ConveyShoal(
                ids = listOf("a", "b", "c"),
                selected = selected,
                onSelect = { selected = it.selected.toSet() },
                label = "Messages",
            ) { id, _ ->
                Text("Row $id", Modifier.width(200.dp).height(40.dp).clickable { rowClicks++ })
            }
        }
        onNodeWithText("Row a").performClick()
        waitForIdle()
        assertEquals(1, rowClicks, "with nothing selected a tap is the row's own")
        assertEquals(emptySet(), selected)

        onNodeWithText("Row b").performTouchInput { longClick() }
        waitForIdle()
        assertEquals(setOf("b"), selected)
        assertEquals(1, rowClicks, "the long press does not also click")

        onNodeWithText("Row c").performClick()
        waitForIdle()
        assertEquals(setOf("b", "c"), selected)
        assertEquals(1, rowClicks, "while selecting, a tap toggles")
        onNode(hasLiveText("2 selected")).assertExists()
    }

    @Test
    fun aBulkDestroyLeavesOneGhostThatRestoresTheBatch() = runComposeUiTest {
        var selected by mutableStateOf(setOf("a", "b"))
        val commits = mutableListOf<List<String>>()
        lateinit var state: ConveyShoalState
        setContent {
            state = rememberConveyShoalState(onCommit = { commits += it })
            ConveyShoal(
                ids = listOf("a", "b", "c"),
                selected = selected,
                onSelect = { selected = it.selected.toSet() },
                state = state,
                acts = { Text("Delete", Modifier.clickable { destroySelection() }) },
            ) { id, _ -> Text("Row $id", Modifier.width(200.dp).height(40.dp)) }
        }
        onNodeWithText("Delete").performClick()
        waitForIdle()
        onNodeWithText("Row a").assertDoesNotExist()
        onNodeWithText("Undo · 2").assertExists()
        assertEquals(emptySet(), selected, "the destroyed leave the selection")

        onNodeWithContentDescription("Restore 2 items").performClick()
        waitForIdle()
        onNodeWithText("Row a").assertExists()
        assertEquals(setOf("a", "b"), selected, "restored items come back selected")
        assertEquals(emptyList(), commits)
    }

    @Test
    fun aPointerDeleteLeavesFocusAloneAndTheWindowRunsOut() = runComposeUiTest {
        var selected by mutableStateOf(setOf("a", "b"))
        val commits = mutableListOf<List<String>>()
        setContent {
            val state = rememberConveyShoalState(windowMillis = 1_000L, onCommit = { commits += it })
            ConveyShoal(
                ids = listOf("a", "b", "c"),
                selected = selected,
                onSelect = { selected = it.selected.toSet() },
                state = state,
                acts = { Text("Delete", Modifier.clickable { destroySelection() }) },
            ) { id, _ -> Text("Row $id", Modifier.width(200.dp).height(40.dp)) }
        }
        onNodeWithText("Delete").performClick()
        waitForIdle()
        // A press focuses the clickable on desktop, but a pointer delete is not a keyboard one: the
        // Ghost does not take focus (which would hold the window).
        onNodeWithContentDescription("Restore 2 items").assertIsNotFocused()
        mainClock.advanceTimeBy(1_500L)
        waitUntil(timeoutMillis = 5_000L) { commits.isNotEmpty() }
        assertEquals(listOf(listOf("a", "b")), commits)
    }

    @Test
    fun aKeyboardDeleteMovesFocusToTheGhost() = runComposeUiTest {
        var selected by mutableStateOf(setOf("a", "b"))
        setContent {
            ConveyShoal(
                ids = listOf("a", "b", "c"),
                selected = selected,
                onSelect = { selected = it.selected.toSet() },
                acts = { Text("Delete", Modifier.clickable { destroySelection() }) },
            ) { id, _ -> Text("Row $id", Modifier.width(200.dp).height(40.dp)) }
        }
        onNodeWithText("Delete").performSemanticsAction(SemanticsActions.RequestFocus)
        onNodeWithText("Delete").performKeyInput { pressKey(Key.Enter) }
        waitForIdle()
        // Focus follows the subject: the deleted batch's residue, not the vanished acts.
        onNodeWithContentDescription("Restore 2 items").assertIsFocused()
    }

    @Test
    fun aSelectedRowPublishesItsSelection() = runComposeUiTest {
        setContent {
            ConveyShoal(ids = listOf("a", "b"), selected = setOf("a"), onSelect = {}) { id, _ ->
                Text("Row $id", Modifier.width(200.dp).height(40.dp))
            }
        }
        onNode(SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertIsSelected()
    }
}
