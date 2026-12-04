package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * [ConveyScrubField] under headless desktop input and semantics: the drag, the tap-to-type path,
 * a refusal, and the accessibility actions. Not a real screen reader, and not a judgement of how
 * the spring looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyScrubFieldDesktopTest {

    private fun hasState(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    @Test
    fun draggingRightScrubsTheValueUpAndTheStateSaysSo() = runComposeUiTest {
        var value by mutableFloatStateOf(50f)
        var finished = 0
        setContent {
            ConveyScrubField(
                value = value,
                onValueChange = { value = it },
                label = "Tempo",
                onValueChangeFinished = { finished++ },
            )
        }
        val field = onNodeWithContentDescription("Tempo")
        field.assert(hasState("50"))
        field.performTouchInput { swipeRight(startX = centerX, endX = centerX + 120f) }
        waitForIdle()
        assertTrue(value > 50f, "a drag to the right counts up, value was $value")
        assertEquals(1, finished)
        field.assert(hasState(conveyScrubFormat(value, 0)))
    }

    @Test
    fun aFieldThatOnlyGoesUpIgnoresADragDown() = runComposeUiTest {
        var value by mutableFloatStateOf(50f)
        setContent {
            ConveyScrubField(
                value = value,
                onValueChange = { value = it },
                label = "Gain",
                axis = ConveyScrubAxis.Vertical,
                direction = ConveyScrubDirection.Up,
            )
        }
        val field = onNodeWithContentDescription("Gain")
        field.performTouchInput { swipeDown(startY = centerY, endY = centerY + 120f) }
        waitForIdle()
        assertEquals(50f, value)
        field.performTouchInput { swipeUp(startY = centerY, endY = centerY - 120f) }
        waitForIdle()
        assertTrue(value > 50f, "a drag up counts up, value was $value")
    }

    @Test
    fun tappingOpensTheNumberForTypingAndDoneCommitsIt() = runComposeUiTest {
        var value by mutableFloatStateOf(50f)
        setContent {
            ConveyScrubField(value = value, onValueChange = { value = it }, label = "Tempo", step = 5f)
        }
        onNodeWithContentDescription("Tempo").performClick()
        waitForIdle()
        val editor = onNode(hasSetTextAction())
        editor.performTextReplacement("63")
        editor.performImeAction()
        waitForIdle()
        assertEquals(65f, value)
    }

    @Test
    fun textThatIsNotANumberIsRefusedAndTheValueStays() = runComposeUiTest {
        var value by mutableFloatStateOf(50f)
        setContent {
            ConveyScrubField(value = value, onValueChange = { value = it }, label = "Tempo")
        }
        onNodeWithContentDescription("Tempo").performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        val editor = onNode(hasSetTextAction())
        editor.performTextReplacement("lots")
        editor.performImeAction()
        waitForIdle()
        assertEquals(50f, value)
        onNodeWithContentDescription("Tempo").assert(hasState("50"))
    }

    @Test
    fun setProgressFollowsTheRangeStepAndDirection() = runComposeUiTest {
        var value by mutableFloatStateOf(50f)
        setContent {
            ConveyScrubField(
                value = value,
                onValueChange = { value = it },
                label = "Level",
                axis = ConveyScrubAxis.Horizontal,
                direction = ConveyScrubDirection.Left,
            )
        }
        val field = onNodeWithContentDescription("Level")
        field.performSemanticsAction(SemanticsActions.SetProgress) { it(80f) }
        assertEquals(50f, value)
        field.performSemanticsAction(SemanticsActions.SetProgress) { it(20.4f) }
        assertEquals(20f, value)
    }

    @Test
    fun aVerticalSwipeOverAHorizontalFieldScrollsItsParentInstead() = runComposeUiTest {
        var value by mutableFloatStateOf(50f)
        val scroll = ScrollState(0)
        setContent {
            Column(Modifier.height(240.dp).verticalScroll(scroll)) {
                Spacer(Modifier.height(80.dp))
                ConveyScrubField(value = value, onValueChange = { value = it }, label = "Tempo")
                Spacer(Modifier.height(1200.dp))
            }
        }
        onNodeWithContentDescription("Tempo").performTouchInput { swipeUp(startY = centerY, endY = centerY - 150f) }
        waitForIdle()
        assertEquals(50f, value)
        assertTrue(scroll.value > 0, "the column should have scrolled, was at ${scroll.value}")
        // The swipe was the scroll's, not a tap: the number did not open for typing.
        assertTrue(onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isEmpty(), "the editor opened")
    }

    @Test
    fun movingFocusAwayCommitsTheTypedNumberAndLeavesFocusWhereItWent() = runComposeUiTest {
        var tempo by mutableFloatStateOf(50f)
        var gain by mutableFloatStateOf(10f)
        setContent {
            Column {
                ConveyScrubField(value = tempo, onValueChange = { tempo = it }, label = "Tempo")
                ConveyScrubField(value = gain, onValueChange = { gain = it }, label = "Gain")
            }
        }
        onNodeWithContentDescription("Tempo").performClick()
        waitForIdle()
        onNode(hasSetTextAction()).performTextReplacement("72")
        onNodeWithContentDescription("Gain").performSemanticsAction(SemanticsActions.RequestFocus)
        waitForIdle()
        assertEquals(72f, tempo)
        onNodeWithContentDescription("Gain").assertIsFocused()
    }
}
