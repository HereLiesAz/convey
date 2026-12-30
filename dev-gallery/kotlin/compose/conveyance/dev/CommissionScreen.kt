package compose.conveyance.dev

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ActEmphasis
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Gate
import com.hereliesaz.conveyance.Scope
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.LocalConveyStyle
import compose.conveyance.foundation.ConveyActStage
import compose.conveyance.foundation.ConveyField
import compose.conveyance.foundation.ConveyLedger
import compose.conveyance.foundation.ConveyLedgerEntry
import compose.conveyance.foundation.ConveyOffer
import compose.conveyance.foundation.ConveyOfferPhase
import compose.conveyance.foundation.ConveyReceipt
import compose.conveyance.foundation.ConveyReceiptPhase
import compose.conveyance.foundation.ConveyReceiptState
import compose.conveyance.foundation.ConveyReversal
import compose.conveyance.foundation.ConveyReversalState
import compose.conveyance.foundation.ConveyScrubField
import compose.conveyance.foundation.ConveySegmentedControl
import compose.conveyance.foundation.conveyActTarget
import compose.conveyance.foundation.conveyGateLocation
import compose.conveyance.foundation.rememberConveyLedgerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Client = ElementId("commission.client")
private val Walls = ElementId("commission.walls")
private val Sent = ElementId("commission.sent")

/** The commission being written, and what is happening to it. The screen only draws this. */
@Stable
class CommissionDesk(
    private val store: CommissionStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    var commission by mutableStateOf(Commission())
        private set
    var sending by mutableStateOf(ConveyOfferPhase.Invite)
        private set
    var trouble by mutableStateOf<String?>(null)
        private set
    var sentCount by mutableIntStateOf(0)
        private set
    val receipt = ConveyReceiptState()

    /** A wall taken off the quote is out of the price at once, and off the draft when its window closes. */
    val removal = ConveyReversalState<String>(emptyList(), scope = scope, onCommit = { id -> edit { copy(walls = walls.filter { it.id != id }) } })

    /** The commission as it would be sent now. */
    val quoted: Commission get() = commission.copy(walls = commission.walls.filter { it.id != removal.pending })

    private val saving = Mutex()
    private var reference: String? = null

    val send = Act.send(
        id = "commission.send",
        subject = SubjectId("proposal"),
        to = Sent,
        scope = Scope.Collection,
        requires = listOf(
            Gate("client.named", Client) { commission.client.isNotBlank() },
            Gate("wall.added", Walls) { quoted.walls.isNotEmpty() },
        ),
        emphasis = ActEmphasis.Primary,
    )

    suspend fun load() {
        val (draft, count) = withContext(io) { store.draft() to store.sent() }
        if (commission == Commission()) commission = draft
        sentCount = count
    }

    fun edit(change: Commission.() -> Commission) {
        commission = commission.change()
        if (sending == ConveyOfferPhase.Failure) sending = ConveyOfferPhase.Invite
        // One at a time, and always the latest: an older draft must not land on a newer one.
        scope.launch { saving.withLock { attempt { store.save(commission) } } }
    }

    fun edit(wall: Wall) = edit { copy(walls = walls.map { if (it.id == wall.id) wall else it }) }

    fun addWall() = edit {
        copy(walls = walls + Wall("wall${(walls.mapNotNull { it.id.removePrefix("wall").toIntOrNull() }.maxOrNull() ?: 0) + 1}"))
    }

    fun sendProposal() {
        removal.commit()
        val proposal = commission
        sending = ConveyOfferPhase.Progress
        scope.launch {
            val sent = attempt { store.send(proposal) }
            if (sent == null) {
                sending = ConveyOfferPhase.Failure
                return@launch
            }
            reference = sent
            sentCount++
            sending = ConveyOfferPhase.Success
            // The proposal leaves for the sent count first; then the form folds into what it became.
            delay(SETTLE_MILLIS)
            receipt.seal("$${proposal.price} to ${proposal.client}")
        }
    }

    /** Takes the proposal back out of the outbox. If it has gone, the receipt says so and stands. */
    fun recall() {
        val taken = reference ?: return
        scope.launch {
            if (attempt { store.recall(taken) } == null) {
                receipt.settle(trouble.orEmpty())
            } else {
                sentCount--
                again()
            }
        }
    }

    fun startOver() {
        commission = Commission()
        edit { this }
        again()
    }

    private fun again() {
        reference = null
        sending = ConveyOfferPhase.Invite
        receipt.reset()
    }

    /** [work] off the main thread; null when it failed, with what went wrong in [trouble]. */
    private suspend fun <T : Any> attempt(work: () -> T): T? = try {
        withContext(io) { work() }.also { trouble = null }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        trouble = e.message ?: "It did not go through"
        null
    }

    private companion object {
        const val SETTLE_MILLIS = 700L
    }
}

