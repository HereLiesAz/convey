package compose.conveyance.orb

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import compose.conveyance.LocalConveyStyle

/** The orb's measurements. */
object OrbDefaults {
    /** The orb's diameter. */
    val Size = 56.dp

    /** The gap the orb keeps from the layer's edges. */
    val Margin = 16.dp

    /** The gap between the orb and its panel. */
    val PanelGap = 8.dp

    /** How far below its resting place the panel starts when it opens. */
    val PanelRise = 12.dp

    /** The widest the panel gets. */
    val PanelMaxWidth = 280.dp

    /** Every button is this tall and wide: the touch-target minimum. */
    val ButtonSize = 48.dp

    /** How far one press of an arrow key moves the orb. */
    val KeyStep = 24.dp

    /** How far one "Move" action of assistive technology moves the orb. */
    val ActionStep = 72.dp

    /** How visible the orb is while the user works in the app beneath it. */
    const val FadedAlpha = 0.3f
}

/**
 * The orb's colours. Every button is filled with [face] (nothing sits behind them) except the hero.
 */
@Immutable
data class OrbColors(
    /** The orb and the non-hero buttons. */
    val face: Color,
    /** The orb's rim, the prompt input's text, and Primary buttons' ink and rim. */
    val rim: Color,
    /** The hero button's fill and rim. */
    val hero: Color,
    /** The hero button's ink. */
    val onHero: Color,
    /** Secondary buttons' ink, and the prompt placeholder. */
    val quiet: Color,
    /** Secondary buttons' rim. */
    val quietRim: Color,
    /** A destructive button's ink. */
    val destructive: Color,
)

/** Amber: the hero fill ideaz uses. */
val OrbAmber = Color(0xFFFFC107)

/** Colours read from the surrounding [ConveyStyle][compose.conveyance.ConveyStyle]'s palette, as every other element's are. */
@Composable
fun orbColors(hero: Color = OrbAmber, onHero: Color = Color.Black): OrbColors {
    val p = LocalConveyStyle.current.palette
    return OrbColors(
        face = p.surface, rim = p.onSurface, hero = hero, onHero = onHero,
        quiet = p.onSurfaceVariant, quietRim = p.outline, destructive = p.error,
    )
}

/** Colours read from the surrounding Material theme, for an orb dropped into an app that has one and no Convey style. */
@Composable
fun orbMaterialColors(hero: Color = OrbAmber, onHero: Color = Color.Black): OrbColors {
    val s = MaterialTheme.colorScheme
    return OrbColors(
        face = s.background, rim = s.onBackground, hero = hero, onHero = onHero,
        quiet = s.onSurfaceVariant, quietRim = s.outline, destructive = s.error,
    )
}

/** Icons the library draws itself, so a host needs no icon set for them. */
object OrbIcons {
    /** The two dots an orb with no icon wears. */
    val Dots: OrbIcon = OrbIcon.Draw { ink ->
        Canvas(Modifier.size(OrbDefaults.Size)) {
            val r = size.minDimension * 0.08f
            val dx = size.width * 0.14f
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(ink, r, Offset(c.x - dx, c.y))
            drawCircle(ink, r, Offset(c.x + dx, c.y))
        }
    }

    /** The dotted square a "select" action uses. */
    val DottedSquare: OrbIcon = OrbIcon.Draw { ink ->
        Canvas(Modifier.size(22.dp)) {
            val stroke = 2.dp.toPx()
            drawRoundRect(
                color = ink,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(3.dp.toPx()),
                style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(stroke, stroke * 1.6f))),
            )
        }
    }
}
