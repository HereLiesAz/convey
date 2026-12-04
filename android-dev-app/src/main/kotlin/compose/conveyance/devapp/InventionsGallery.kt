package compose.conveyance.devapp

import androidx.compose.foundation.clickable
import compose.conveyance.foundation.rememberConveyUnderstudyState
import compose.conveyance.foundation.rememberConveyApertureState
import compose.conveyance.foundation.conveyOrigin
import compose.conveyance.foundation.conveyGateLocation
import compose.conveyance.foundation.ConveyUnderstudy
import compose.conveyance.foundation.ConveyPermissionDenied
import compose.conveyance.foundation.ConveyGate
import compose.conveyance.foundation.ConveyAperturePhase
import compose.conveyance.foundation.ConveyAperture
import androidx.compose.ui.Alignment
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.foundation.ConveyDogEar
import compose.conveyance.foundation.ConveyDogEarPhase
import compose.conveyance.foundation.ConveyFuse
import compose.conveyance.foundation.ConveyFusePhase
import compose.conveyance.foundation.ConveyOffer
import compose.conveyance.foundation.ConveyOfferPhase
import compose.conveyance.foundation.ConveyPalimpsest
import compose.conveyance.foundation.ConveyPalimpsestVersion
import compose.conveyance.foundation.ConveyShoal
import compose.conveyance.foundation.ConveySummons
import compose.conveyance.foundation.ConveyTether
import compose.conveyance.foundation.ConveyTetherPhase
import compose.conveyance.foundation.rememberConveyDogEarState
import compose.conveyance.foundation.rememberConveyFuseState
import compose.conveyance.foundation.rememberConveyPalimpsestState
import compose.conveyance.foundation.rememberConveyTetherState
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyShape
import kotlinx.coroutines.delay

private val ink = TextStyle(color = ConveyColor.OnSurface, fontSize = 16.sp)
private val captionInk = TextStyle(color = ConveyColor.OnSurfaceVariant, fontSize = 14.sp)

/** One line naming the mechanism, what it replaces and the canon clause it answers to. */
@Composable
private fun Caption(text: String) = Text(text, style = captionInk)

/**
 * Dev-only gallery for the eight mechanisms ported from convey-web: a fuse on a sent message, a
 * shoal of five rows with a bulk delete, a summons over three offers, a tether with an online
 * switch, a dog-ear on two rows, a palimpsest over two versions of an invitation, an aperture that is granted and one that is refused, and an understudy over an empty list of notes. Every state
 * is owned here; the elements read the motion policy themselves. Compiled Android only; not a test.
 */
