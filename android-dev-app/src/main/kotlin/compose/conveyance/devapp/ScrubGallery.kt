package compose.conveyance.devapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.foundation.ConveyScrubAxis
import compose.conveyance.foundation.ConveyScrubColors
import compose.conveyance.foundation.ConveyScrubDirection
import compose.conveyance.foundation.ConveyScrubField
import compose.conveyance.foundation.ConveyScrubShape
import compose.conveyance.foundation.ConveyScrubSize
import compose.conveyance.tokens.ConveyColor

/**
 * Dev-only gallery for ConveyScrubField: one field per axis, a single-direction one, both sizing
 * modes and the three shapes, with and without fill and outline. Compiled Android only; not a test.
 */
@Composable
fun ScrubGallery() {
    var tempo by remember { mutableFloatStateOf(120f) }
    var gain by remember { mutableFloatStateOf(0f) }
    var pan by remember { mutableFloatStateOf(0f) }
    var lift by remember { mutableFloatStateOf(10f) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Scrub fields", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 48.dp, horizontal = 24.dp),
        ) {
            ConveyScrubField(
                value = tempo,
                onValueChange = { tempo = it },
                label = "Tempo",
                valueRange = 20f..300f,
                size = ConveyScrubSize.Diameter(64.dp),
            )
            ConveyScrubField(
                value = gain,
                onValueChange = { gain = it },
                label = "Gain",
                axis = ConveyScrubAxis.Vertical,
                valueRange = -24f..24f,
                step = 0.5f,
                shape = ConveyScrubShape.Rounded,
                size = ConveyScrubSize.Type(fontSize = 18.sp, padding = 10.dp),
                colors = ConveyScrubColors(
                    text = ConveyColor.OnSurface,
                    fill = ConveyColor.Primary,
                    outline = ConveyColor.Primary,
                    showFill = false,
                    showOutline = true,
                ),
            )
            ConveyScrubField(
                value = pan,
                onValueChange = { pan = it },
                label = "Pan",
                axis = ConveyScrubAxis.Both,
                valueRange = -100f..100f,
                shape = ConveyScrubShape.Square,
                size = ConveyScrubSize.Diameter(48.dp),
            )
            ConveyScrubField(
                value = lift,
                onValueChange = { lift = it },
                label = "Lift",
                axis = ConveyScrubAxis.Vertical,
                direction = ConveyScrubDirection.Up,
                colors = ConveyScrubColors(
                    text = ConveyColor.OnSurface,
                    fill = ConveyColor.Tertiary,
                    outline = ConveyColor.Tertiary,
                    showFill = false,
                ),
            )
        }
    }
}
