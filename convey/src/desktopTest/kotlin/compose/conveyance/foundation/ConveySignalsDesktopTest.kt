package compose.conveyance.foundation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyPracticeRegistry
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveyTone
import compose.conveyance.buildConveyGrammar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Tabs, a notice and a tell: where you are, what happened, what you could do. */
@OptIn(ExperimentalTestApi::class)
class ConveySignalsDesktopTest {
    private fun state(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    // ── Tabs ─────────────────────────────────────────────────────────────────

    private val tabs = listOf(ConveyTabItem("Walls"), ConveyTabItem("Quotes"), ConveyTabItem("Sent", blockedReason = "Nothing sent yet"))

    @Test
    fun aTabIsChosenByHandOrKeyAndABlockedOneSaysWhy() = runComposeUiTest {
        var at by mutableStateOf(0)
        val blocked = mutableListOf<Int>()
        setContent { ConveyTabs(tabs, at, { at = it }, onBlockedPress = { blocked += it }) { Text("panel $it") } }
        onNodeWithText("Quotes").performClick()
        waitForIdle()
        onNodeWithText("Quotes").assertIsSelected()
        onNodeWithText("panel 1").assertIsDisplayed()
        onNodeWithText("panel 0").assertDoesNotExist()
        onNodeWithText("Walls").requestFocus().performKeyInput { keyDown(Key.Enter); keyUp(Key.Enter) }
        waitForIdle()
        assertEquals(0, at)
        onNodeWithText("Sent").assert(state("Nothing sent yet")).assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(0 to listOf(2), at to blocked.toList())
        onNodeWithText("Nothing sent yet").assertIsDisplayed()
    }

    @Test
    fun theIndicatorTravelsWithTheView() = runComposeUiTest {
        // `navigate` takes a second here and `morph` a tenth of one: the indicator must keep the panels' time.
        val slow = buildConveyGrammar {
            meaning("navigate") { tween(1_000, easing = LinearEasing) }
            meaning("morph") { tween(100, easing = LinearEasing) }
            listOf("reveal", "confirm", "dismiss", "delight", "refuse", "yield", "tell").forEachIndexed { i, word ->
                meaning(word) { tween(200 + 20 * i, easing = LinearEasing) }
            }
        }
        val red = Color.Red
        var at by mutableStateOf(0)
        setContent {
            Column(Modifier.width(300.dp).height(200.dp)) {
                ConveyTabs(
                    tabs, at, { at = it }, Modifier.testTag("tabs"), grammar = slow,
                    style = ConveyStyle(tone = ConveyTone.Accent(red, Color.White)),
                ) { Text("panel $it") }
            }
        }
        waitForIdle()
        fun left(): Float {
            val map = onNodeWithTag("tabs").captureToImage().toPixelMap()
            for (x in 0 until map.width) for (y in 0 until map.height) if (map[x, y] == red) return x.toFloat() / map.width
            error("no indicator")
        }
        assertTrue(left() < 0.02f)
        mainClock.autoAdvance = false
        at = 1
        mainClock.advanceTimeBy(500)
        assertTrue(left() in 0.1f..0.25f, "half way through the move it is at ${left()}, of a third")
        mainClock.advanceTimeBy(800)
        assertEquals(1f / 3f, left(), 0.02f)
    }

    // ── Notice ───────────────────────────────────────────────────────────────

    @Test
    fun aNoticeComesEscalatesAndGoes() = runComposeUiTest {
        var held by mutableStateOf(ConveyState.Rest)
        val did = mutableListOf<String>()
        setContent {
            ConveyNotice(
                state = held, labels = ConveyLabels(blocked = "You are offline", residue = "Draft deleted"),
                actionLabel = "Reconnect", onAction = { did += "act" }, onUndo = { did += "undo" }, onReopen = { did += "reopen" },
                escalateAfterMillis = 1_000, escalatedLabel = "Still offline", onEscalate = { did += "escalate" }, dotLabel = "1",
            )
        }
        onNodeWithText("You are offline").assertDoesNotExist()
        onNodeWithContentDescription("Reopen notice", substring = true).performClick()
        mainClock.autoAdvance = false
        held = ConveyState.Blocked
        mainClock.advanceTimeBy(900)
        onNode(state("needs attention")).assertExists()
        mainClock.advanceTimeBy(600)
        onNode(state("urgent")).assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Assertive))
        mainClock.autoAdvance = true
        waitForIdle()
        onNodeWithText("Still offline").assertExists()
        onNodeWithText("Reconnect").performClick()
        held = ConveyState.Residue
        waitForIdle()
        onNodeWithText("Undo").performClick()
        held = ConveyState.Rest
        waitForIdle()
        onNodeWithText("Draft deleted").assertDoesNotExist()
        assertEquals(listOf("reopen", "escalate", "act", "undo"), did)
    }

    // ── Tell ─────────────────────────────────────────────────────────────────

    @Test
    fun aTellHintsUntilItHasBeenUsedEnough() = runComposeUiTest {
        val practice = ConveyPracticeRegistry()
        var held by mutableStateOf(ConveyState.Rest)
        setContent {
            ConveyTell(
                "archive", Modifier.testTag("tell"), state = held, registry = practice, silenceAfter = 2,
                labels = ConveyLabels(rest = "Swipe to archive", blocked = "Already archived"),
            ) { used -> Text("Row", Modifier.clickable { used() }) }
        }
        onNodeWithTag("tell").assert(state("Swipe to archive"))
        repeat(2) { onNodeWithText("Row").performClick(); waitForIdle() }
        assertEquals(2, practice.operationCount("archive"))
        onNodeWithTag("tell").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        held = ConveyState.Blocked
        waitForIdle()
        onNodeWithTag("tell").assert(state("Already archived"))
    }
}
