package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ActEmphasis
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Gate
import com.hereliesaz.conveyance.Scope
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyResolvedWeightKey
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyResolvedWeight
import compose.conveyance.conveyWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** `ConveyOffer(act = ...)` and `ConveyReversal(act = ...)` in a real composition. */
@OptIn(ExperimentalTestApi::class)
class ConveyActOfferTest {

    private val recipientField = ElementId("recipient.field")

    @Test
    fun anUnmetGateEscortsToWhereItLivesAndDoesNotInvoke() = runComposeUiTest {
        var recipient: String? = null
        val send = Act.send(
            id = "invoice.send",
            subject = SubjectId("invoice.41"),
            to = ElementId("client.avatar"),
            requires = listOf(Gate(id = "recipient.chosen", livesAt = recipientField) { recipient != null }),
        )
        val invoked = mutableListOf<Act>()
        var refused = 0
        setContent {
            Column {
                Box(Modifier.size(40.dp).testTag("recipient").conveyGateLocation(recipientField))
                ConveyOffer(
                    act = send,
                    purpose = "Send the invoice",
                    phase = ConveyOfferPhase.Invite,
                    onInvoke = { invoked += it },
                    onRefuse = { refused++ },
                    modifier = Modifier.testTag("offer"),
                ) { Text("Send") }
            }
        }

        onNodeWithTag("offer").performClick()
        waitForIdle()
        mainClock.advanceTimeBy(1_000L)
        waitForIdle()
        assertTrue(invoked.isEmpty(), "a blocked act must not be invoked")
        assertEquals(1, refused)
        onNodeWithTag("offer").assertIsEnabled()
        onNodeWithTag("recipient").assertIsFocused()

        recipient = "studio@example.com"
        onNodeWithTag("offer").performClick()
        waitForIdle()
        assertEquals(1, invoked.size)
        assertSame(send, invoked.single(), "onInvoke receives the act itself")
        assertEquals(1, refused)
    }

    @Test
    fun theEscortGoesToTheFirstUnmetGate() = runComposeUiTest {
        val registry = ConveyEscortRegistry()
        val escorted = mutableListOf<String>()
        registry.register("client.field") { escorted += "client.field" }
        registry.register("subject.field") { escorted += "subject.field" }
        val send = Act.send(
            id = "invoice.send",
            subject = SubjectId("invoice.41"),
            to = ElementId("client.avatar"),
            requires = listOf(
                Gate(id = "client.chosen", livesAt = ElementId("client.field")) { true },
                Gate(id = "subject.written", livesAt = ElementId("subject.field")) { false },
            ),
        )
        setContent {
            CompositionLocalProvider(LocalConveyEscortRegistry provides registry) {
                ConveyOffer(
                    act = send,
                    purpose = "Send the invoice",
                    phase = ConveyOfferPhase.Invite,
                    onInvoke = { error("a blocked act must not be invoked") },
                    modifier = Modifier.testTag("offer"),
                ) { Text("Send") }
            }
        }

        onNodeWithTag("offer").performClick()
        waitForIdle()
        mainClock.advanceTimeBy(1_000L)
        waitForIdle()
        assertEquals(listOf("subject.field"), escorted)
    }

    @Test
    fun theActsEmphasisIsTheDeclaredWeight() = runComposeUiTest {
        var contender by mutableStateOf(false)
        var seenByContent: ConveyWeight? = null
        val buy = Act.send(
            id = "cart.buy",
            subject = SubjectId("cart"),
            to = ElementId("orders"),
            emphasis = ActEmphasis.Heroic,
        )
        setContent {
            ConveySystem(onViolation = {}) {
                Column {
                    ConveyOffer(
                        act = buy,
                        purpose = "Complete the purchase",
                        phase = ConveyOfferPhase.Invite,
                        onInvoke = {},
                        modifier = Modifier.testTag("offer"),
                    ) {
                        seenByContent = LocalConveyResolvedWeight.current
                        Text("Buy")
                    }
                    if (contender) Box(Modifier.size(40.dp).conveyWeight(ConveyWeight.Heroic))
                }
            }
        }

        fun published() = onNodeWithTag("offer").fetchSemanticsNode().config.getOrNull(ConveyResolvedWeightKey)

        waitForIdle()
        assertEquals(ConveyWeight.Heroic, published(), "the act's Heroic emphasis is the offer's declaration")
        assertEquals(ConveyWeight.Heroic, seenByContent)

        contender = true
        waitForIdle()
        assertEquals(ConveyWeight.Primary, published(), "the offer's claim takes part in the contest like any other")
        assertEquals(ConveyWeight.Primary, seenByContent)
    }

    @Test
    fun aReversibleDestructionOfferedOutsideAReversalIsReported() = runComposeUiTest {
        val findings = mutableListOf<String>()
        val message = SubjectId("message.7")
        val delete = Act.destroy(
            id = "message.delete",
            subject = message,
            target = ElementId("message.7.row"),
            inverse = Act.create(id = "message.restore", subject = message, into = ElementId("inbox")),
        )
        setContent {
            ConveySystem(onViolation = { findings += it }) {
                ConveyOffer(act = delete, purpose = "Delete the message", phase = ConveyOfferPhase.Invite, onInvoke = {}) {
                    Text("Delete")
                }
            }
        }
        waitForIdle()
        assertEquals(1, findings.count { "message.delete" in it && "outside any ConveyReversal" in it }, "$findings")
    }

    @Test
    fun aReversalOfAnActHoldsItsResidueForCoresWindowForTheActsScope() = runComposeUiTest {
        mainClock.autoAdvance = false
        val findings = mutableListOf<String>()
        val message = SubjectId("message.7")
        val delete = Act.destroy(
            id = "message.delete",
            subject = message,
            target = ElementId("message.7.row"),
            inverse = Act.create(id = "message.restore", subject = message, into = ElementId("inbox")),
            scope = Scope.Item,
        )
        val state = ConveyReversalState(initial = listOf("message.7"))
        setContent {
            ConveySystem(onViolation = { findings += it }) {
                ConveyReversal(item = "message.7", state = state, act = delete) {
                    ConveyOffer(
                        act = delete,
                        purpose = "Delete the message",
                        phase = ConveyOfferPhase.Invite,
                        onInvoke = { state.destroy("message.7") },
                        modifier = Modifier.testTag("offer"),
                    ) { Text("Delete") }
                }
            }
        }
        mainClock.advanceTimeByFrame()

        onNodeWithTag("offer").performClick()
        mainClock.advanceTimeByFrame()
        assertEquals("message.7", state.pending, "invoking the destroy leaves a residue in place")

        // Core's Item window is 10 s; the act-less ConveyReversal's default would have committed at 4 s.
        mainClock.advanceTimeBy(6_000L)
        assertEquals("message.7", state.pending, "still recoverable past the act-less default window")
        assertEquals(listOf("message.7"), state.items)

        mainClock.advanceTimeBy(5_000L)
        assertEquals(null, state.pending)
        assertEquals(emptyList<String>(), state.items, "committed once core's window for an item has passed")
        assertTrue(findings.none { "REVERSAL" in it }, "$findings")
    }
}
