package compose.conveyance.foundation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveyTether] composed headlessly on the desktop: a hanging item is a button that takes it back
 * (by click and by dragging it away from its destination), a refusal's reason appears under the
 * item, and the words are published. Not a judgement of how the line looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyTetherDesktopTest {

    private val send = Act.send("message.send", SubjectId("m1"), ElementId("thread"))

    private fun hasLiveText(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    private val takeBack = SemanticsMatcher("has the take-back click") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == "Take back"
    }

    @Test
    fun aHangingItemIsAButtonThatTakesItBack() = runComposeUiTest {
        val cancelled = mutableListOf<String>()
        lateinit var tether: ConveyTetherState
        setContent {
            tether = rememberConveyTetherState(online = false, onCancel = { id, _ -> cancelled += id })
            ConveyTether(tether, label = "Message") {
                Column {
                    Text("Ada", Modifier.tetherDestination("thread"))
                    Spacer(Modifier.height(200.dp))
                    TetherItem("m1") { Text("See you at six") }
                }
            }
        }
        onNode(takeBack).assertDoesNotExist()
        runOnIdle { tether.send("m1", send) }
        waitForIdle()
        onNode(hasLiveText("Message waiting for a connection")).assertExists()
        onNode(takeBack).assertExists().performClick()
        waitForIdle()
        assertEquals(listOf("m1"), cancelled)
        assertEquals(ConveyTetherPhase.Idle, tether.phaseOf("m1"))
        onNode(hasLiveText("Message taken back")).assertExists()
        onNode(takeBack).assertDoesNotExist()
    }

    @Test
    fun tappingAHangingItemTakesItBackWithoutAlsoPressingItsContent() = runComposeUiTest {
        val cancelled = mutableListOf<String>()
        var opened = 0
        lateinit var tether: ConveyTetherState
        setContent {
            tether = rememberConveyTetherState(online = false, onCancel = { id, _ -> cancelled += id })
            ConveyTether(tether) {
                Column {
                    Text("Ada", Modifier.tetherDestination("thread"))
                    Spacer(Modifier.height(200.dp))
                    TetherItem("m1") {
                        Box(Modifier.size(120.dp).clickable { opened++ }) { Text("See you at six") }
                    }
                }
            }
        }
        runOnIdle { tether.send("m1", send) }
        waitForIdle()
        onNode(takeBack).performTouchInput { click() }
        waitForIdle()
        assertEquals(listOf("m1"), cancelled)
        assertEquals(0, opened, "the tap that took the item back also pressed its content")
    }

    @Test
    fun draggingAHangingItemAwayFromItsDestinationTakesItBack() = runComposeUiTest {
        val cancelled = mutableListOf<String>()
        lateinit var tether: ConveyTetherState
        setContent {
            tether = rememberConveyTetherState(online = false, onCancel = { id, _ -> cancelled += id })
            ConveyTether(tether) {
                Column {
                    Text("Ada", Modifier.tetherDestination("thread"))
                    Spacer(Modifier.height(200.dp))
                    TetherItem("m1") { Text("See you at six") }
                    Spacer(Modifier.height(300.dp))
                }
            }
        }
        runOnIdle { tether.send("m1", send) }
        waitForIdle()
        // The destination is above, so pulling down is pulling back; 150 px clears 40 dp at any density here.
        onNodeWithText("See you at six").performTouchInput { swipeDown(startY = centerY, endY = centerY + 150f) }
        waitForIdle()
        assertEquals(listOf("m1"), cancelled)
    }

    @Test
    fun aRefusalLeavesItsReasonUnderTheItemUntilItIsSentAgain() = runComposeUiTest {
        val sent = mutableListOf<String>()
        lateinit var tether: ConveyTetherState
        setContent {
            tether = rememberConveyTetherState(onSend = { id, _ -> sent += id })
            ConveyTether(tether, label = "Message") {
                Column {
                    Text("Ada", Modifier.tetherDestination("thread"))
                    TetherItem("m1") { Text("See you at six") }
                }
            }
        }
        runOnIdle { tether.send("m1", send) }
        waitForIdle()
        assertEquals(listOf("m1"), sent)
        onNode(takeBack).assertDoesNotExist()
        runOnIdle { tether.refuse("m1", "Ada blocked new messages") }
        waitForIdle()
        onNodeWithText("Ada blocked new messages").assertIsDisplayed()
        onNode(hasLiveText("Message not sent: Ada blocked new messages")).assertExists()
        runOnIdle { tether.send("m1", send) }
        waitForIdle()
        onNodeWithText("Ada blocked new messages").assertDoesNotExist()
        runOnIdle { tether.land("m1") }
        waitForIdle()
        onNode(hasLiveText("Message sent")).assertExists()
        assertEquals(ConveyTetherPhase.Idle, tether.phaseOf("m1"))
    }
}
