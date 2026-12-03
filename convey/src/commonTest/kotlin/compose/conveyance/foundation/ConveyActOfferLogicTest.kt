package compose.conveyance.foundation

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Gate
import com.hereliesaz.conveyance.SubjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The decisions behind `ConveyOffer(act = ...)`, without a composition. */
class ConveyActOfferLogicTest {

    private val message = SubjectId("message.7")
    private val row = ElementId("message.7.row")
    private val restore = Act.create(id = "message.restore", subject = message, into = ElementId("inbox"))
    private val delete = Act.destroy(id = "message.delete", subject = message, target = row, inverse = restore)

    @Test
    fun anActWithoutGatesIsMetAndEscortsNowhere() {
        val gating = actOfferGating(Act.reveal(id = "details.show", target = ElementId("details")))
        assertTrue(gating.satisfied)
        assertNull(gating.escortTo)
    }

    @Test
    fun aRefusedActEscortsToTheFirstUnmetGateNotTheFirstGate() {
        var subjectWritten = false
        val act = Act.send(
            id = "invoice.send",
            subject = SubjectId("invoice"),
            to = ElementId("client"),
            requires = listOf(
                Gate(id = "client.chosen", livesAt = ElementId("client.field")) { true },
                Gate(id = "subject.written", livesAt = ElementId("subject.field")) { subjectWritten },
            ),
        )
        val blocked = actOfferGating(act)
        assertFalse(blocked.satisfied)
        assertEquals("subject.field", blocked.escortTo)

        subjectWritten = true
        val ready = actOfferGating(act)
        assertTrue(ready.satisfied)
        assertEquals("client.field", ready.escortTo, "a Blocked state with every gate met still escorts to the first gate")
    }

    @Test
    fun aReversibleDestructionOutsideAnyReversalIsAFinding() {
        val finding = actOfferReversalFinding(delete, reversal = null)
        assertNotNull(finding)
        assertTrue("message.delete" in finding, finding)
        assertTrue("outside any ConveyReversal" in finding, finding)
    }

    @Test
    fun aReversibleDestructionInsideItsOwnReversalOrAnActlessOneIsFine() {
        assertNull(actOfferReversalFinding(delete, ConveyReversalContext(act = delete)))
        assertNull(actOfferReversalFinding(delete, ConveyReversalContext(act = null)))
    }

    @Test
    fun aReversibleDestructionInsideAnotherActsReversalIsAFinding() {
        val other = Act.destroy(
            id = "thread.delete",
            subject = SubjectId("thread.2"),
            target = ElementId("thread.2.row"),
            inverse = Act.create(id = "thread.restore", subject = SubjectId("thread.2"), into = ElementId("inbox")),
        )
        val finding = actOfferReversalFinding(delete, ConveyReversalContext(act = other))
        assertNotNull(finding)
        assertTrue("thread.delete" in finding, finding)
    }

    @Test
    fun anIrreversibleDestructionAndANonDestructionNeedNoReversal() {
        val purge = Act.destroyIrreversibly(id = "account.purge", subject = SubjectId("account"), target = ElementId("account"))
        assertNull(actOfferReversalFinding(purge, reversal = null))
        assertNull(actOfferReversalFinding(restore, reversal = null))
    }
}
