package compose.conveyance

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ConveyInteractionDesktopTest {

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun conveyPressWithAnOnClickIsAButtonThatClicks() = runComposeUiTest {
        var clicks = 0
        setContent { Box(Modifier.size(80.dp).testTag("p").conveyPress(onClick = { clicks++ })) }

        onNodeWithTag("p").assert(hasRole(Role.Button))
        onNodeWithTag("p").assertHasClickAction()
        onNodeWithTag("p").performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun conveyPressWithoutAnOnClickLeavesClickingToTheCaller() = runComposeUiTest {
        var clicks = 0
        setContent {
            Box(Modifier.size(80.dp).testTag("p").conveyPress().clickable { clicks++ })
        }

        onNodeWithTag("p").performClick()

        assertEquals(1, clicks, "press feedback must not swallow the caller's click")
    }

    @Test
    fun aPressObserverSeesTheTouchAndDoesNotConsumeIt() = runComposeUiTest {
        var downs = 0
        var ends = 0
        var lastCompleted = false
        var clicks = 0
        setContent {
            Box(
                Modifier.size(80.dp).testTag("p")
                    .pointerInput(Unit) {
                        observePresses(onPress = { downs++ }, onEnd = { ends++; lastCompleted = it })
                    }
                    .clickable { clicks++ }
            )
        }

        onNodeWithTag("p").performClick()

        assertEquals(1, downs)
        assertEquals(1, ends)
        assertTrue(lastCompleted)
        assertEquals(1, clicks, "the click must still fire with an observer on the element")
    }

    @Test
    fun anObserverInsideAClickableStillSeesTheTouch() = runComposeUiTest {
        var downs = 0
        var clicks = 0
        setContent {
            Box(
                Modifier.size(80.dp).testTag("p")
                    .clickable { clicks++ }
                    .pointerInput(Unit) { observePresses(onPress = { downs++ }, onEnd = { }) }
            )
        }

        onNodeWithTag("p").performClick()

        assertEquals(1, downs, "a clickable consumes the down in the main pass; the initial pass must still see it")
        assertEquals(1, clicks)
    }

    @Test
    fun rippleAndPressAndClickCanShareOneElement() = runComposeUiTest {
        var clicks = 0
        setContent {
            Box(Modifier.size(80.dp).testTag("p").conveyRipple().conveyPress(onClick = { clicks++ }))
        }

        onNodeWithTag("p").performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun conveyLongPressExposesALongClickAction() = runComposeUiTest {
        var fired = 0
        setContent { Box(Modifier.size(80.dp).testTag("p").conveyLongPress { fired++ }) }

        val action = onNodeWithTag("p").fetchSemanticsNode().config.getOrNull(SemanticsActions.OnLongClick)
        assertNotNull(action, "assistive technology needs a long-click action")
        action.action?.invoke()

        assertEquals(1, fired)
    }

    @Test
    fun aLongPressThatFiredDoesNotAlsoClick() = runComposeUiTest {
        var clicks = 0
        var longPresses = 0
        setContent {
            Box(Modifier.size(80.dp).testTag("p").conveyLongPress(durationMs = 200L) { longPresses++ }.clickable { clicks++ })
        }

        onNodeWithTag("p").performTouchInput { down(center) }
        mainClock.advanceTimeBy(1_000L)
        assertEquals(1, longPresses, "the hold must fire the long press")
        onNodeWithTag("p").performTouchInput { up() }

        assertEquals(1, longPresses)
        assertEquals(0, clicks, "the release after a long press must not also click")
    }

    @Test
    fun aTapOnALongPressElementStillClicks() = runComposeUiTest {
        var clicks = 0
        var longPresses = 0
        setContent {
            Box(Modifier.size(80.dp).testTag("p").conveyLongPress(durationMs = 200L) { longPresses++ }.clickable { clicks++ })
        }

        onNodeWithTag("p").performClick()

        assertEquals(1, clicks)
        assertEquals(0, longPresses)
    }

    @Test
    fun badArgumentsFailAtTheCallSite() {
        assertFailsWith<IllegalArgumentException> { Modifier.conveySwipe(resistance = 0f) {} }
        assertFailsWith<IllegalArgumentException> { Modifier.conveySwipe(resistance = 1.5f) {} }
        assertFailsWith<IllegalArgumentException> { Modifier.conveySwipe(threshold = 0f) {} }
        assertFailsWith<IllegalArgumentException> { Modifier.conveySwipe(maxDrag = 0.dp) {} }
        assertFailsWith<IllegalArgumentException> { Modifier.conveyLongPress(durationMs = 0L) {} }
    }
}
