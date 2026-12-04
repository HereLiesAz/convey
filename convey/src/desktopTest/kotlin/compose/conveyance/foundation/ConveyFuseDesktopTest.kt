package compose.conveyance.foundation

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyMotionPolicyProvider
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveyFuse] composed headlessly on the desktop: the clock commits at the end under both motion
 * policies, a tap reverts without reaching the content's own click, and the words are published.
 * Not a judgement of how the burn looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyFuseDesktopTest {

    private val send = Act.send("message.send", SubjectId("m42"), ElementId("thread"))

    private fun hasLiveText(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    @Test
    fun theFuseCommitsWhenItBurnsOutAndNotBefore() = runComposeUiTest {
        mainClock.autoAdvance = false
        var commits = 0
        lateinit var state: ConveyFuseState
        setContent {
            state = rememberConveyFuseState(onCommit = { commits++ })
            ConveyFuse(state, label = "Message") { Text("See you at six") }
        }
        runOnIdle { state.start(send) }
        mainClock.advanceTimeBy(9_000L)
        assertEquals(0, commits)
        assertEquals(ConveyFusePhase.Burning, state.phase)
        onNode(hasLiveText("Sending message in 10 seconds")).assertExists()
        mainClock.advanceTimeBy(1_500L)
        assertEquals(1, commits)
        assertEquals(ConveyFusePhase.Committed, state.phase)
        onNode(hasLiveText("Message sent")).assertExists()
    }

    @Test
    fun underRestTheSteppedFuseStillCommitsOnTime() = runComposeUiTest {
        mainClock.autoAdvance = false
        var commits = 0
        lateinit var state: ConveyFuseState
        setContent {
            ConveyMotionPolicyProvider(ConveyMotionPolicy.Rest) {
                state = rememberConveyFuseState(lengthMillis = 2_500L, onCommit = { commits++ })
                ConveyFuse(state, label = "Message") { Text("See you at six") }
            }
        }
        runOnIdle { state.start(send) }
        mainClock.advanceTimeBy(2_000L)
        assertEquals(0, commits)
        mainClock.advanceTimeBy(1_000L)
        assertEquals(1, commits)
    }

    @Test
    fun aTapWhileItBurnsRevertsAndDoesNotReachTheContent() = runComposeUiTest {
        mainClock.autoAdvance = false
        var reverts = 0
        var commits = 0
        var contentClicks = 0
        lateinit var state: ConveyFuseState
        setContent {
            state = rememberConveyFuseState(onCommit = { commits++ }, onRevert = { reverts++ })
            ConveyFuse(state, label = "Message") {
                Text("See you at six", Modifier.clickable { contentClicks++ })
            }
        }
        runOnIdle { state.start(send) }
        mainClock.advanceTimeBy(2_000L)
        onNodeWithText("See you at six").performClick()
        mainClock.advanceTimeBy(200L)
        assertEquals(1, reverts)
        assertEquals(0, contentClicks)
        assertEquals(ConveyFusePhase.Reverted, state.phase)
        mainClock.advanceTimeBy(20_000L)
        assertEquals(0, commits)
        onNode(hasLiveText("Message not sent")).assertExists()
    }

    @Test
    fun leavingCompositionWhileBurningCommits() = runComposeUiTest {
        mainClock.autoAdvance = false
        var commits = 0
        var shown by mutableStateOf(true)
        lateinit var state: ConveyFuseState
        setContent {
            if (shown) {
                state = rememberConveyFuseState(onCommit = { commits++ })
                ConveyFuse(state) { Text("Bye") }
            }
        }
        runOnIdle { state.start(send) }
        mainClock.advanceTimeBy(1_000L)
        runOnIdle { shown = false }
        mainClock.advanceTimeByFrame()
        assertEquals(1, commits)
    }
}
