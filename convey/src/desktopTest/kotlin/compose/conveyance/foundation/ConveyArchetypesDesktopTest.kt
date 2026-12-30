package compose.conveyance.foundation

import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Gate
import com.hereliesaz.conveyance.Scope
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyPalette
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveySystem
import compose.conveyance.LocalConveyGrammar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The elements for choosing, writing and committing, pressed the way a person presses them. */
@OptIn(ExperimentalTestApi::class)
class ConveyArchetypesDesktopTest {

    private fun ComposeUiTest.show(content: @Composable () -> Unit) {
        setContent { ConveySystem { Column { content() } } }
        waitForIdle()
    }

    private fun SemanticsNodeInteraction.state(): String? =
        fetchSemanticsNode().config.getOrElseNullable(SemanticsProperties.StateDescription) { null }

    @Test
    fun theHorizonMovesAndSaysHowMuchIsBelowIt() = runComposeUiTest {
        val state = ConveyHorizonLineState(initialCutoff = 2, step = 3)
        show { ConveyHorizonLine((7 - state.cutoff).coerceAtLeast(0), state) }
        onNodeWithContentDescription("5 below your bar", substring = true).performClick()
        waitForIdle()
        assertEquals(5, state.cutoff)
        onNodeWithContentDescription("2 below your bar", substring = true).assertExists()
    }

    @Test
    fun leaningOnATradeoffIsSpoken() = runComposeUiTest {
        val state = ConveyTradeoffState(listOf(ConveyTradeoffAxis<Int>("p", "Price") { it.toFloat() }))
        show { ConveyTradeoff(state) }
        val before = onNodeWithContentDescription("Price").state()
        onNodeWithContentDescription("Price").performClick()
        waitForIdle()
        assertTrue(before != onNodeWithContentDescription("Price").state())
    }

    @Test
    fun aShortlistConvergesAndForgivesAKnockout() = runComposeUiTest {
        val state = ConveyShortlistState<Int>()
        state.add(ConveyShortlistItem("a", "Ash", 1))
        state.add(ConveyShortlistItem("b", "Bone", 2))
        mainClock.autoAdvance = false
        show { ConveyShortlist(state) }
        onNodeWithContentDescription("Bone").performClick()
        mainClock.advanceTimeBy(64)
        assertEquals("Ash", state.winner?.label)
        onNodeWithContentDescription("Restore Bone to shortlist").performClick()
        mainClock.advanceTimeBy(64)
        assertEquals(2, state.activeItems.size)
    }

    @Test
    fun aReceiptTakesTheFormsPlaceAndCanBeReversed() = runComposeUiTest {
        val state = ConveyReceiptState()
        var reversed = 0
        show { ConveyReceipt(state, "Invoice", { Text("the form") }, onReverse = { reversed++ }) }
        state.seal("Paid")
        waitForIdle()
        onNodeWithText("the form").assertDoesNotExist()
        onNodeWithContentDescription("Undo Invoice").performClick()
        waitForIdle()
        assertEquals(1, reversed)
        assertEquals(ConveyReceiptPhase.Reversed, state.phase)
    }

    @Test
    fun strataPromoteAnOlderRevisionWithoutLosingTheNewer() = runComposeUiTest {
        val state = ConveyStrataState(ConveyStratum("1", "First", "one"))
        state.commitRevision(ConveyStratum("2", "Second", "two"))
        show { ConveyStrata(state, { Text(it.value) }) }
        onNodeWithContentDescription("Fan revision strata").performClick()
        waitForIdle()
        onNodeWithText("First", substring = true).performClick()
        waitForIdle()
        onNodeWithText("one").assertExists()
        onNodeWithText("Restore newer", substring = true).performClick()
        waitForIdle()
        onNodeWithText("two").assertExists()
    }

    @Test
    fun fidelityShowsBothOnTheWayAndOnlyTheNearerOneIsReal() = runComposeUiTest {
        val state = ConveyFidelityState(1f)
        show { ConveyFidelity(state, { Text("source", Modifier.height(20.dp)) }, { Text("artifact", Modifier.height(200.dp)) }) }
        onNodeWithText("source").assertDoesNotExist()
        state.adjustTo(0.25f)
        waitForIdle()
        onNodeWithText("source").assertExists()
        onNodeWithText("artifact").assertDoesNotExist()
        onNodeWithText("Rendered", substring = true, useUnmergedTree = false).performClick()
        waitForIdle()
        assertEquals(1f, state.fidelity)
        onNodeWithText("artifact").assertExists()
    }

    @Test
    fun marginNotesOpenBesideTheirBlock() = runComposeUiTest {
        show { ConveyMargin("a", listOf(ConveyMarginNote("n", "Az", "Why red?")), ConveyMarginState()) { Text("block") } }
        onNodeWithText("Why red?", substring = true).assertDoesNotExist()
        onNodeWithContentDescription("1 margin note").performClick()
        waitForIdle()
        onNodeWithText("Why red?", substring = true).assertExists()
        assertEquals("open", onNodeWithContentDescription("1 margin note").state())
    }

    @Test
    fun aGraftLandsWhereItsSeamIsPressed() = runComposeUiTest {
        val state = ConveyGraftState<String>()
        var items = listOf("a", "b", "c")
        show { ConveyGraftSeam(state, 3, onGraft = { items = state.graftInto(items, it) }) }
        state.lift("a", "a", 0, "a")
        waitForIdle()
        onNodeWithContentDescription("Graft a here").performClick()
        assertEquals(listOf("b", "c", "a"), items)
    }

