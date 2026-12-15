package compose.conveyance.foundation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Only obviously fake sample text appears here.
private const val Sample = "fake-sample-text"

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConveyFieldMaskDesktopTest {

    private fun androidx.compose.ui.test.ComposeUiTest.field(
        initial: String = Sample,
        masked: Boolean = true,
        state: ConveyState = ConveyState.Rest,
        policy: ConveyMotionPolicy = ConveyMotionPolicy.Full,
        lastCharacterMillis: Long? = null,
        revealable: Boolean = true,
    ) = setContent {
        ConveySystem(motionPolicy = policy) {
            var text by remember { mutableStateOf(initial) }
            ConveyField(
                value = text,
                onValueChange = { text = it },
                label = "Secret",
                state = state,
                masked = masked,
                revealable = revealable,
                lastCharacterMillis = lastCharacterMillis,
                modifier = Modifier.testTag("field"),
            )
        }
    }

    /** Every string the unmerged semantics tree of the whole composition could say. */
    private fun SemanticsNodeInteraction.allWords(): List<String> {
        val out = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            val c = n.config
            c.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            c.getOrNull(SemanticsProperties.EditableText)?.let { out += it.text }
            c.getOrNull(SemanticsProperties.ContentDescription)?.forEach { out += it }
            c.getOrNull(SemanticsProperties.StateDescription)?.let { out += it }
            c.getOrNull(SemanticsProperties.Error)?.let { out += it }
            c.getOrNull(SemanticsProperties.PaneTitle)?.let { out += it }
            // Everything else the node says, whatever its key (this is how InputText leaked the value).
            c.forEach { out += it.value.toString() }
            n.children.forEach { walk(it) }
        }
        walk(fetchSemanticsNode())
        return out
    }

    private fun androidx.compose.ui.test.ComposeUiTest.words() = onRoot(useUnmergedTree = true).allWords()

    private fun textField(ui: androidx.compose.ui.test.ComposeUiTest) =
        ui.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText), useUnmergedTree = true)

    @Test
    fun maskedTextIsNotInAnyUnmergedSemanticsText() = runComposeUiTest {
        field()
        waitForIdle()
        val said = words()
        assertTrue(said.none { it.contains(Sample) }, "the value leaked into semantics: ${said.map { it.length }}")
        assertTrue(said.none { it.contains("fake") })
    }

    @Test
    fun maskedFieldIsMarkedAsAPassword() = runComposeUiTest {
        field()
        waitForIdle()
        val node = textField(this).fetchSemanticsNode()
        assertTrue(node.config.contains(SemanticsProperties.Password))
    }

    @Test
    fun anUnmaskedFieldIsUnchangedNoPasswordNoToggleAndItsTextIsPlain() = runComposeUiTest {
        field(masked = false)
        waitForIdle()
        assertFalse(textField(this).fetchSemanticsNode().config.contains(SemanticsProperties.Password))
        assertTrue(words().any { it.contains(Sample) })
        onAllNodesWithToggle().assertCount0()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.onAllNodesWithToggle() =
        onAllNodes(hasContentDescription("Show text") or hasContentDescription("Hide text"), useUnmergedTree = true)

    private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.assertCount0() {
        assertEquals(0, fetchSemanticsNodes(atLeastOneRootRequired = false).size)
    }

    @Test
    fun theToggleRevealsAndHidesTheText() = runComposeUiTest {
        field()
        waitForIdle()
        val toggle = onNodeWithContentDescription("Show text", useUnmergedTree = true)
        assertEquals("hidden", toggle.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        toggle.performClick()
        waitForIdle()
        val hide = onNodeWithContentDescription("Hide text", useUnmergedTree = true)
        assertEquals("shown", hide.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        assertTrue(words().any { it.contains(Sample) }, "shown text should be in the clear")
        hide.performClick()
        waitForIdle()
        assertTrue(words().none { it.contains(Sample) })
        onNodeWithContentDescription("Show text", useUnmergedTree = true)
    }

    @Test
    fun theToggleWordsNeverCarryTheValue() = runComposeUiTest {
        field()
        waitForIdle()
        for (node in onAllNodes(hasContentDescription("Show text"), useUnmergedTree = true).fetchSemanticsNodes()) {
            val c = node.config
            assertFalse(c.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.contains(Sample) })
            assertFalse((c.getOrNull(SemanticsProperties.StateDescription) ?: "").contains(Sample))
        }
    }

    @Test
    fun noToggleWhenNotRevealable() = runComposeUiTest {
        field(revealable = false)
        waitForIdle()
        onAllNodesWithToggle().assertCount0()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.selectAll() {
        textField(this).performClick()
        waitForIdle()
        textField(this).performSemanticsSetSelection(Sample.length)
        waitForIdle()
    }

    @Test
    fun anUnmaskedFieldOffersCopyAndCut() = runComposeUiTest {
        // The control for the next test: the same steps on a plain field do offer copy and cut.
        field(masked = false)
        waitForIdle()
        selectAll()
        val config = textField(this).fetchSemanticsNode().config
        assertTrue(config.contains(SemanticsActions.CopyText))
        assertTrue(config.contains(SemanticsActions.CutText))
    }

    @Test
    fun copyAndCutAreUnavailableWhileMaskedButPasteIsNot() = runComposeUiTest {
        field()
        waitForIdle()
        selectAll()
        val config = textField(this).fetchSemanticsNode().config
        assertEquals(TextRange(0, Sample.length), config.getOrNull(SemanticsProperties.TextSelectionRange))
        assertFalse(config.contains(SemanticsActions.CopyText), "copy must be unavailable while masked")
        assertFalse(config.contains(SemanticsActions.CutText), "cut must be unavailable while masked")
        assertTrue(config.contains(SemanticsActions.PasteText), "paste is still allowed")
    }

    @Test
    fun copyAndCutStayUnavailableDuringTheLastCharacterReveal() = runComposeUiTest {
        mainClock.autoAdvance = false
        field(initial = "")
        mainClock.advanceTimeBy(50)
        textField(this).performTextInput("\u00A4")
        mainClock.advanceTimeBy(100)
        assertTrue(words().any { it.contains("\u00A4") }, "the reveal is on")
        textField(this).performSemanticsSetSelection(1)
        mainClock.advanceTimeBy(50)
        val config = textField(this).fetchSemanticsNode().config
        assertFalse(config.contains(SemanticsActions.CopyText))
        assertFalse(config.contains(SemanticsActions.CutText))
    }

    private fun SemanticsNodeInteraction.performSemanticsSetSelection(end: Int) {
        val action = fetchSemanticsNode().config[SemanticsActions.SetSelection].action
        assertNotNull(action)
        action!!.invoke(0, end, true)
    }

    @Test
    fun theJustTypedCharacterShowsThenMasks() = runComposeUiTest {
        mainClock.autoAdvance = false
        field(initial = "")
        mainClock.advanceTimeBy(50)
        textField(this).performTextInput("\u00A4")
        mainClock.advanceTimeBy(100)
        assertTrue(words().any { it.contains("\u00A4") }, "the new character is clear for a moment")
        mainClock.advanceTimeBy(1500)
        assertTrue(words().none { it.contains("\u00A4") }, "then it masks")
        assertTrue(words().any { it.contains(ConveyDefaultMaskCharacter) })
    }

    @Test
    fun reducedMotionMasksTheJustTypedCharacterAtOnce() = runComposeUiTest {
        mainClock.autoAdvance = false
        field(initial = "", policy = ConveyMotionPolicy.Rest)
        mainClock.advanceTimeBy(50)
        textField(this).performTextInput("\u00A4")
        mainClock.advanceTimeBy(50)
        assertTrue(words().none { it.contains("\u00A4") }, "no reveal under reduced motion")
    }

    @Test
    fun aZeroRevealTimeTurnsTheRevealOff() = runComposeUiTest {
        mainClock.autoAdvance = false
        field(initial = "", lastCharacterMillis = 0L)
        mainClock.advanceTimeBy(50)
        textField(this).performTextInput("\u00A4")
        mainClock.advanceTimeBy(50)
        assertTrue(words().none { it.contains("\u00A4") })
    }

    @Test
    fun pastingSeveralCharactersNeverReveals() = runComposeUiTest {
        mainClock.autoAdvance = false
        field(initial = "")
        mainClock.advanceTimeBy(50)
        textField(this).performTextInput("\u00A4\u00A2\u00A3")
        mainClock.advanceTimeBy(50)
        assertTrue(words().none { w -> w.any { it == '\u00A4' || it == '\u00A2' || it == '\u00A3' } })
    }

    @Test
    fun everyStateKeepsTheValueOutOfSemanticsAndTheToggleAvailable() = runComposeUiTest {
        var current by mutableStateOf(ConveyState.Rest)
        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                ConveyField(
                    value = Sample,
                    onValueChange = {},
                    label = "Secret",
                    state = current,
                    labels = ConveyLabels(blocked = "Locked for now.", refused = "Too short."),
                    masked = true,
                    modifier = Modifier.testTag("field"),
                )
            }
        }
        for (s in ConveyState.entries) {
            current = s
            waitForIdle()
            assertTrue(words().none { it.contains(Sample) }, "state $s leaked the value")
            onNodeWithContentDescription("Show text", useUnmergedTree = true)
        }
    }

    @Test
    fun theSelectionRangeIsTheRealTextsNotTheMasks() = runComposeUiTest {
        field()
        waitForIdle()
        textField(this).performSemanticsSetSelection(4)
        waitForIdle()
        assertEquals(TextRange(0, 4), textField(this).fetchSemanticsNode().config.getOrNull(SemanticsProperties.TextSelectionRange))
    }
}
