package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ConveyBatonDesktopTest {

    @Test
    fun dockedBatonOpensOnClickWhenDoneAndRetriesWhenFailed() = runComposeUiTest {
        val state = ConveyBatonState(handoffAfterMillis = Long.MAX_VALUE)
        var opened: String? = null
        var retried: String? = null

        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                ConveyBatonHost(state = state) {
                    Column {
                        ConveyBatonDock(
                            state = state,
                            onOpen = { opened = it.id },
                            onRetry = { retried = it.id },
                        )
                    }
                }
            }
        }

        runOnIdle {
            state.start("b1", "Export PDF", "origin.export")
            state.handoff("b1")
            state.finishHandoff("b1")
            state.complete("b1", detail = "invoice.pdf")
        }
        waitForIdle()

        onNodeWithText("invoice.pdf").assertIsDisplayed().performClick()
        waitForIdle()
        assertEquals("b1", opened)

        runOnIdle {
            state.start("b2", "Upload", "origin.upload")
            state.handoff("b2")
            state.finishHandoff("b2")
            state.fail("b2", reason = "Offline")
        }
        waitForIdle()

        onNodeWithText("Upload")
            .assertIsDisplayed()
            .performClick()
        waitForIdle()
        assertEquals("b2", retried)
    }
}
