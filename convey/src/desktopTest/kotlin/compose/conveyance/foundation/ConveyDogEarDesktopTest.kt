package compose.conveyance.foundation

import androidx.compose.material3.Text
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyMotionPolicyProvider
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveyDogEar] composed headlessly on the desktop: a folded row shows a button that presses flat
 * and commits, Delete tears it into a Ghost that restores or lets the discard stand, and the
 * words are published. Not a judgement of how the fold looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyDogEarDesktopTest {

    private val kept = "Draft kept for “Groceries”. Press to save it, Delete to discard it"
    private val torn = "Draft for “Groceries” discarded. Press to undo"

    private fun described(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    @Test
    fun aFoldedRowShowsAButtonThatPressesFlatAndCommits() = runComposeUiTest {
        val commits = mutableListOf<Triple<String, String, Act?>>()
        lateinit var state: ConveyDogEarState<String>
        setContent {
            state = rememberConveyDogEarState(onCommit = { id, d, a -> commits += Triple(id, d, a) })
            ConveyDogEar(state, label = "Draft") {
                Item("n1", name = "Groceries") { Text("Groceries") }
                Item("n2", name = "Letter") { Text("Letter") }
            }
        }
        onNode(described(kept)).assertDoesNotExist()
        runOnIdle { state.fold("n1", "milk", act = Act.send("note.send", SubjectId("n1"), ElementId("outbox"))) }
        onNode(described(kept)).assertExists()
        onNode(described("Draft kept for “Letter”. Press to save it, Delete to discard it")).assertDoesNotExist()
        onNode(described("Draft kept for “Groceries”")).assertDoesNotExist()
        onNode(described(kept)).performClick()
        waitForIdle()
        assertEquals(1, commits.size)
        assertEquals("n1", commits[0].first)
        assertEquals("milk", commits[0].second)
        onNode(described("Draft sent")).assertExists()
        onNode(described(kept)).assertDoesNotExist()
    }

    @Test
    fun deleteTearsTheFoldIntoAGhostThatRestores() = runComposeUiTest {
        lateinit var state: ConveyDogEarState<String>
        setContent {
            state = rememberConveyDogEarState()
            ConveyDogEar(state) { Item("n1", name = "Groceries") { Text("Groceries") } }
        }
        runOnIdle { state.fold("n1", "milk") }
        onNode(described(kept)).performSemanticsAction(SemanticsActions.RequestFocus)
        onNode(described(kept)).performKeyInput { pressKey(Key.Delete) }
        waitForIdle()
        assertEquals(ConveyDogEarPhase.Torn, state.stateOf("n1"))
        onNode(described(torn)).assertExists()
        onNode(described("Draft discarded")).assertExists()
        onNode(described(torn)).performClick()
        waitForIdle()
        assertEquals(ConveyDogEarPhase.Folded, state.stateOf("n1"))
        onNode(described("Draft back")).assertExists()
        onNode(described(kept)).assertExists()
    }

    @Test
    fun aTornCornerLetsTheDiscardStandWhenItsWindowPasses() = runComposeUiTest {
        mainClock.autoAdvance = false
        val discards = mutableListOf<String>()
        lateinit var state: ConveyDogEarState<String>
        setContent {
            state = rememberConveyDogEarState(onDiscard = { id, _, _ -> discards += id })
            ConveyDogEar(state) { Item("n1", name = "Groceries") { Text("Groceries") } }
        }
        runOnIdle {
            state.fold("n1", "milk")
            state.tear("n1")
        }
        mainClock.advanceTimeBy(9_000L)
        assertEquals(emptyList(), discards)
        mainClock.advanceTimeBy(1_500L)
        assertEquals(listOf("n1"), discards)
        assertEquals(ConveyDogEarPhase.Flat, state.stateOf("n1"))
    }

    @Test
    fun underRestTheFoldStillCommitsAndPublishesItsWords() = runComposeUiTest {
        var commits = 0
        lateinit var state: ConveyDogEarState<String>
        setContent {
            ConveyMotionPolicyProvider(ConveyMotionPolicy.Rest) {
                state = rememberConveyDogEarState(onCommit = { _, _, _ -> commits++ })
                ConveyDogEar(state) { Item("n1", name = "Groceries") { Text("Groceries") } }
            }
        }
        runOnIdle { state.fold("n1", "milk") }
        onNode(described(kept)).performClick()
        waitForIdle()
        assertEquals(1, commits)
        onNode(described("Draft saved")).assertExists()
    }

    @Test
    fun aDraftOutlivesItsRowAndFoldsWhenTheRowReturns() = runComposeUiTest {
        var shown = false
        lateinit var state: ConveyDogEarState<String>
        val show = androidx.compose.runtime.mutableStateOf(false)
        setContent {
            state = rememberConveyDogEarState()
            ConveyDogEar(state) { if (show.value) Item("n1", name = "Groceries") { Text("Groceries") } }
        }
        runOnIdle { state.fold("n1", "milk", quiet = true) }
        onNode(described(kept)).assertDoesNotExist()
        runOnIdle { show.value = true; shown = true }
        waitForIdle()
        onNode(described(kept)).assertExists()
        assertEquals(true, shown)
    }
}
