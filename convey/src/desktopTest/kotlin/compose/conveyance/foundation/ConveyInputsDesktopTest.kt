package compose.conveyance.foundation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The elements that take a value, driven by hand, key and assistive technology. */
@OptIn(ExperimentalTestApi::class)
class ConveyInputsDesktopTest {
    private fun state(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private fun registryCounting(key: String, onEscort: () -> Unit) = ConveyEscortRegistry().apply { register(key) { onEscort() } }

    // ── Field ────────────────────────────────────────────────────────────────

    @Test
    fun aFieldTakesWordsAndSubmitsThem() = runComposeUiTest {
        var text by mutableStateOf("")
        var submitted = ""
        setContent { ConveyField(text, { text = it }, "Name", Modifier.testTag("field"), onSubmit = { submitted = text }) }
        onNode(hasSetTextAction()).performTextInput("Azalea")
        onNode(hasSetTextAction()).performImeAction()
        assertEquals("Azalea", submitted)
        onNodeWithText("Name").assertExists()
    }

    @Test
    fun aBlockedFieldKeepsItsWordsSaysWhyAndEscorts() = runComposeUiTest {
        var changed = 0
        var submitted = 0
        var refused = 0
        var escorted = 0
        var held by mutableStateOf(ConveyState.Blocked)
        setContent {
            ConveyField(
                "Azalea", { changed++ }, "Name", Modifier.testTag("field"), state = held, labels = ConveyLabels(blocked = "Sign in first", refused = "Still signed out"),
                gate = ConveyGate("session") { false }, escortRegistry = registryCounting("session") { escorted++ },
                onSubmit = { submitted++ }, onRefuse = { refused++ },
            )
        }
        onNodeWithText("Sign in first").assertIsDisplayed()
        onNode(state("Sign in first")).assertExists()
        val words = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
        words.performClick()
        waitForIdle()
        assertEquals(listOf(0, 0, 1, 1), listOf(changed, submitted, refused, escorted), "a press on the words")
        words.requestFocus().performKeyInput { keyDown(Key.Enter); keyUp(Key.Enter) }
        words.performSemanticsAction(SemanticsActions.OnClick)
        onNodeWithTag("field").performTouchInput { click(Offset(8f, 28f)) }
        waitForIdle()
        assertEquals(listOf(0, 0, 4, 4), listOf(changed, submitted, refused, escorted), "Enter, a screen reader, and the edge of the field")
        held = ConveyState.Refused
        waitForIdle()
        onNode(SemanticsMatcher.expectValue(SemanticsProperties.Error, "Still signed out")).assertExists()
    }

    // ── Choice ───────────────────────────────────────────────────────────────

    private val options = listOf(
        ConveyChoiceOption("primer", "Primer"),
        ConveyChoiceOption("seal", "Sealer"),
        ConveyChoiceOption("lift", "Lift", blockedReason = "Needs a permit", gate = ConveyGate("permit") { false }),
    )

    @Test
    fun manyAreTickedAndUntickedAndABlockedOneRefuses() = runComposeUiTest {
        var chosen by mutableStateOf(setOf("primer"))
        val blocked = mutableListOf<String>()
        var escorted = 0
        setContent {
            ConveyChoice(
                options, chosen, { chosen = it }, "Extras",
                escortRegistry = registryCounting("permit") { escorted++ }, onBlockedPress = { blocked += it.key },
            )
        }
        fun ticked(on: Boolean) = SemanticsMatcher.expectValue(
            SemanticsProperties.ToggleableState, if (on) ToggleableState.On else ToggleableState.Off,
        )
        onNodeWithText("Primer").assert(ticked(true))
        onNodeWithText("Sealer").assert(ticked(false)).performClick()
        assertEquals(setOf("primer", "seal"), chosen)
        onNodeWithText("Primer").requestFocus().performKeyInput { keyDown(Key.Enter); keyUp(Key.Enter) }
        waitForIdle()
        assertEquals(setOf("seal"), chosen)
        onNodeWithText("Lift").assert(state("Needs a permit")).assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(setOf("seal"), chosen)
        assertEquals(listOf("lift") to 1, blocked to escorted)
    }

    @Test
    fun oneReplacesTheOther() = runComposeUiTest {
        var chosen by mutableStateOf(setOf("primer"))
        setContent { ConveyChoice(options, chosen, { chosen = it }, "Extra", mode = ConveyChoiceMode.One) }
        onNodeWithText("Primer").assertIsSelected()
        onNodeWithText("Sealer").assertIsNotSelected().performClick()
        waitForIdle()
        assertEquals(setOf("seal"), chosen)
        onNodeWithText("Sealer").assertIsSelected()
        onNodeWithText("Primer").assertIsNotSelected()
    }

    // ── Stepper ──────────────────────────────────────────────────────────────

    @Test
    fun aStepperCountsAndRefusesAtItsEnds() = runComposeUiTest {
        var count by mutableStateOf(1)
        val refusals = mutableListOf<ConveyStepRefusal>()
        var held by mutableStateOf(ConveyState.Rest)
        setContent {
            ConveyStepper(count, { count = it }, state = held, labels = ConveyLabels(blocked = "Locked by the quote"), range = 0..2, onRefused = { refusals += it })
        }
        val more = onNodeWithContentDescription("More")
        val fewer = onNodeWithContentDescription("Fewer")
        more.performClick()
        waitForIdle()
        assertEquals(2, count)
        more.assertIsEnabled().performClick()
        assertEquals(2 to listOf(ConveyStepRefusal.AtMaximum), count to refusals.toList())
        fewer.performSemanticsAction(SemanticsActions.OnClick)
        fewer.requestFocus().performKeyInput { keyDown(Key.Spacebar); keyUp(Key.Spacebar) }
        waitForIdle()
        assertEquals(0, count)
        fewer.performClick()
        held = ConveyState.Blocked
        waitForIdle()
        more.performClick()
        assertEquals(0, count)
        assertEquals(listOf(ConveyStepRefusal.AtMaximum, ConveyStepRefusal.AtMinimum, ConveyStepRefusal.Blocked), refusals)
        val said = onNodeWithContentDescription("0").fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertTrue("Locked by the quote" in said, said)
    }
}
