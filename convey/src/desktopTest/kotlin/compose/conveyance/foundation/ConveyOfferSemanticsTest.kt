package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConveyOfferSemanticsTest {

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)
    private fun hasState(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    @Test
    fun publishesButtonRolePurposeLabelStateAndPoliteLiveRegion() = runComposeUiTest {
        setContent {
            ConveyOffer(
                purpose = "Send the invoice to the client",
                phase = ConveyOfferPhase.Invite,
                onInvoke = {},
                modifier = Modifier.testTag("offer"),
            ) { Text("Send") }
        }
        val node = onNodeWithTag("offer")
        node.assert(hasRole(Role.Button))
        node.assert(hasState("ready"))
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        node.assert(
            SemanticsMatcher("onClick label is the purpose") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "Send the invoice to the client"
            },
        )
        node.assertHasClickAction()
    }

    @Test
    fun onClickLabelOverridesPurposeAsTheActionLabel() = runComposeUiTest {
        setContent {
            ConveyOffer(
                purpose = "Send the invoice to the client",
                phase = ConveyOfferPhase.Invite,
                onInvoke = {},
                onClickLabel = "Send invoice",
                modifier = Modifier.testTag("offer"),
            ) { Text("Send") }
        }
        onNodeWithTag("offer").assert(
            SemanticsMatcher("onClick label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == "Send invoice" },
        )
    }

    @Test
    fun contentDescriptionIsOptInAndPublishedWhenGiven() = runComposeUiTest {
        setContent {
            Box {
                ConveyOffer(
                    purpose = "Plain",
                    phase = ConveyOfferPhase.Invite,
                    onInvoke = {},
                    modifier = Modifier.testTag("plain"),
                ) { Text("x") }
                ConveyOffer(
                    purpose = "Named",
                    phase = ConveyOfferPhase.Invite,
                    onInvoke = {},
                    contentDescription = "Send invoice",
                    modifier = Modifier.testTag("named"),
                ) { Text("x") }
            }
        }
        onNodeWithTag("plain").assert(
            SemanticsMatcher("no content description") { it.config.getOrNull(SemanticsProperties.ContentDescription) == null },
        )
        onNodeWithTag("named").assert(
            SemanticsMatcher("content description") {
                it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("Send invoice")
            },
        )
    }

    @Test
    fun stateDescriptionFollowsEveryPhaseWithTheDefaultTokens() = runComposeUiTest {
        var phase by mutableStateOf(ConveyOfferPhase.Invite)
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = phase,
                onInvoke = {},
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        val expected = mapOf(
            ConveyOfferPhase.Invite to "ready",
            ConveyOfferPhase.Progress to "in progress",
            ConveyOfferPhase.Success to "succeeded",
            ConveyOfferPhase.Failure to "failed",
            ConveyOfferPhase.Interrupted to "interrupted",
        )
        for (p in ConveyOfferPhase.entries) {
            phase = p
            waitForIdle()
            onNodeWithTag("offer").assert(hasState(expected.getValue(p)))
        }
    }

    @Test
    fun phaseDescriptionIsOverridable() = runComposeUiTest {
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = ConveyOfferPhase.Failure,
                onInvoke = {},
                phaseDescription = { "etat: ${it.name.lowercase()}" },
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        onNodeWithTag("offer").assert(hasState("etat: failure"))
    }

    @Test
    fun semanticClickInvokesTheSameActionAsATap() = runComposeUiTest {
        var invoked = 0
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = ConveyOfferPhase.Invite,
                onInvoke = { invoked++ },
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        onNodeWithTag("offer").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, invoked)
        onNodeWithTag("offer").performClick()
        assertEquals(2, invoked)
    }

    @Test
    fun enterKeyActivatesAFocusedOffer() = runComposeUiTest {
        var invoked = 0
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = ConveyOfferPhase.Invite,
                onInvoke = { invoked++ },
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        onNodeWithTag("offer").performSemanticsAction(SemanticsActions.RequestFocus)
        onNodeWithTag("offer").performKeyInput { pressKey(Key.Enter) }
        assertEquals(1, invoked)
    }

    @Test
    fun aGatedOfferStaysEnabledAndDoesNotInvokeWhileBlocked() = runComposeUiTest {
        var invoked = 0
        val gate = ConveyGate("email") { false }
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = ConveyOfferPhase.Invite,
                onInvoke = { invoked++ },
                gate = gate,
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        val node = onNodeWithTag("offer")
        node.assertIsEnabled()
        node.performSemanticsAction(SemanticsActions.OnClick)
        node.performClick()
        waitForIdle()
        assertEquals(0, invoked)
        node.assertIsEnabled()
    }

    @Test
    fun settledAndUninterruptibleActsStayEnabledInSemanticsButDoNothing() = runComposeUiTest {
        var invoked = 0
        var phase by mutableStateOf(ConveyOfferPhase.Success)
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = phase,
                onInvoke = { invoked++ },
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        for (p in listOf(ConveyOfferPhase.Success, ConveyOfferPhase.Progress)) {
            phase = p
            waitForIdle()
            onNodeWithTag("offer").assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        }
        assertEquals(0, invoked)
    }

    @Test
    fun anInterruptedActCanBeStartedAgain() = runComposeUiTest {
        var invoked = 0
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = ConveyOfferPhase.Interrupted,
                onInvoke = { invoked++ },
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        onNodeWithTag("offer").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, invoked)
    }

    @Test
    fun interruptRunsDuringProgress() = runComposeUiTest {
        var interrupted = 0
        setContent {
            ConveyOffer(
                purpose = "Act",
                phase = ConveyOfferPhase.Progress,
                onInvoke = {},
                onInterrupt = { interrupted++ },
                modifier = Modifier.testTag("offer"),
            ) { Text("x") }
        }
        onNodeWithTag("offer").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, interrupted)
    }
}
