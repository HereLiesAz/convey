package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.up
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ConveySliderDesktopTest {

    private fun handle() = hasContentDescription("Volume")

    @Test
    fun theHandleCarriesTheValueAndTheTitleIsOnTheOtherSide() = runComposeUiTest {
        var value by mutableFloatStateOf(20f)
        setContent { ConveySlider(value = value, onValueChange = { value = it }, label = "Volume", length = 300.dp) }
        waitForIdle()

        onNode(handle()).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "20"))
        // Handle in the lower half: the title is at the far (maximum) end, to the right of the handle.
        val low = onNodeWithText("Volume").fetchSemanticsNode().boundsInRoot
        val handleLow = onNode(handle()).fetchSemanticsNode().boundsInRoot
        assertTrue(low.center.x > handleLow.center.x, "title should be right of the handle at 20")

        // Past half-way the title slides to the minimum end, left of the handle.
        value = 80f
        waitForIdle()
        val high = onNodeWithText("Volume").fetchSemanticsNode().boundsInRoot
        val handleHigh = onNode(handle()).fetchSemanticsNode().boundsInRoot
        assertTrue(high.center.x < handleHigh.center.x, "title should be left of the handle at 80")
    }

    @Test
    fun draggingTheHandleMovesTheValue() = runComposeUiTest {
        var value by mutableFloatStateOf(0f)
        setContent { Box(Modifier.width(320.dp)) { ConveySlider(value = value, onValueChange = { value = it }, label = "Volume", length = 300.dp) } }
        waitForIdle()
        onNode(handle()).performTouchInput { swipeRight() }
        waitForIdle()
        assertTrue(value > 20f, "a swipe to the right should raise the value, was $value")
    }

    private fun androidx.compose.ui.test.ComposeUiTest.area(value0: Float, jump: Boolean = true): () -> Float {
        var value by mutableFloatStateOf(value0)
        setContent {
            Box(Modifier.width(320.dp)) {
                ConveySlider(
                    value = value,
                    onValueChange = { value = it },
                    label = "Volume",
                    length = 300.dp,
                    wiggle = false,
                    tell = false,
                    jumpToTouch = jump,
                    modifier = Modifier.testTag("area"),
                )
            }
        }
        waitForIdle()
        return { value }
    }

    @Test
    fun touchingDownOffTheHandleDoesNotMoveItButATapDoesOnRelease() = runComposeUiTest {
        val value = area(0f)
        onNodeWithTag("area").performTouchInput { down(Offset(width * 0.8f, 28.dp.toPx())) }
        waitForIdle()
        assertEquals(0f, value(), "nothing moves on touch-down")
        onNodeWithTag("area").performTouchInput { up() }
        waitForIdle()
        assertTrue(value() > 50f, "a tap off the handle moves it to the touch, was ${value()}")
    }

    @Test
    fun withJumpToTouchOffATapOffTheHandleMovesNothing() = runComposeUiTest {
        val value = area(0f, jump = false)
        onNodeWithTag("area").performTouchInput {
            down(Offset(width * 0.8f, 28.dp.toPx()))
            up()
        }
        waitForIdle()
        assertEquals(0f, value())
    }

    @Test
    fun aDragAcrossTheSliderLeavesTheHandleAloneSoAColumnCanScroll() = runComposeUiTest {
        val value = area(0f)
        onNodeWithTag("area").performTouchInput {
            down(Offset(width * 0.8f, 28.dp.toPx()))
            moveBy(Offset(0f, 40f))
            moveBy(Offset(0f, 40f))
            up()
        }
        waitForIdle()
        assertEquals(0f, value(), "a vertical drag on a horizontal slider is the column's")
    }

    @Test
    fun aDragAlongTheSliderOffTheHandleTakesItOver() = runComposeUiTest {
        val value = area(0f)
        onNodeWithTag("area").performTouchInput {
            down(Offset(width * 0.5f, 28.dp.toPx()))
            moveBy(Offset(40f, 0f))
            moveBy(Offset(40f, 0f))
            up()
        }
        waitForIdle()
        assertTrue(value() > 40f, "dragging along the slider moves the handle to the finger, was ${value()}")
    }

    @Test
    fun theAccessibilityActionSetsTheValueAndAnAboveLockRequestStopsAtTheLock() = runComposeUiTest {
        var value by mutableFloatStateOf(10f)
        var attempts = 0
        setContent {
            ConveySlider(
                value = value,
                onValueChange = { value = it },
                label = "Volume",
                lockedRanges = listOf(80f..100f),
                step = 1f,
                onLockedAttempt = { attempts++ },
            )
        }
        waitForIdle()
        onNode(handle()).performSemanticsAction(SemanticsActions.SetProgress) { it(50f) }
        waitForIdle()
        assertEquals(50f, value)
        onNode(handle()).performSemanticsAction(SemanticsActions.SetProgress) { it(95f) }
        waitForIdle()
        assertEquals(80f, value)
        assertEquals(1, attempts)
    }

    @Test
    fun aVerticalSliderPutsTheMinimumAtTheBottom() = runComposeUiTest {
        setContent { ConveySlider(value = 10f, onValueChange = {}, label = "Volume", orientation = ConveySliderOrientation.Vertical, length = 300.dp) }
        waitForIdle()
        val handle = onNode(handle()).fetchSemanticsNode().boundsInRoot
        val title = onNodeWithText("Volume").fetchSemanticsNode().boundsInRoot
        // Low value: the handle is near the bottom and the title at the far (top) end.
        assertTrue(handle.center.y > title.center.y, "handle should be below the title at 10")
    }

    @Test
    fun theTitleCanBeWrittenAlongAVerticalSlider() = runComposeUiTest {
        setContent {
            ConveySlider(
                value = 10f, onValueChange = {}, label = "Volume", orientation = ConveySliderOrientation.Vertical,
                titleOrientation = ConveySliderTitle.Vertical, length = 300.dp,
            )
        }
        waitForIdle()
        onNodeWithText("Volume").assertExists()
    }
}
