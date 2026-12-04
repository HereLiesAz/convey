package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyPracticeRegistry
import compose.conveyance.ConveySystem
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [ConveySummons] over real [ConveyOffer]s in a [ConveySystem], headless on the desktop: typing
 * finds acts from the registry, the live region says so, choosing escorts (focus moves to the
 * offer), and a practised act is pressed instead. Not a judgement of how the lift looks.
 */
@OptIn(ExperimentalTestApi::class)
class ConveySummonsDesktopTest {

    private val deleteDraft = Act.destroyIrreversibly("draft.delete", SubjectId("draft"), ElementId("composer"))
    private val deleteAccount = Act.destroyIrreversibly("account.delete", SubjectId("account"), ElementId("settings"))
    private val send = Act.send("message.send", SubjectId("message"), ElementId("thread"))

    private fun hasLiveText(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text))

    @Test
    fun typingFindsRegisteredActsAndChoosingEscortsThenInvokesOncePractised() = runComposeUiTest {
        val invoked = mutableListOf<String>()
        val practice = ConveyPracticeRegistry()
        lateinit var state: ConveySummonsState
        setContent {
            ConveySystem {
                state = rememberConveySummonsState()
                Column {
                    ConveySummons(state = state, practice = practice, fluentAfter = 1)
                    for ((act, purpose) in listOf(deleteDraft to "Delete draft", send to "Send", deleteAccount to "Delete account")) {
                        ConveyOffer(act = act, purpose = purpose, phase = ConveyOfferPhase.Invite, onInvoke = { invoked += it.id.value }) {
                            Text(purpose)
                        }
                    }
                }
            }
        }
        val field = onNodeWithContentDescription("Find an act")
        field.performTextInput("delete")
        waitForIdle()
        assertEquals(2, state.results.size)
        onNode(hasLiveText("2 acts: Delete draft, Delete account")).assertExists()

        field.performImeAction()
        waitForIdle()
        assertEquals("", state.query, "choosing clears the summons")
        assertEquals(emptyList(), invoked, "the first choice escorts, it does not run the act")
        onNodeWithText("Delete draft").assertIsFocused()

        // A real press counts as practice; with fluentAfter = 1 the next choice presses.
        onNodeWithText("Delete draft").performClick()
        waitForIdle()
        assertEquals(listOf("draft.delete"), invoked)
        field.performTextInput("draft")
        waitForIdle()
        field.performImeAction()
        waitForIdle()
        assertEquals(listOf("draft.delete", "draft.delete"), invoked)
    }

    @Test
    fun nothingFoundSaysSoInWords() = runComposeUiTest {
        setContent {
            ConveySystem {
                Column {
                    ConveySummons()
                    ConveyOffer(act = send, purpose = "Send", phase = ConveyOfferPhase.Invite, onInvoke = {}) { Text("Send") }
                }
            }
        }
        onNodeWithContentDescription("Find an act").performTextInput("zzz")
        waitForIdle()
        onNode(hasLiveText("No act matches “zzz”")).assertExists()
    }

    @Test
    fun anOfferThatIsNotOnScreenIsNotMatched() = runComposeUiTest {
        lateinit var state: ConveySummonsState
        setContent {
            ConveySystem {
                state = rememberConveySummonsState()
                Column {
                    ConveySummons(state = state)
                    ConveyOffer(act = deleteDraft, purpose = "Delete draft", phase = ConveyOfferPhase.Invite, onInvoke = {}) { Text("Delete draft") }
                    // Measured but never placed: registered, with nowhere to be lifted.
                    ConveyOffer(
                        act = deleteAccount,
                        purpose = "Delete account",
                        phase = ConveyOfferPhase.Invite,
                        onInvoke = {},
                        modifier = Modifier.layout { m, c ->
                            m.measure(c)
                            layout(0, 0) {}
                        },
                    ) { Text("Delete account") }
                }
            }
        }
        onNodeWithContentDescription("Find an act").performTextInput("delete")
        waitForIdle()
        assertEquals(listOf("draft.delete"), state.results.map { it.act.id.value })
    }
}