    @Test
    fun aBenchedItemGoesBackWhenPressed() = runComposeUiTest {
        val state = ConveyBenchState<Int>().apply { place(ConveyBenchItem("a", "Ash", 1)) }
        show { ConveyBench(state, { item, _ -> Text(item.label) }) }
        onNodeWithContentDescription("Ash on bench").performClick()
        waitForIdle()
        assertTrue(state.items.isEmpty())
    }

    @Test
    fun aQuantityInASentenceCanBeSetByAScreenReader() = runComposeUiTest {
        var value by mutableStateOf(4f)
        show { ConveyProse(listOf(ConveyProseToken.Quantity("amount", value, 0f..10f) { value = it })) }
        onNodeWithContentDescription("amount").performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
        waitForIdle()
        assertEquals(7f, value)
    }

    /** They used to read the Material theme, which a system's palette does not reach. */
    @Test
    fun thePaletteReachesThem() = runComposeUiTest {
        var tint = Color.Unspecified
        val palette = ConveyPalette(onPrimary = Color.Red, onSurface = Color.Green)
        val seen = mutableMapOf<String, Color>()
        setContent {
            ConveySystem(style = ConveyStyle(palette = palette)) {
                ConveySegmentedControl(listOf("Day", "Year"), "Day", {}) { option, _ ->
                    tint = LocalContentColor.current
                    seen[option] = tint
                    Text(option)
                }
            }
        }
        waitForIdle()
        assertEquals(mapOf("Day" to Color.Red, "Year" to Color.Green), seen.toMap(), "a selected label is legible on its fill")
    }

    @Test
    fun nothingUnfoldsUnderRest() = runComposeUiTest {
        mainClock.autoAdvance = false
        val state = ConveyPleatState()
        var snapped = false
        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                snapped = LocalConveyGrammar.current["reveal"] is SnapSpec
                ConveyPleat("a", state, { Text("Row") }, { Text("peek") }, { Text("full") })
            }
        }
        state.setDepth("a", ConveyPleatDepth.Full)
        mainClock.advanceTimeBy(48)
        assertTrue(snapped)
        onNodeWithText("full", substring = true).assertExists()
    }

    /** The label is drawn outside the input, which is a node of its own: it had no name. */
    @Test
    fun aFieldIsNamedAndAnEscortLandsInIt() = runComposeUiTest {
        val send = Act.send(
            "mail.send", SubjectId("mail"), ElementId("outbox"),
            requires = listOf(Gate("to.set", ElementId("to")) { false }),
        )
        show {
            ConveyField("", {}, "To", Modifier.conveyGateLocation(ElementId("to")))
            ConveyOffer(send, "Send", ConveyOfferPhase.Invite, {}) { Text("Send") }
        }
        onNodeWithText("Send").performClick()
        waitForIdle()
        onNode(hasSetTextAction().and(hasText("To"))).assertIsFocused()
    }

    /** The side that is only seen swallowed every touch the other did not use. */
    @Test
    fun aPageScrollsFromOnTopOfAFidelitySurface() = runComposeUiTest {
        val scroll = ScrollState(0)
        var pressed = 0
        show {
            Column(Modifier.height(200.dp).verticalScroll(scroll)) {
                ConveyFidelity(
                    ConveyFidelityState(1f),
                    { Box(Modifier.fillMaxWidth().height(400.dp).clickable { pressed++ }) },
                    { Text("artifact", Modifier.height(400.dp)) },
                    Modifier.testTag("surface"),
                )
            }
        }
        onNodeWithTag("surface").performTouchInput { click(Offset(20f, 150f)) }
        assertEquals(0, pressed, "what is only seen cannot be pressed")
        onNodeWithTag("surface").performTouchInput { swipe(Offset(20f, 180f), Offset(20f, 60f)) }
        waitForIdle()
        assertTrue(scroll.value > 0)
    }

    @Test
    fun aHeldSealLetsGoWhenFocusLeavesOrTheActChanges() = runComposeUiTest {
        fun heavy(id: String) = Act.destroyIrreversibly(id, SubjectId(id), ElementId("all"), Scope.Everything)
        var act by mutableStateOf(heavy("a"))
        val elsewhere = FocusRequester()
        val state = ConveySealState()
        var sealed = 0
        show {
            ConveySeal(act, "Erase", state, { sealed++ }, Modifier.testTag("seal"))
            Box(Modifier.size(10.dp).focusRequester(elsewhere).focusable())
        }
        mainClock.autoAdvance = false
        onNodeWithTag("seal").requestFocus()
        onNodeWithTag("seal").performKeyInput { keyDown(Key.Enter) }
        mainClock.advanceTimeBy(100)
        assertTrue(state.progress > 0f)
        runOnIdle { elsewhere.requestFocus() }
        mainClock.advanceTimeBy(5_000)
        assertEquals(0, sealed)
        onNodeWithTag("seal").performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(100)
        act = heavy("b")
        mainClock.advanceTimeBy(5_000)
        assertEquals(0, sealed, "a hold begun on one act does not seal another")
        assertEquals(0f, state.progress)
    }
}
