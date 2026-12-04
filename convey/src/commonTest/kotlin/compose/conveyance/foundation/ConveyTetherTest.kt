package compose.conveyance.foundation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ConveyTether's rules without a screen: the geometry, the flight state machine and the words. */
class ConveyTetherTest {

    private fun send(id: String) = Act.send("$id.send", SubjectId(id), ElementId("thread"))

    private fun near(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 0.01f, "expected $expected, was $actual")

    private fun near(expected: Offset, actual: Offset) {
        near(expected.x, actual.x)
        near(expected.y, actual.y)
    }

    @Test
    fun anItemHangsTowardItsDestinationAtMostSixteenAndStopsShort() {
        // Destination 400 above: the hang is capped at 16, straight up.
        val far = conveyTetherGeometry(Rect(0f, 400f, 100f, 440f), Rect(0f, 0f, 100f, 40f))
        near(0f, far.offset.x)
        near(-16f, far.offset.y)
        // The line leaves the item's top edge (moved by the hang) and meets the destination's bottom edge.
        near(Offset(50f, 384f), far.from)
        near(Offset(50f, 40f), far.to)
        // 60 apart: 15 % of the gap, 9.
        val close = conveyTetherGeometry(Rect(0f, 60f, 100f, 100f), Rect(0f, 0f, 100f, 40f))
        near(-9f, close.offset.y)
    }

    @Test
    fun aSlackLineSagsOnItsLowerSideByThirtyPercentAtMostFortyEight() {
        // A horizontal line 100 long sags 30 down: the control is twice that below the midpoint.
        val c = conveyTetherSlackControl(Offset(0f, 0f), Offset(100f, 0f), 1f)
        near(Offset(50f, 60f), c)
        // The same line drawn right to left still sags down, never up.
        near(Offset(50f, 60f), conveyTetherSlackControl(Offset(100f, 0f), Offset(0f, 0f), 1f))
        // A long line is capped at 48.
        near(Offset(500f, 96f), conveyTetherSlackControl(Offset(0f, 0f), Offset(1000f, 0f), 1f))
        // A vertical line bows to the right; taut (amount 0) it is straight.
        assertTrue(conveyTetherSlackControl(Offset(0f, 100f), Offset(0f, 0f), 1f).x > 0f)
        near(Offset(50f, 0f), conveyTetherSlackControl(Offset(0f, 0f), Offset(100f, 0f), 0f))
    }

    @Test
    fun onlineAnItemFliesAtOnceAndTheCallerIsToldToSend() {
        val sent = mutableListOf<String>()
        val tether = ConveyTetherState(onSend = { id, _ -> sent += id })
        tether.label = "Message"
        tether.send("m1", send("m1"))
        assertEquals(ConveyTetherPhase.Flying, tether.phaseOf("m1"))
        assertEquals(listOf("m1"), sent)
        assertEquals("Sending message", tether.announcement)
        tether.land("m1")
        assertEquals(ConveyTetherPhase.Idle, tether.phaseOf("m1"))
        assertEquals("Message sent", tether.announcement)
    }

    @Test
    fun offlineItemsHangAndFlyInSendingOrderWhenTheConnectionReturns() {
        val sent = mutableListOf<String>()
        val hung = mutableListOf<String>()
        val tether = ConveyTetherState(online = false, onSend = { id, _ -> sent += id }, onHang = { id, _ -> hung += id })
        tether.label = "Message"
        tether.send("m1", send("m1"))
        tether.send("m2", send("m2"))
        assertEquals(ConveyTetherPhase.Hanging, tether.phaseOf("m2"))
        assertEquals(listOf("m1", "m2"), hung)
        assertEquals(emptyList(), sent)
        assertEquals("Message waiting for a connection", tether.announcement)
        tether.online = true
        assertEquals(listOf("m1", "m2"), sent)
        assertEquals(ConveyTetherPhase.Flying, tether.phaseOf("m1"))
        assertEquals("Back online, sending 2", tether.announcement)
        // Sending a flying item again does not send it twice.
        tether.send("m1")
        assertEquals(listOf("m1", "m2"), sent)
    }

    @Test
    fun aRefusalComesHomeWithItsReasonUntilSentAgainOrCleared() {
        val tether = ConveyTetherState()
        tether.label = "Message"
        tether.send("m1", send("m1"))
        tether.refuse("m1", "  Ada blocked new messages ")
        assertEquals(ConveyTetherPhase.Refused, tether.phaseOf("m1"))
        assertEquals("Ada blocked new messages", tether.reasonOf("m1"))
        assertEquals("Message not sent: Ada blocked new messages", tether.announcement)
        tether.send("m1", send("m1"))
        assertEquals(ConveyTetherPhase.Flying, tether.phaseOf("m1"))
        assertNull(tether.reasonOf("m1"))
        tether.refuse("m1", "")
        assertEquals("Not sent", tether.reasonOf("m1"))
        assertEquals("Message not sent", tether.announcement)
        tether.clear("m1")
        assertEquals(ConveyTetherPhase.Idle, tether.phaseOf("m1"))
    }

    @Test
    fun theActDeclaresWhetherItCrossesTheNetwork() {
        val tether = ConveyTetherState()
        tether.send("m1", Act.alter("note.sync", SubjectId("m1"), "body", ElementId("note"), crossesNetwork = true))
        assertEquals(ConveyTetherPhase.Flying, tether.phaseOf("m1"))
        assertFailsWith<IllegalArgumentException> {
            tether.send("m2", Act.send("m2.local", SubjectId("m2"), ElementId("outbox"), crossesNetwork = false))
        }
        assertEquals(ConveyTetherPhase.Idle, tether.phaseOf("m2"))
    }

    @Test
    fun onlyAHangingItemCanBeTakenBack() {
        val cancelled = mutableListOf<String>()
        val tether = ConveyTetherState(online = false, onCancel = { id, _ -> cancelled += id })
        tether.send("m1")
        tether.cancel("m1")
        assertEquals(listOf("m1"), cancelled)
        assertEquals("Item taken back", tether.announcement)
        tether.online = true
        tether.send("m2")
        tether.cancel("m2")
        assertEquals(listOf("m1"), cancelled)
        assertEquals(ConveyTetherPhase.Flying, tether.phaseOf("m2"))
    }

    @Test
    fun anActThatDoesNotCrossTheNetworkIsRefused() {
        val tether = ConveyTetherState()
        assertFailsWith<IllegalArgumentException> {
            tether.send("m1", Act.create("draft.create", SubjectId("m1"), ElementId("drafts")))
        }
        assertEquals(ConveyTetherPhase.Idle, tether.phaseOf("m1"))
    }

    @Test
    fun theWordsFollowTheVerb() {
        assertEquals("Saving", conveyTetherPhrase(com.hereliesaz.conveyance.Verb.Alter).doing)
        assertEquals("deleted", conveyTetherPhrase(com.hereliesaz.conveyance.Verb.Destroy).done)
        assertEquals("sent", conveyTetherPhrase(null).done)
    }
}
