package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** [ConveyDogEar] under two fingers, and its place in the Tab order. */
@OptIn(ExperimentalTestApi::class)
class ConveyDogEarTouchDesktopTest {

    private fun kept(name: String) = SemanticsMatcher.expectValue(
        SemanticsProperties.ContentDescription,
        listOf("Draft kept for “$name”. Press to save it, Delete to discard it"),
    )

    @Test
    fun aSecondFingerIsRefusedWhileOneDrags() = runComposeUiTest {
        var commits = 0
        lateinit var state: ConveyDogEarState<String>
        setContent {
            state = rememberConveyDogEarState(onCommit = { _, _, _ -> commits++ })
            ConveyDogEar(state) {
                Column {
                    Item("n1", Modifier.size(240.dp, 96.dp), name = "Groceries") { Text("Groceries") }
                    Item("n2", Modifier.size(240.dp, 96.dp), name = "Letter") { Text("Letter") }
                }
            }
        }
        runOnIdle {
            state.fold("n1", "milk")
            state.fold("n2", "dear")
        }
        waitForIdle()
        val first = onNode(kept("Groceries")).fetchSemanticsNode().boundsInRoot.center
        val second = onNode(kept("Letter")).fetchSemanticsNode().boundsInRoot.center
        onRoot().performTouchInput {
            val far = Offset(-120.dp.toPx(), 20.dp.toPx())
            down(0, first)
            moveTo(0, first + far)
            down(1, second)
            moveTo(1, second + far)
            up(1)
            down(1, second)
            up(1)
        }
        waitForIdle()
        assertEquals(ConveyDogEarPhase.Folded, state.stateOf("n2"))
        assertEquals(0, commits)
        onRoot().performTouchInput { up(0) }
        waitForIdle()
        assertEquals(ConveyDogEarPhase.Torn, state.stateOf("n1"))
        // The finger lifted, so the next one is accepted.
        onRoot().performTouchInput {
            down(0, second)
            up(0)
        }
        waitForIdle()
        assertEquals(1, commits)
    }

    @Test
    fun tabReachesEachFoldRightAfterItsRow() = runComposeUiTest {
        lateinit var state: ConveyDogEarState<String>
        setContent {
            state = rememberConveyDogEarState()
            ConveyDogEar(state) {
                Column {
                    Item("n1", name = "Groceries") { Button(onClick = {}) { Text("Groceries row") } }
                    Item("n2", name = "Letter") { Button(onClick = {}) { Text("Letter row") } }
                }
            }
        }
        runOnIdle {
            state.fold("n1", "milk")
            state.fold("n2", "dear")
        }
        waitForIdle()
        onNodeWithText("Groceries row").performSemanticsAction(SemanticsActions.RequestFocus)
        onNodeWithText("Groceries row").performKeyInput { pressKey(Key.Tab) }
        onNode(kept("Groceries")).assertIsFocused()
        onNode(kept("Groceries")).performKeyInput { pressKey(Key.Tab) }
        onNodeWithText("Letter row").assertIsFocused()
        onNodeWithText("Letter row").performKeyInput { pressKey(Key.Tab) }
        onNode(kept("Letter")).assertIsFocused()
    }
}
