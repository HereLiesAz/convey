package compose.conveyance.dev

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.foundation.ConveyCheckpoint
import compose.conveyance.foundation.ConveyCheckpointStage
import compose.conveyance.foundation.ConveyDeltaReadout
import compose.conveyance.foundation.ConveyFidelity
import compose.conveyance.foundation.ConveyGraftSeam
import compose.conveyance.foundation.ConveyHorizonLine
import compose.conveyance.foundation.ConveyLedger
import compose.conveyance.foundation.ConveyLedgerEntry
import compose.conveyance.foundation.ConveyLensBar
import compose.conveyance.foundation.ConveyMargin
import compose.conveyance.foundation.ConveyMarginNote
import compose.conveyance.foundation.ConveyReceipt
import compose.conveyance.foundation.ConveyScopeBlock
import compose.conveyance.foundation.ConveySeal
import compose.conveyance.foundation.ConveyShortlist
import compose.conveyance.foundation.ConveyShortlistItem
import compose.conveyance.foundation.ConveyStaging
import compose.conveyance.foundation.ConveyStagingItem
import compose.conveyance.foundation.ConveyStrata
import compose.conveyance.foundation.ConveyStratum
import compose.conveyance.foundation.ConveyTradeoff
import compose.conveyance.foundation.ConveyTradeoffAxis
import compose.conveyance.foundation.conveyLensAttribute
import compose.conveyance.foundation.rememberConveyCheckpointState
import compose.conveyance.foundation.rememberConveyFidelityState
import compose.conveyance.foundation.rememberConveyGraftState
import compose.conveyance.foundation.rememberConveyHorizonLineState
import compose.conveyance.foundation.rememberConveyLedgerState
import compose.conveyance.foundation.rememberConveyLensState
import compose.conveyance.foundation.rememberConveyMarginState
import compose.conveyance.foundation.rememberConveyReceiptState
import compose.conveyance.foundation.rememberConveyScopeState
import compose.conveyance.foundation.rememberConveySealState
import compose.conveyance.foundation.rememberConveyShortlistState
import compose.conveyance.foundation.rememberConveyStagingState
import compose.conveyance.foundation.rememberConveyStrataState
import compose.conveyance.foundation.rememberConveyTradeoffState

private data class Paint(val name: String, val price: Float, val coverage: Float)

private val Paints = listOf(
    Paint("Lamp black", 28f, 9f), Paint("Bone", 34f, 7f), Paint("Zinc", 41f, 11f), Paint("Ash", 19f, 5f),
)

/** The elements for choosing, writing and committing that [ArchetypesGallery] leaves out, over one paint order. */
@Composable
fun WorkGallery() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Choosing()
        Writing()
        Committing()
    }
}

@Composable
private fun Choosing() {
    val lens = rememberConveyLensState()
    val tradeoff = rememberConveyTradeoffState(
        listOf(
            ConveyTradeoffAxis<Paint>("price", "Cheap") { 1f - it.price / 50f },
            ConveyTradeoffAxis<Paint>("coverage", "Covers") { it.coverage / 12f },
        ),
    )
    val horizon = rememberConveyHorizonLineState(initialCutoff = 2, step = 1)
    val shortlist = rememberConveyShortlistState<Paint>()
    val ranked = tradeoff.rank(Paints).map { it.item }

    Text("Choosing", fontSize = 20.sp)
    ConveyLensBar(listOf("Price", "Coverage"), lens)
    ConveyTradeoff(tradeoff)
    ranked.take(horizon.cutoff).forEach { paint ->
        Column(Modifier.clickable(onClickLabel = "Shortlist") { shortlist.add(ConveyShortlistItem(paint.name, paint.name, paint)) }) {
            Text(paint.name, fontSize = 14.sp)
            Text("$${paint.price.toInt()}", Modifier.conveyLensAttribute(lens, "Price"), fontSize = 12.sp)
            Text("${paint.coverage.toInt()} m²", Modifier.conveyLensAttribute(lens, "Coverage"), fontSize = 12.sp)
            ConveyDeltaReadout(paint.price, ranked.first().price)
        }
    }
    ConveyHorizonLine((ranked.size - horizon.cutoff).coerceAtLeast(0), horizon)
    ConveyShortlist(shortlist)
}

@Composable
private fun Writing() {
    val strata = rememberConveyStrataState(ConveyStratum("v1", "First", "North wall, two coats."))
    val margin = rememberConveyMarginState()
    val scope = rememberConveyScopeState()
    val fidelity = rememberConveyFidelityState()
    val graft = rememberConveyGraftState<String>()
    var steps by remember { mutableStateOf(listOf("Prime", "Block in", "Seal")) }

    Text("Writing", fontSize = 20.sp)
    ConveyScopeBlock("brief", "Brief", scope) {
        ConveyMargin("brief", listOf(ConveyMarginNote("n1", "Maya", "Three coats on the brick?")), margin) {
            ConveyStrata(strata, { Text(it.value, fontSize = 14.sp) })
        }
    }
    Text(
        "Three coats",
        Modifier.clickable { strata.commitRevision(ConveyStratum("v${strata.layers.size + 1}", "Three coats", "North wall, three coats.")) },
        fontSize = 13.sp,
    )
    ConveyFidelity(fidelity, raw = { Text("# North wall\n*three* coats", fontSize = 13.sp) }, rendered = { Text("North wall", fontSize = 24.sp) })
    ConveyGraftSeam(graft, 0, onGraft = { steps = graft.graftInto(steps, it) })
    steps.forEachIndexed { index, step ->
        Text(step, Modifier.clickable(onClickLabel = "Lift") { graft.lift(step, step, index, step) }, fontSize = 14.sp)
        ConveyGraftSeam(graft, index + 1, onGraft = { steps = graft.graftInto(steps, it) })
    }
}

@Composable
private fun Committing() {
    var address by remember { mutableStateOf<String?>(null) }
    val stages = listOf(
        ConveyCheckpointStage("address", "Address", satisfied = address != null, committedSummary = address, missingReason = "Where does it go?"),
        ConveyCheckpointStage("colour", "Colour", satisfied = true, committedSummary = "Lamp black"),
    )
    val checkpoints = rememberConveyCheckpointState()
    val staging = rememberConveyStagingState(
        listOf(
            ConveyStagingItem("a", "Lamp black, 4 l", 4, ready = true),
            ConveyStagingItem("b", "Delivery", 0, ready = address != null, blockedReason = "No address"),
        ),
    )
    val ledger = rememberConveyLedgerState(
        listOf(ConveyLedgerEntry("paint", "Paint", "$112"), ConveyLedgerEntry("total", "Total", "$112", emphasized = true)),
    )
    val receipt = rememberConveyReceiptState()
    val seal = rememberConveySealState()
    val erase = remember { Act.destroyIrreversibly("order.erase", SubjectId("order"), ElementId("order.erase")) }

    Text("Committing", fontSize = 20.sp)
    stages.forEach { stage ->
        ConveyCheckpoint(stage, checkpoints) {
            Text("12 Dauphine", Modifier.clickable { address = "12 Dauphine" }, fontSize = 14.sp)
        }
    }
    ConveyStaging(staging, onResolveHeld = { checkpoints.open("address") })
    ConveyLedger(ledger)
    ConveyReceipt(
        state = receipt,
        title = "Paint order",
        draftingContent = { Text("Place the order", Modifier.clickable { receipt.seal("Ordered") }, fontSize = 14.sp) },
        onReverse = {},
    )
    ConveySeal(erase, "Erase the order", seal, onSeal = {})
}