/**
 * A whole screen on this library: quote a mural and send it.
 *
 * There is no dialog, no spinner, no disabled button and no snackbar. Sending without a client or a wall
 * carries you to the one that is missing; a wall that is removed leaves its undo where it stood; a send that
 * fails says why on the button it failed on; a proposal that went out folds into a receipt that can call it
 * back. The draft is on disk after every change.
 */
@Composable
fun CommissionScreen(store: CommissionStore, modifier: Modifier = Modifier, io: CoroutineDispatcher = Dispatchers.IO) {
    val scope = rememberCoroutineScope()
    val desk = remember(store) { CommissionDesk(store, scope, io) }
    LaunchedEffect(desk) { desk.load() }

    ConveyActStage(modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalContentColor provides LocalConveyStyle.current.palette.onSurface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Commission", fontSize = 24.sp)
                    Text("Sent ${desk.sentCount}", Modifier.conveyActTarget(Sent), fontSize = 14.sp)
                }
                ConveyReceipt(
                    state = desk.receipt,
                    title = "Proposal",
                    draftingContent = { Quote(desk) },
                    onReverse = desk::recall,
                )
                if (desk.receipt.phase != ConveyReceiptPhase.Drafting) {
                    val another = remember { Act.create("commission.another", SubjectId("commission"), ElementId("commission")) }
                    Button(another, "Start another commission", { desk.startOver() }) { "Another" }
                }
            }
        }
    }
}

@Composable
private fun Quote(desk: CommissionDesk) {
    val commission = desk.commission
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ConveyField(
            value = commission.client,
            onValueChange = { desk.edit { copy(client = it) } },
            label = "Client",
            modifier = Modifier.fillMaxWidth().conveyGateLocation(Client),
        )
        ConveySegmentedControl(Finish.entries, commission.finish, { desk.edit { copy(finish = it) } }) { finish, _ ->
            Text(finish.label, Modifier.padding(vertical = 10.dp))
        }

        commission.walls.forEach { wall -> key(wall.id) { WallRow(desk, wall) } }

        val add = remember { Act.create("commission.wall.add", SubjectId("wall"), Walls) }
        Button(add, "Add a wall", { desk.addWall() }, Modifier.conveyGateLocation(Walls)) { "Wall +" }

        Price(desk.quoted)

        Button(desk.send, "Send the proposal", { desk.sendProposal() }, phase = desk.sending) { phase ->
            when (phase) {
                ConveyOfferPhase.Failure -> desk.trouble ?: "Send"
                ConveyOfferPhase.Success -> "Sent"
                else -> "Send"
            }
        }
    }
}

/** An offer of [act] as this screen draws one: filled where it is the point of the screen, quiet where it is not. */
@Composable
private fun Button(
    act: Act,
    purpose: String,
    onInvoke: () -> Unit,
    modifier: Modifier = Modifier,
    phase: ConveyOfferPhase = ConveyOfferPhase.Invite,
    words: (ConveyOfferPhase) -> String,
) {
    val palette = LocalConveyStyle.current.palette
    val leads = act.emphasis == ActEmphasis.Primary
    ConveyOffer(
        act = act,
        purpose = purpose,
        phase = phase,
        onInvoke = { onInvoke() },
        targetColor = if (leads) palette.primary else palette.surfaceContainerHigh,
        targetContentColor = if (leads) palette.onPrimary else palette.onSurface,
        modifier = modifier,
    ) { now -> Text(words(now), Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) }
}

@Composable
private fun WallRow(desk: CommissionDesk, wall: Wall) {
    val remove = remember(wall.id) {
        val row = ElementId("commission.${wall.id}")
        Act.destroy(
            id = "commission.${wall.id}.remove",
            subject = SubjectId(wall.id),
            target = row,
            inverse = Act.create("commission.${wall.id}.restore", SubjectId(wall.id), row),
        )
    }
    ConveyReversal(item = wall.id, state = desk.removal, act = remove, undoLabel = "Undo ${wall.name.ifBlank { "wall" }}") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ConveyField(wall.name, { desk.edit(wall.copy(name = it)) }, "Wall", Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                ConveyScrubField(wall.width, { desk.edit(wall.copy(width = it)) }, "Width", valueRange = 0.5f..40f, step = 0.5f, valuePerDp = 0.1f)
                Text("×")
                ConveyScrubField(wall.height, { desk.edit(wall.copy(height = it)) }, "Height", valueRange = 0.5f..20f, step = 0.5f, valuePerDp = 0.1f)
                Text("m", Modifier.weight(1f))
                Button(remove, "Remove the wall", { desk.removal.destroy(wall.id) }) { "Remove" }
            }
        }
    }
}

@Composable
private fun Price(quoted: Commission) {
    val ledger = rememberConveyLedgerState()
    LaunchedEffect(quoted) {
        ledger.put(ConveyLedgerEntry("area", "${quoted.finish.label}, $${quoted.finish.rate} a square metre", "${quoted.area.toInt()} m²"))
        ledger.put(ConveyLedgerEntry("total", "Total", "$${quoted.price}", emphasized = true))
    }
    ConveyLedger(ledger)
}
