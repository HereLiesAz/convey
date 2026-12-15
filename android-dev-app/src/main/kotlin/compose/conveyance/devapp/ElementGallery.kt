package compose.conveyance.devapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.foundation.ConveyChip
import compose.conveyance.foundation.ConveyField
import compose.conveyance.foundation.ConveyHold
import compose.conveyance.foundation.ConveyLabels
import compose.conveyance.foundation.ConveyNotice
import compose.conveyance.foundation.ConveyState
import compose.conveyance.foundation.ConveyStepper
import compose.conveyance.foundation.ConveySwitch
import compose.conveyance.tokens.ConveyColor

/**
 * Dev-only gallery for the nine-state element set. Pick a state with the chips and the same
 * state is handed to every element below, so you can compare how each one renders it. Compiled
 * on desktop only; not a test, and not a substitute for looking at it on a screen.
 */
@Composable
fun ElementGallery() {
    var state by remember { mutableStateOf(ConveyState.Rest) }
    var checked by remember { mutableStateOf(false) }
    var stepper by remember { mutableIntStateOf(3) }
    var text by remember { mutableStateOf("") }
    var masked by remember { mutableStateOf("sample-text") }
    val labels = ConveyLabels(
        blocked = "Needs a name first",
        yielding = "Saving",
        settled = "Saved",
        refused = "Not saved: name is empty",
        residue = "Removed",
    )

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Elements, nine states", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ConveyState.entries.forEach { s ->
                ConveyChip(
                    label = { Text(s.name) },
                    selected = s == state,
                    onClick = { state = s },
                )
            }
        }
        ConveyChip(label = { Text("Noir") }, state = state, labels = labels, onRefuse = {}, onUndo = { state = ConveyState.Rest })
        ConveySwitch(
            checked = checked,
            onCheckedChange = { checked = it },
            state = state,
            labels = labels,
            contentDescription = "Dark mode",
        )
        ConveyStepper(value = stepper, onValueChange = { stepper = it }, state = state, labels = labels, range = 0..5)
        ConveyField(value = text, onValueChange = { text = it }, label = "Name", state = state, labels = labels)
        // Masked entry (docs/MASKED-FIELD.md): bullets, a last-character reveal, a show/hide control. Sample text only.
        ConveyField(value = masked, onValueChange = { masked = it }, label = "Passphrase", state = state, labels = labels, masked = true)
        ConveyHold(onConfirm = {}, state = state, labels = labels, modifier = Modifier.padding(top = 4.dp))
        ConveyNotice(state = state, labels = labels, actionLabel = "Fix", onAction = {})
    }
}
