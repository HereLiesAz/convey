package compose.conveyance.devapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyPalette
import compose.conveyance.ConveyShapeSet
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyStyle
import compose.conveyance.foundation.ConveyCard
import compose.conveyance.foundation.ConveyChip
import compose.conveyance.foundation.ConveyField
import compose.conveyance.foundation.ConveyHold
import compose.conveyance.foundation.ConveyLabels
import compose.conveyance.foundation.ConveyNotice
import compose.conveyance.foundation.ConveySlider
import compose.conveyance.foundation.ConveySliderOrientation
import compose.conveyance.foundation.ConveySwitch
import compose.conveyance.tokens.ConveyColor

/**
 * Dev-only gallery for the corner families and the slider wiggle. Each row draws the same chip,
 * switch and slider under one `ConveyShapeSet`: Pill, Soft, Organic, Rectangle and a custom set
 * built from two arbitrary shapes. The three sliders at the bottom are the wiggle demonstration:
 * leave them alone and, now and then, one wiggles along its axis; never two together, never one
 * straight after another. Detail: docs/SHAPES-AND-WIGGLE.md. Not a test.
 */
@Composable
fun ShapesGallery() {
    val families = listOf(
        "Pill" to ConveyShapeSet.Pill,
        "Soft" to ConveyShapeSet.Soft,
        "Organic" to ConveyShapeSet.Organic,
        "Rectangle" to ConveyShapeSet.Rectangle,
        "Custom (cut / rectangle)" to ConveyShapeSet(control = CutCornerShape(8.dp), surface = RectangleShape),
    )
    var on by remember { mutableStateOf(true) }
    var level by remember { mutableFloatStateOf(40f) }
    var gain by remember { mutableFloatStateOf(60f) }
    var depth by remember { mutableFloatStateOf(20f) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Corner families", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))
        families.forEach { (name, set) ->
            CompositionLocalProvider(LocalConveyStyle provides ConveyStyle(shape = set)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = TextStyle(color = ConveyColor.OnSurfaceVariant, fontSize = 14.sp))
                    ConveyChip(label = { Text("Noir") }, selected = on, onClick = { on = !on })
                    ConveySwitch(checked = on, onCheckedChange = { on = it }, contentDescription = "$name switch")
                    ConveyField(value = "sample-text", onValueChange = {}, label = "Passphrase", masked = true, modifier = Modifier.width(280.dp))
                }
            }
        }
        Text("Palette overrides", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))
        val noir = ConveyPalette.Default.copy(
            surfaceContainer = Color(0xFF111111),
            surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerLow = Color(0xFF0C0C0C),
            inverseSurface = Color(0xFF0B0B0B),
            inverseOnSurface = Color(0xFFEDEDED),
        )
        listOf("Default palette" to ConveyPalette.Default, "Noir palette" to noir).forEach { (name, palette) ->
            CompositionLocalProvider(LocalConveyStyle provides ConveyStyle(palette = palette)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, style = TextStyle(color = ConveyColor.OnSurfaceVariant, fontSize = 14.sp))
                    ConveyCard { Text("Card", style = TextStyle(color = ConveyColor.OnSurface)) }
                    ConveyField(value = "", onValueChange = {}, label = "Field")
                    ConveyNotice(labels = ConveyLabels(), actionLabel = "Fix", onAction = {})
                    ConveyHold(onConfirm = {})
                }
            }
        }
        Text("Slider wiggle: leave these alone", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(48.dp), modifier = Modifier.padding(vertical = 24.dp)) {
            ConveySlider(value = level, onValueChange = { level = it }, label = "Level", length = 240.dp)
            ConveySlider(value = gain, onValueChange = { gain = it }, label = "Gain", length = 240.dp)
            ConveySlider(
                value = depth,
                onValueChange = { depth = it },
                label = "Depth",
                orientation = ConveySliderOrientation.Vertical,
                length = 200.dp,
            )
        }
    }
}
