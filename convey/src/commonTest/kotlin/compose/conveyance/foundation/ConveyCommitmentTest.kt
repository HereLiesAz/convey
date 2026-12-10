package compose.conveyance.foundation

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyCommitmentTest {

    @Test
    fun ledgerUpdatesEntriesInPlaceAndSummarizesCleanly() {
        val ledger = ConveyLedgerState(
            listOf(
                ConveyLedgerEntry("sub", "Subtotal", "\$400"),
                ConveyLedgerEntry("tot", "Total", "\$400", emphasized = true),
            ),
        )
        ledger.put(ConveyLedgerEntry("tot", "Total", "\$450", emphasized = true))
        assertEquals(2, ledger.entries.size)
        assertEquals("Subtotal: \$400, Total: \$450", conveyLedgerSummary(ledger.entries))
    }

    @Test
    fun checkpointAllowsNonLinearAccessAndEscortsToFirstUnmet() {
        val stages = listOf(
            ConveyCheckpointStage("addr", "Address", satisfied = true, committedSummary = "Portland, OR"),
            ConveyCheckpointStage("pay", "Payment", satisfied = false, missingReason = "Card needed"),
            ConveyCheckpointStage("ship", "Shipping", satisfied = true, committedSummary = "2-Day"),
        )
        val state = ConveyCheckpointState()
        assertFalse(state.allSatisfied(stages))
        assertEquals("pay", state.escortToFirstUnmet(stages))
        assertEquals("pay", state.openStageId)

        val allReady = stages.map { it.copy(satisfied = true) }
        assertTrue(state.allSatisfied(allReady))
        assertNull(state.escortToFirstUnmet(allReady))
    }

    @Test
    fun stagingPartitionsReadyFromHeldItems() {
        val staging = ConveyStagingState(
            listOf(
                ConveyStagingItem("a", "API Service", "a", ready = true),
                ConveyStagingItem("b", "Worker", "b", ready = false, blockedReason = "Missing secret"),
            ),
        )
        assertTrue(staging.canCommitReady)
        assertEquals(listOf("a"), staging.readyItems.map { it.id })
        assertEquals(listOf("b"), staging.heldItems.map { it.id })
    }

    @Test
    fun sealDurationScalesWithCoreActWeightAndReversibility() {
        val alter = Act.alter("a", SubjectId("s"), target = ElementId("e"), property = "name")
        val send = Act.send("s", SubjectId("s"), to = ElementId("e"))
        val restore = Act.create("r", SubjectId("s"), into = ElementId("e"))
        val destroyRev = Act.destroy("d1", SubjectId("s"), target = ElementId("e"), inverse = restore)
        val destroyIrrev = Act.destroyIrreversibly("d2", SubjectId("s"), target = ElementId("e"))

        assertEquals(0L, conveySealDurationMillis(alter))
        assertEquals(450L, conveySealDurationMillis(send))
        assertEquals(900L, conveySealDurationMillis(destroyRev))
        assertEquals(1600L, conveySealDurationMillis(destroyIrrev))
    }

    @Test
    fun receiptTransitionsFromDraftingThroughSealedToSettledOrReversed() {
        val receipt = ConveyReceiptState()
        assertEquals(ConveyReceiptPhase.Drafting, receipt.phase)
        receipt.seal("Dispatching wire...")
        assertEquals(ConveyReceiptPhase.Sealed, receipt.phase)
        receipt.reverse("Wire cancelled")
        assertEquals(ConveyReceiptPhase.Reversed, receipt.phase)
        receipt.reset()
        assertEquals(ConveyReceiptPhase.Drafting, receipt.phase)
    }
}
