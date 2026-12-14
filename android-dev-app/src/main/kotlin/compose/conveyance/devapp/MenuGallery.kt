package compose.conveyance.devapp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.foundation.ConveyMenu
import compose.conveyance.foundation.ConveyMenuDirection
import compose.conveyance.foundation.ConveyMenuItem
import compose.conveyance.foundation.ConveyMenuNested
import compose.conveyance.foundation.ConveyMenuUnfold
import compose.conveyance.tokens.ConveyColor

private enum class GalleryGlyph { Ring, Square, Triangle }

@Composable
private fun glyph(kind: GalleryGlyph): @Composable () -> Unit = {
    val color = LocalContentColor.current
    Canvas(Modifier.size(18.dp)) {
        val stroke = Stroke(width = 2.5f * density)
        when (kind) {
            GalleryGlyph.Ring -> drawCircle(color, radius = size.minDimension / 2 - stroke.width, style = stroke)
            GalleryGlyph.Square -> drawRect(color, Offset(stroke.width, stroke.width), Size(size.width - 2 * stroke.width, size.height - 2 * stroke.width), style = stroke)
            GalleryGlyph.Triangle -> drawPath(
                Path().apply { moveTo(size.width / 2, stroke.width); lineTo(size.width - stroke.width, size.height - stroke.width); lineTo(stroke.width, size.height - stroke.width); close() },
                color, style = stroke,
            )
        }
    }
}

/**
 * Dev-only gallery for [ConveyMenu]'s icons and nesting: a list that mixes icon and text-only items
 * with an inline-expanding parent and a drilling one, an icon-only trigger, and the rail unfolding
 * down and up (icons only, a floating label beside each). Docs: docs/MENU.md. Not a test.
 */
@Composable
fun MenuGallery() {
    val ring = glyph(GalleryGlyph.Ring)
    val square = glyph(GalleryGlyph.Square)
    val triangle = glyph(GalleryGlyph.Triangle)
    val items = listOf(
        ConveyMenuItem("Open", icon = ring),
        ConveyMenuItem("Plain text item"),
        ConveyMenuItem(
            "Move to", icon = square, nested = ConveyMenuNested.Expand,
            children = listOf(ConveyMenuItem("Inbox", icon = ring), ConveyMenuItem("Archive")),
        ),
        ConveyMenuItem(
            "Share", icon = triangle, nested = ConveyMenuNested.Drill,
            children = listOf(
                ConveyMenuItem("Copy link", icon = ring),
                ConveyMenuItem("Invite", icon = square, nested = ConveyMenuNested.Drill, children = listOf(ConveyMenuItem("Viewer"), ConveyMenuItem("Editor"))),
            ),
        ),
    )
    var chosen by remember { mutableStateOf("nothing yet") }
    var listOpen by remember { mutableStateOf(false) }
    var iconOpen by remember { mutableStateOf(false) }
    var downOpen by remember { mutableStateOf(false) }
    var upOpen by remember { mutableStateOf(false) }
    val choose: (ConveyMenuItem) -> Unit = {
        chosen = it.label
        listOpen = false; iconOpen = false; downOpen = false; upOpen = false
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Menu icons and nesting", style = TextStyle(color = ConveyColor.OnSurface, fontSize = 22.sp))
        Text("Chosen: $chosen", style = TextStyle(color = ConveyColor.OnSurfaceVariant, fontSize = 14.sp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.Top) {
            ConveyMenu("LIST", items, listOpen, { listOpen = it }, choose, direction = ConveyMenuDirection.Down)
            ConveyMenu("Actions", items, iconOpen, { iconOpen = it }, choose, icon = ring, iconOnly = true, direction = ConveyMenuDirection.Down)
            ConveyMenu("Rail down", items, downOpen, { downOpen = it }, choose, icon = square, iconOnly = true, unfold = ConveyMenuUnfold.Down)
            ConveyMenu("Rail up", items, upOpen, { upOpen = it }, choose, icon = triangle, iconOnly = true, unfold = ConveyMenuUnfold.Up)
        }
    }
}