@Composable
fun InventionsGallery() {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text("Fuse, Shoal, Summons, Tether, Dog-ear, Palimpsest, Aperture, Understudy", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))

        Caption("ConveyFuse replaces confirm-before-send dialogs and undo snackbars (reversibility.irreversible-opt-out). Send, then touch the bubble within the burn to take it back.")
        // Fuse: send lights it; a touch on the bubble reverts.
        val fuse = rememberConveyFuseState()
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ConveyFuse(fuse, label = "Message", shape = ConveyShape.Medium) {
                Text("See you at six", style = ink, modifier = Modifier.padding(12.dp))
            }
            if (fuse.phase != ConveyFusePhase.Burning) {
                Text(
                    "Send",
                    style = ink,
                    modifier = Modifier
                        .clickable { fuse.start(Act.send("message.send", SubjectId("m1"), ElementId("thread"))) }
                        .padding(12.dp),
                )
            }
        }

        Caption("ConveyShoal replaces checkboxes and bulk-confirm dialogs. Long press or Ctrl/Cmd-click a row, click others, Delete leaves one Ghost.")
        // Shoal: long press a row, then click to add; Delete collapses the batch into one Ghost.
        val rows = remember { listOf("Invoice 101", "Invoice 102", "Invoice 103", "Invoice 104", "Invoice 105") }
        var selected by remember { mutableStateOf(emptySet<String>()) }
        ConveyShoal(
            ids = rows,
            selected = selected,
            onSelect = { selected = it.selected.toSet() },
            label = "Invoices",
            spacing = 4.dp,
            acts = { Text("Delete", style = ink, modifier = Modifier.clickable { destroySelection() }.padding(8.dp)) },
        ) { id, _ -> Text(id, style = ink, modifier = Modifier.padding(8.dp)) }

        Caption("ConveySummons replaces the command palette and \"No results\" (locate, identify, separate). The field finds the offers below, where they are.")
        // Summons: type "send", "rename" or "archive".
        ConveySummons(placeholder = "send, rename, archive")
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ConveyOffer(
                act = Act.send("invoice.send", SubjectId("invoice"), ElementId("client")),
                purpose = "Send the invoice",
                phase = ConveyOfferPhase.Invite,
                onInvoke = {},
            ) { Text("Send", style = ink, modifier = Modifier.padding(12.dp)) }
            ConveyOffer(
                act = Act.alter("invoice.rename", SubjectId("invoice"), "title", ElementId("header")),
                purpose = "Rename the invoice",
                phase = ConveyOfferPhase.Invite,
                onInvoke = {},
            ) { Text("Rename", style = ink, modifier = Modifier.padding(12.dp)) }
            ConveyOffer(
                act = Act.destroyIrreversibly("invoice.archive", SubjectId("invoice"), ElementId("list")),
                purpose = "Archive the invoice",
                phase = ConveyOfferPhase.Invite,
                onInvoke = {},
            ) { Text("Archive", style = ink, modifier = Modifier.padding(12.dp)) }
        }

        Caption("ConveyTether replaces offline banners and retry toasts. Send while offline and the message hangs on a slack line; go online and it flies.")
        // Tether: switch offline, send, then come back online; the send lands 800 ms later.
        var landing by remember { mutableStateOf(emptyList<String>()) }
        val tether = rememberConveyTetherState(online = false, onSend = { id, _ -> landing = landing + id })
        LaunchedEffect(landing) {
            if (landing.isEmpty()) return@LaunchedEffect
            delay(800)
            landing.forEach { tether.land(it) }
            landing = emptyList()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                if (tether.online) "Online" else "Offline",
                style = ink,
                modifier = Modifier.clickable { tether.online = !tether.online }.padding(8.dp),
            )
            if (tether.phaseOf("draft") == ConveyTetherPhase.Idle || tether.phaseOf("draft") == ConveyTetherPhase.Refused) {
                Text(
                    "Send",
                    style = ink,
                    modifier = Modifier
                        .clickable { tether.send("draft", Act.send("draft.send", SubjectId("draft"), ElementId("ada"))) }
                        .padding(8.dp),
                )
            }
        }
        ConveyTether(tether, label = "Message") {
            Column(verticalArrangement = Arrangement.spacedBy(64.dp)) {
                Text("Ada", style = ink, modifier = Modifier.tetherDestination("ada").padding(8.dp))
                TetherItem("draft") { Text("Back by nine", style = ink, modifier = Modifier.padding(12.dp)) }
            }
        }

        Caption("ConveyDogEar replaces \"Discard unsaved changes?\" (one-element.per-element). Leave a row with edits and its corner folds; press the fold to save, Delete to tear it off.")
        var dogEarLog by remember { mutableStateOf("Nothing left yet") }
        val dogEar = rememberConveyDogEarState<String>(
            onCommit = { id, draft, _ -> dogEarLog = "Saved $id: $draft" },
            onDiscard = { id, draft, _ -> dogEarLog = "Discarded $id: $draft" },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Leave Groceries with edits",
                style = ink,
                modifier = Modifier.clickable { dogEar.fold("groceries", "milk, eggs, bread") }.padding(8.dp),
            )
            Text(
                "Leave Letter with edits",
                style = ink,
                modifier = Modifier.clickable { dogEar.fold("letter", "Dear Ada,") }.padding(8.dp),
            )
            if (dogEar.stateOf("groceries") != ConveyDogEarPhase.Flat) {
                Text(
                    "Reopen Groceries",
                    style = ink,
                    modifier = Modifier
                        .clickable { dogEarLog = "Reopened groceries: ${dogEar.resume("groceries")}" }
                        .padding(8.dp),
                )
            }
        }
        ConveyDogEar(
            dogEar,
            label = "Draft",
            ground = ConveyColor.Surface,
            flap = ConveyColor.SurfaceContainerHigh,
            color = ConveyColor.OnSurface,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Item("groceries", name = "Groceries", modifier = Modifier.fillMaxWidth()) {
                    Text("Groceries", style = ink, modifier = Modifier.padding(16.dp))
                }
                Item("letter", name = "Letter", modifier = Modifier.fillMaxWidth()) {
                    Text("Letter", style = ink, modifier = Modifier.padding(16.dp))
                }
            }
        }
        Text(dogEarLog, style = captionInk)

        Caption("ConveyPalimpsest replaces sync-conflict modals (one-element.per-element). Sync prints only the field the versions disagree on twice; press an impression to keep it.")
        var invitationTime by remember { mutableStateOf("7 pm") }
        var palimpsestLog by remember { mutableStateOf("Both copies agree") }
        val palimpsest = rememberConveyPalimpsestState(
            onChoose = { field, side, value -> palimpsestLog = "Keeping $field = $value (${side.name.lowercase()})" },
            onCommit = { field, _, value ->
                if (field == "time") invitationTime = value
                palimpsestLog = "Wrote $field = $value"
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                "Sync (Ada changed the time)",
                style = ink,
                modifier = Modifier
                    .clickable {
                        val yours = ConveyPalimpsestVersion("Yours", mapOf("title" to "Dinner", "time" to invitationTime))
                        val adas = ConveyPalimpsestVersion("Ada\u2019s", mapOf("title" to "Dinner", "time" to "8 pm"))
                        val differing = palimpsest.compare(yours, adas)
                        palimpsestLog = if (differing.isEmpty()) "Both copies agree" else "Differs: ${differing.joinToString()}"
                    }
                    .padding(8.dp),
            )
            Text(
                "Reset to 7 pm",
                style = ink,
                modifier = Modifier.clickable { invitationTime = "7 pm"; palimpsestLog = "Both copies agree" }.padding(8.dp),
            )
        }
        ConveyPalimpsest(palimpsest) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Field("title", "Dinner", label = "Title", style = ink)
                Field("time", invitationTime, label = "Time", style = ink)
            }
        }
        Text(palimpsestLog, style = captionInk)

        Caption("ConveyAperture replaces permission pre-prompts (one-element.per-element). Nothing is asked on load: press the iris to ask. The camera is granted; the microphone is refused, and pressing it again escorts to where the setting is.")
        val camera = rememberConveyApertureState(permission = "camera", request = { delay(600); "stream" })
        val microphone = rememberConveyApertureState(permission = "microphone", request = { delay(600); throw ConveyPermissionDenied() })
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ConveyAperture(camera, Modifier.size(240.dp, 160.dp), color = ConveyColor.OnSurface) {
                Box(Modifier.fillMaxSize().background(ConveyColor.SurfaceContainerHigh), contentAlignment = Alignment.Center) {
                    Text("Camera feed", style = ink)
                }
            }
            ConveyAperture(microphone, Modifier.size(240.dp, 160.dp), color = ConveyColor.OnSurface, escortTo = "microphone-help")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (camera.phase == ConveyAperturePhase.Open) {
                Text("Close the camera", style = ink, modifier = Modifier.clickable { camera.close() }.padding(8.dp))
            }
            Text(
                "Microphone: Settings, Privacy, Microphone",
                style = captionInk,
                modifier = Modifier.conveyGateLocation(ConveyGate("microphone-help") { true }).padding(8.dp),
            )
        }

        Caption("ConveyUnderstudy replaces onboarding carousels and empty-state tours (one-element.per-element). The empty list shows one example, performs it once and rests; the first real note folds it to a Ghost you can bring back.")
        var understudyRound by remember { mutableIntStateOf(0) }
        key(understudyRound) {
            var notes by remember { mutableIntStateOf(0) }
            val understudy = rememberConveyUnderstudyState()
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("New note", style = ink, modifier = Modifier.conveyOrigin("new-note").clickable { notes++ }.padding(8.dp))
                Text("Start over", style = ink, modifier = Modifier.clickable { understudyRound++ }.padding(8.dp))
            }
            ConveyUnderstudy(
                understudy,
                itemCount = notes,
                name = "Groceries",
                label = "note",
                origin = "new-note",
                color = ConveyColor.OnSurface,
                modifier = Modifier.fillMaxWidth(),
                items = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        repeat(notes) { Text("Letter to Ada ${it + 1}", style = ink, modifier = Modifier.fillMaxWidth().background(ConveyColor.SurfaceContainerHigh).padding(14.dp)) }
                    }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().background(ConveyColor.SurfaceContainerHigh).padding(14.dp)) {
                    Text("Groceries", style = ink)
                    Text("Eggs, oats, lemons", style = captionInk)
                    Step("swipe to archive") {
                        Text("Archive", style = captionInk, modifier = Modifier.border(1.dp, ConveyColor.OnSurfaceVariant, ConveyShape.Small).padding(horizontal = 12.dp, vertical = 6.dp))
                    }
                }
            }
        }
    }
}
