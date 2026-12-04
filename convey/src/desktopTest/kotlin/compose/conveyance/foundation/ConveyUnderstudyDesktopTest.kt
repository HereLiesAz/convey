package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveyUnderstudy] composed headlessly on the desktop: the example is read once and not
 * operable, the first real item folds it to a 28 dp Ghost that brings it back, and the window
 * ends it for good. Not a judgement of how the performance looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyUnderstudyDesktopTest {

    private fun described(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    private val ghost = "Example note removed. Press to bring it back"

    @Test
    fun theExampleIsReadOnceAndHiddenFromAccessibilityServices() = runComposeUiTest {
        setContent {
            val state = rememberConveyUnderstudyState()
            ConveyUnderstudy(state, itemCount = 0, name = "Groceries", label = "note") {
                Step("swipe to archive") { Text("Archive") }
                Text("Groceries")
            }
        }
        waitForIdle()
        onNode(described("Example note: Groceries. Swipe to archive")).assertExists()
        onAllNodesWithText("Groceries").assertCountEquals(0)
    }

    @Test
    fun theFirstRealItemFoldsItToAThinGhostThatBringsItBack() = runComposeUiTest {
        var count by mutableIntStateOf(0)
        lateinit var state: ConveyUnderstudyState
        setContent {
            state = rememberConveyUnderstudyState()
            ConveyUnderstudy(state, itemCount = count, name = "Groceries", label = "note", items = {
                repeat(count) { Text("Letter $it") }
            }) {
                Text("Groceries")
            }
        }
        waitForIdle()
        onNode(described(ghost)).assertDoesNotExist()
        runOnIdle { count = 1 }
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Ghost, state.phase)
        onNode(described(ghost)).assertExists().assertHeightIsEqualTo(28.dp)
        onNodeWithText("Letter 0").assertExists()
        onNode(described(ghost)).performClick()
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Resting, state.phase)
        onNode(described(ghost)).assertDoesNotExist()
        onNode(described("Example note back")).assertExists()
    }

    @Test
    fun theWindowPassingRemovesItForGoodAndTellsTheApp() = runComposeUiTest {
        var count by mutableIntStateOf(0)
        var dismissed = 0
        lateinit var state: ConveyUnderstudyState
        setContent {
            state = rememberConveyUnderstudyState(windowMillis = 500, onDismiss = { dismissed++ })
            ConveyUnderstudy(state, itemCount = count, name = "Groceries", label = "note") { Text("Groceries") }
        }
        waitForIdle()
        runOnIdle { count = 1 }
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Ghost, state.phase)
        mainClock.advanceTimeBy(600)
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Gone, state.phase)
        assertEquals(1, dismissed)
        onNode(described(ghost)).assertDoesNotExist()
        runOnIdle { count = 0 }
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Gone, state.phase)
    }

    @Test
    fun aCollectionThatStartsFullNeverShowsIt() = runComposeUiTest {
        lateinit var state: ConveyUnderstudyState
        setContent {
            state = rememberConveyUnderstudyState()
            Column(Modifier) {
                ConveyUnderstudy(state, itemCount = 2, name = "Groceries", label = "note") { Text("Groceries") }
            }
        }
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Gone, state.phase)
        onAllNodesWithText("Groceries").assertCountEquals(0)
    }
}
