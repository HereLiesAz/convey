package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyMotionPolicyProvider
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveyPalimpsest] composed headlessly on the desktop: only the field the versions disagree on
 * is doubled, an impression is a button that keeps it, the other becomes a Ghost that restores or
 * commits when its window passes, and the words are published. Not a judgement of how the
 * misregistration looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyPalimpsestDesktopTest {

    private val yours = ConveyPalimpsestVersion("Yours", mapOf("title" to "Dinner", "time" to "7 pm"))
    private val adas = ConveyPalimpsestVersion("Ada’s", mapOf("title" to "Dinner", "time" to "8 pm"))

    private fun described(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    @Test
    fun onlyTheFieldTheVersionsDisagreeOnIsDoubled() = runComposeUiTest {
        lateinit var state: ConveyPalimpsestState
        setContent {
            state = rememberConveyPalimpsestState()
            ConveyPalimpsest(state) {
                Column {
                    Field("title", "Dinner", label = "Title")
                    Field("time", "7 pm", label = "Time")
                }
            }
        }
        var opened: List<String> = emptyList()
        runOnIdle { opened = state.compare(yours, adas) }
        waitForIdle()
        assertEquals(listOf("time"), opened)
        onNode(described("1 field differs: Time")).assertExists()
        onNode(described("Time: two versions")).assertExists()
        onNode(described("Yours: 7 pm. Press to keep")).assertExists()
        onNode(described("Ada’s: 8 pm. Press to keep")).assertExists()
        onNode(described("Title: two versions")).assertDoesNotExist()
    }

    @Test
    fun keepingAnImpressionLeavesTheOtherAsAGhostThatRestores() = runComposeUiTest {
        val chosen = mutableListOf<Triple<String, ConveyPalimpsestSide, String>>()
        lateinit var state: ConveyPalimpsestState
        setContent {
            state = rememberConveyPalimpsestState(onChoose = { f, s, v -> chosen += Triple(f, s, v) })
            ConveyPalimpsest(state) { Field("time", "7 pm", label = "Time") }
        }
        runOnIdle { state.compare(yours, adas) }
        waitForIdle()
        onNode(described("Ada’s: 8 pm. Press to keep")).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        assertEquals(listOf(Triple("time", ConveyPalimpsestSide.Theirs, "8 pm")), chosen)
        onNode(described("Time: Ada’s kept")).assertExists()
        onNode(described("Yours: 7 pm, not kept. Press to show both again")).assertExists()
        onNode(described("Yours: 7 pm, not kept. Press to show both again")).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        assertEquals(ConveyPalimpsestPhase.Doubled, state.stateOf("time"))
        onNode(described("Time: both versions shown")).assertExists()
        onNode(described("Yours: 7 pm. Press to keep")).assertExists()
    }

    @Test
    fun theGhostCommitsWhenItsWindowPasses() = runComposeUiTest {
        mainClock.autoAdvance = false
        val commits = mutableListOf<Triple<String, ConveyPalimpsestSide, String>>()
        lateinit var state: ConveyPalimpsestState
        setContent {
            state = rememberConveyPalimpsestState(onCommit = { f, s, v -> commits += Triple(f, s, v) })
            ConveyPalimpsest(state) { Field("time", "7 pm", label = "Time") }
        }
        runOnIdle {
            state.compare(yours, adas)
            state.choose("time", ConveyPalimpsestSide.Ours)
        }
        mainClock.advanceTimeBy(9_000L)
        assertEquals(emptyList(), commits)
        mainClock.advanceTimeBy(1_500L)
        assertEquals(listOf(Triple("time", ConveyPalimpsestSide.Ours, "7 pm")), commits)
        assertEquals(ConveyPalimpsestPhase.Clear, state.stateOf("time"))
    }

    @Test
    fun underRestKeepingStillWorksAndTheFieldReadsTheKeptValue() = runComposeUiTest {
        lateinit var state: ConveyPalimpsestState
        setContent {
            ConveyMotionPolicyProvider(ConveyMotionPolicy.Rest) {
                state = rememberConveyPalimpsestState()
                ConveyPalimpsest(state) { Field("time", "7 pm", label = "Time") }
            }
        }
        runOnIdle { state.compare(yours, adas) }
        waitForIdle()
        onNode(described("Ada’s: 8 pm. Press to keep")).performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        assertEquals(ConveyPalimpsestPhase.Chosen, state.stateOf("time"))
        onNode(described("Time: Ada’s kept")).assertExists()
    }
}
