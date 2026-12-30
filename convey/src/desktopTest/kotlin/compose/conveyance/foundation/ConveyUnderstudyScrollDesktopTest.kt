package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/** [ConveyUnderstudy] performs its example when it is first scrolled into view, not before. */
@OptIn(ExperimentalTestApi::class)
class ConveyUnderstudyScrollDesktopTest {

    @Test
    fun theExampleWaitsToBeScrolledIntoViewBeforeItPerforms() = runComposeUiTest {
        lateinit var state: ConveyUnderstudyState
        setContent {
            state = rememberConveyUnderstudyState()
            Column(Modifier.size(300.dp, 300.dp).testTag("list").verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(1000.dp))
                ConveyUnderstudy(state, itemCount = 0, name = "Groceries", label = "note") {
                    Text("Groceries", Modifier.height(80.dp))
                }
            }
        }
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Performing, state.phase)
        assertEquals("", state.announcement)
        onNodeWithTag("list").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        waitForIdle()
        assertEquals(ConveyUnderstudyPhase.Resting, state.phase)
        assertEquals(conveyUnderstudyReading("note", "Groceries", emptyList()), state.announcement)
    }
}
