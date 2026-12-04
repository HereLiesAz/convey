package compose.conveyance.foundation

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveyAperture] composed headlessly on the desktop: it asks only when pressed, what it shows
 * appears only once granted, a refusal says why and a second press escorts, and the words are
 * published. Not a judgement of how the iris looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyApertureDesktopTest {

    private fun described(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    @Test
    fun itAsksNothingOnLoadAndOpensToItsContentOnPress() = runComposeUiTest {
        var asked = 0
        lateinit var state: ConveyApertureState
        setContent {
            state = rememberConveyApertureState(permission = "camera", request = { asked++; "stream" })
            ConveyAperture(state, Modifier.size(200.dp, 120.dp)) { Text("Feed") }
        }
        assertEquals(0, asked)
        onNodeWithText("Feed").assertDoesNotExist()
        onNode(described("Camera. Press to open")).assertExists().performClick()
        waitForIdle()
        assertEquals(1, asked)
        assertEquals(ConveyAperturePhase.Open, state.phase)
        onNodeWithText("Feed").assertExists()
        onNode(described("Camera open")).assertExists()
    }

    @Test
    fun aDenialSaysWhyAndASecondPressEscorts() = runComposeUiTest {
        val escorts = mutableListOf<String>()
        lateinit var state: ConveyApertureState
        setContent {
            state = rememberConveyApertureState(
                permission = "camera",
                request = { throw ConveyPermissionDenied() },
                onEscort = { escorts += it; true },
            )
            ConveyAperture(state, Modifier.size(200.dp, 120.dp), escortTo = "camera-help") { Text("Feed") }
        }
        onNode(described("Camera. Press to open")).performClick()
        waitForIdle()
        val why = "Camera blocked. Allow it in this device's settings"
        assertEquals(ConveyAperturePhase.Refused, state.phase)
        onNode(described("$why. Press for where to allow it")).assertExists()
        onNode(described(why)).assertExists()
        onNodeWithText("Feed").assertDoesNotExist()
        onNode(described("$why. Press for where to allow it")).performClick()
        waitForIdle()
        assertEquals(listOf(why), escorts)
    }

    @Test
    fun closingItMeetsTheBladesAgain() = runComposeUiTest {
        lateinit var state: ConveyApertureState
        setContent {
            state = rememberConveyApertureState(permission = "microphone", request = { "stream" })
            ConveyAperture(state, Modifier.size(200.dp, 120.dp)) { Text("Level") }
        }
        onNode(described("Microphone. Press to open")).performClick()
        waitForIdle()
        onNodeWithText("Level").assertExists()
        runOnIdle { state.close() }
        waitForIdle()
        onNodeWithText("Level").assertDoesNotExist()
        onNode(described("Microphone closed")).assertExists()
        onNode(described("Microphone. Press to open")).assertExists()
    }
}
