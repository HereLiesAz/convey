package compose.conveyance.foundation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The rail: fits when it can, scrolls when it cannot, and sends a blocked press to its gate. */
@OptIn(ExperimentalTestApi::class)
class ConveyRailDesktopTest {
    private fun state(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private val names = listOf("Draft", "Measure", "Price", "Review", "Permit", "Schedule", "Paint", "Seal")
    private val many = names.map { ConveyRailStep(it) }

    private fun ComposeUiTest.bounds(step: String) = onNodeWithContentDescription(step).getUnclippedBoundsInRoot()

    @Test
    fun aFewStepsFillTheWidthAndDoNotScroll() = runComposeUiTest {
        setContent { Box(Modifier.width(400.dp)) { ConveyRail(many.take(3), 0) } }
        assertEquals(0.dp, bounds("Draft").left)
        assertEquals(400f, bounds("Price").right.value, 1f)
        assertEquals(0f, maxScroll())
    }

    private fun ComposeUiTest.maxScroll() =
        onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].maxValue()

    @Test
    fun manyStepsScrollAndTheCurrentOneIsBroughtIntoView() = runComposeUiTest {
        var current by mutableStateOf(0)
        setContent { Box(Modifier.width(240.dp)) { ConveyRail(many, current, onStepSelected = { current = it }) } }
        waitForIdle()
        assertTrue(maxScroll() > 0f)
        assertEquals(0.dp, bounds("Draft").left)
        assertTrue(bounds("Measure").left - bounds("Draft").right >= 19.dp, "a line is never squeezed away")
        for (next in listOf(5, 7, 2)) {
            current = next
            waitForIdle()
            val b = bounds(names[next])
            assertTrue(b.left >= -(1.dp) && b.right <= 241.dp, "${names[next]} is at ${b.left}..${b.right}")
        }
    }

    @Test
    fun aRailComposedPartWayThroughStartsThere() = runComposeUiTest {
        setContent { Box(Modifier.width(240.dp)) { ConveyRail(many, 6) } }
        waitForIdle()
        val b = bounds("Paint")
        assertTrue(b.left >= 0.dp && b.right <= 240.dp, "Paint is at ${b.left}..${b.right}")
    }

    @Test
    fun itFollowsTheReadingDirection() = runComposeUiTest {
        var current by mutableStateOf(0)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.width(240.dp)) { ConveyRail(many, current) }
            }
        }
        waitForIdle()
        assertTrue(bounds("Measure").left < bounds("Draft").left)
        current = 6
        waitForIdle()
        val b = bounds("Paint")
        val root = bounds("Draft")
        assertTrue(b.right > root.left - 2_000.dp && b.width > 0.dp)
        assertTrue(root.left > b.right, "the first step has gone off the leading side")
    }

    @Test
    fun aRailAlreadyInsideASidewaysScrollStillMeasures() = runComposeUiTest {
        setContent { Row(Modifier.width(200.dp).horizontalScroll(rememberScrollState())) { ConveyRail(many, 0) } }
        waitForIdle()
        assertTrue(bounds("Seal").left > 200.dp)
    }

    @Test
    fun aStepIsChosenAndABlockedOneRefusesAndEscorts() = runComposeUiTest {
        val chosen = mutableListOf<Int>()
        var escorted = 0
        val registry = ConveyEscortRegistry().apply { register("recipient") { escorted++ } }
        val steps = listOf(
            ConveyRailStep("Draft"), ConveyRailStep("Review"),
            ConveyRailStep("Send", gate = ConveyGate("recipient") { false }, blockedLabel = "Needs a recipient"),
            ConveyRailStep("Done"),
        )
        setContent { ConveyRail(steps, 1, Modifier.testTag("rail"), onStepSelected = { chosen += it }, registry = registry) }
        onNodeWithTag("rail").assert(state("Step 2 of 4: Review"))
        onNodeWithContentDescription("Send").assert(state("Step 3 of 4, Send, upcoming. Blocked: Needs a recipient"))
        onNodeWithContentDescription("Draft").performClick()
        onNodeWithContentDescription("Review").performClick()
        onNodeWithContentDescription("Done").performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        assertEquals(listOf(0), chosen, "the current step is no choice, and the gate stands before the last")
        assertEquals(1, escorted)
    }
}
