package compose.conveyance.devapp

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import compose.conveyance.foundation.ConveyFuse
import compose.conveyance.foundation.ConveyFusePhase
import compose.conveyance.foundation.ConveyOffer
import compose.conveyance.foundation.ConveyOfferPhase
import compose.conveyance.foundation.ConveyShoal
import compose.conveyance.foundation.ConveySummons
import compose.conveyance.foundation.ConveyTether
import compose.conveyance.foundation.ConveyTetherPhase
import compose.conveyance.foundation.rememberConveyFuseState
import compose.conveyance.foundation.rememberConveyTetherState
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyShape
import kotlinx.coroutines.delay

private val ink = TextStyle(color = ConveyColor.OnSurface, fontSize = 16.sp)

/**
 * Dev-only gallery for the four mechanisms ported from convey-web: a fuse on a sent message, a
 * shoal of five rows with a bulk delete, a summons over three offers, and a tether with an online
 * switch. Compiled Android only; not a test.
 */
@Composable
fun InventionsGallery() {
    Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Text("Fuse, Shoal, Summons, Tether", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))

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
    }
}
