package compose.conveyance.foundation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import kotlin.test.Test
import kotlin.test.assertEquals

/** Back leaves a sheet as Escape does; an open sheet keeps focus, and what is beneath can be silenced. */
@OptIn(ExperimentalTestApi::class)
class ConveySheetBackDesktopTest {
    private val sheet = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Note")
    private val focused = SemanticsMatcher.expectValue(SemanticsProperties.Focused, true)

    @Test
    fun backAsksToBeClosedAndABlockedSheetRefusesIt() = runComposeUiTest {
        val input = DirectNavigationEventInput()
        var open by mutableStateOf(true)
        var held by mutableStateOf(ConveyState.Blocked)
        var refused = 0
        setContent {
            val owner = rememberNavigationEventDispatcherOwner(parent = null)
            owner.navigationEventDispatcher.let { d -> androidx.compose.runtime.remember(d) { d.addInput(input) } }
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                    ConveySheet(open, "Note", { open = false }, state = held, onBlockedDismiss = { refused++ }) { Text("body") }
                }
            }
        }
        waitForIdle()
        runOnIdle { input.backCompleted() }
        waitForIdle()
        assertEquals(1, refused)
        onNodeWithText("body").assertIsDisplayed()
        held = ConveyState.Rest
        waitForIdle()
        runOnIdle { input.backCompleted() }
        waitForIdle()
        onNodeWithText("body").assertDoesNotExist()
    }

    @Test
    fun whatIsBeneathIsSilencedAndFocusStaysInTheSheet() = runComposeUiTest {
        var open by mutableStateOf(false)
        setContent {
            ConveySystem {
                Box(Modifier.size(400.dp)) {
                    Box(Modifier.conveyBeneathSheet(open)) {
                        Box(Modifier.size(80.dp).testTag("under").clickable {}) { Text("beneath") }
                    }
                    ConveySheet(open, "Note", { open = false }) { Text("body") }
                }
            }
        }
        onNodeWithText("beneath").assertExists()
        open = true
        waitForIdle()
        onNodeWithText("beneath").assertDoesNotExist()
        onNode(sheet).assert(focused)
        onNode(sheet).performKeyInput { pressKey(Key.Tab) }
        waitForIdle()
        onNode(sheet).assert(focused)
        onNode(sheet).performSemanticsAction(SemanticsActions.Dismiss)
        waitForIdle()
        onNodeWithText("beneath").assertExists()
        onNodeWithTag("under").performSemanticsAction(SemanticsActions.RequestFocus)
        onNodeWithTag("under").assert(focused)
    }
}
