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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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

    /** Why the last send failed. */
    var trouble by mutableStateOf<String?>(null)
        private set

    /** Why what is on the screen is not what is on the disk, or null when it is. */
    var unsaved by mutableStateOf<String?>(null)
        private set

    /** False until the draft has been read: writing before then would put an empty one over it. */
    var loaded by mutableStateOf(false)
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

    /** Whether the commission can still change. While it is being sent, what goes is what was there. */
    private val open: Boolean get() = sending == ConveyOfferPhase.Invite || sending == ConveyOfferPhase.Failure

    suspend fun load() {
        attempt { store.draft() }.onSuccess { commission = it }.onFailure { unsaved = it.reason() }
        attempt { store.sent() }.onSuccess { sentCount = it }
        loaded = true
    }

    fun edit(change: Commission.() -> Commission) {
        if (!open) return
        commission = commission.change()
        sending = ConveyOfferPhase.Invite
        keep()
    }

    /** What belongs on the disk: the commission until it is sent, and nothing after. */
    private val draft: Commission get() = if (sending == ConveyOfferPhase.Success) Commission() else commission

    /**
     * Puts [draft] on the disk. One at a time, and each reads the draft when its turn comes, so an older one never
     * lands on a newer one. Leaving the screen does not stop it.
     */
    private fun keep() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { save() } }
    }

    private suspend fun save() = saving.withLock {
        val now = draft
        unsaved = attempt { store.save(now) }.exceptionOrNull()?.reason()
    }

    fun remove(wall: Wall) {
        if (open) removal.destroy(wall.id)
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
            // Sent and no longer a draft, or neither: leaving between the two would be an offer to send it twice.
            withContext(NonCancellable) {
                attempt { store.send(proposal) }.onSuccess {
                    reference = it
                    sentCount++
                    sending = ConveyOfferPhase.Success
                    save()
                }.onFailure {
                    trouble = it.reason()
                    sending = ConveyOfferPhase.Failure
                }
            }
            if (sending != ConveyOfferPhase.Success) return@launch
            // The proposal leaves for the sent count first; then the form folds into what it became.
            delay(SETTLE_MILLIS)
            receipt.seal("$${proposal.price} to ${proposal.client}")
        }
    }

    /** Takes the proposal back out of the outbox. If it has gone, the receipt says so and stands. */
    fun recall() {
        val taken = reference ?: return
        // Asked once: a second press must not find it already taken and call that a failure.
        reference = null
        scope.launch {
            // Out of the outbox and a draft again, or neither: leaving between the two would lose it.
            withContext(NonCancellable) {
                attempt { store.recall(taken) }.onSuccess {
                    sentCount--
                    again()
                    save()
                }.onFailure {
                    reference = taken
                    receipt.settle(it.reason())
                }
            }
        }
    }

    fun startOver() {
        // While the last one is being taken back, it is what the form is about to hold.
        if (reference == null) return
        commission = Commission()
        again()
        keep()
    }

    private fun again() {
        reference = null
        sending = ConveyOfferPhase.Invite
        receipt.reset()
    }

    /** [work] off the main thread. A failure is returned; being cancelled is not one. */
    private suspend fun <T> attempt(work: () -> T): Result<T> = try {
        Result.success(withContext(io) { work() })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun Throwable.reason(): String = message ?: "It did not go through"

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
                    draftingContent = { if (desk.loaded) Quote(desk) },
                    onReverse = desk::recall,
                )
                desk.unsaved?.let { Text("Not saved: $it", color = LocalConveyStyle.current.palette.error, fontSize = 13.sp) }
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
                Button(remove, "Remove the wall", { desk.remove(wall) }) { "Remove" }
            }
        }
    }
}

@Composable
private fun Price(quoted: Commission) {
    val ledger = rememberConveyLedgerState()
    LaunchedEffect(quoted) {
        ledger.put(ConveyLedgerEntry("area", "${quoted.finish.label}, $${quoted.finish.rate} a square metre", "${quoted.areaText} m²"))
        ledger.put(ConveyLedgerEntry("total", "Total", "$${quoted.price}", emphasized = true))
    }
    ConveyLedger(ledger)
}
