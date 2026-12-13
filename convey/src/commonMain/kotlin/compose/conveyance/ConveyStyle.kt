package compose.conveyance

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyShape

/**
 * The five customization levers every Convey element reads, as one value.
 *
 * - [tone]: mono, or any accent with its own on-accent colour.
 * - [shape]: the corner family — one radius token per surface class, never hard-coded per element.
 * - [palette]: the colours every foundation element draws with; see [ConveyPalette]. The default is [compose.conveyance.tokens.ConveyColor]'s reference palette.
 * - [fontFamily]: the typeface of the text elements draw. Null (the default) leaves the ambient
 *   Material text style's family, which is today's look. [ConveySystem] provides it to the content
 *   below it; an element that sets its own family (kinetic and design text) keeps it.
 * - [density]: how tall a control draws. The touch target never drops below
 *   [compose.conveyance.tokens.ConveySize.Component.MinTouchTarget] whatever is drawn.
 * - [motionSpeed] and [reduceMotion]: one multiplier over the whole grammar, and the collapse of
 *   every motion to a snap (see [ConveyGrammar.scaled] and [ConveyGrammar.reduced]).
 *
 * The fifth lever, labels, is per element and per state — see
 * [compose.conveyance.foundation.ConveyLabels]. Weight is [ConveyWeight], unchanged.
 *
 * Provide it with [ConveySystem]'s `style`, or read the current one from [LocalConveyStyle]. The
 * default is exactly the look the library had before this type existed.
 */
@Immutable
data class ConveyStyle(
    val tone: ConveyTone = ConveyTone.Mono,
    val shape: ConveyShapeSet = ConveyShapeSet.Pill,
    val density: ConveyDensity = ConveyDensity.Comfortable,
    val motionSpeed: Float = 1f,
    val reduceMotion: Boolean = false,
    val palette: ConveyPalette = ConveyPalette.Default,
    val fontFamily: FontFamily? = null,
) {
    init {
        require(motionSpeed > 0f) { "ConveyStyle: motionSpeed must be positive, was $motionSpeed." }
    }

    /** [grammar] with this style's speed and reduce-motion applied. A default style returns [grammar] itself. */
    fun resolve(grammar: ConveyGrammar): ConveyGrammar =
        if (reduceMotion) grammar.reduced() else grammar.scaled(motionSpeed)

    /**
     * [grammar] as [ConveySystem] provides it under [policy]: reduced to snaps when this style asks
     * for it or [policy] is [ConveyMotionPolicy.Rest] (the person's reduced-motion setting, or a
     * surface's own ceiling), otherwise scaled by [motionSpeed].
     */
    internal fun resolve(grammar: ConveyGrammar, policy: ConveyMotionPolicy): ConveyGrammar =
        if (policy == ConveyMotionPolicy.Rest) grammar.reduced() else resolve(grammar)
}

/**
 * Where an element's emphasis colour comes from. [Mono] is the library's own reading of "no hue":
 * emphasis is carried by inversion (on-surface over surface), not by a colour.
 */
@Immutable
sealed interface ConveyTone {
    /** The emphasis colour: fills a selected element, a progress fill, an indicator. */
    val accent: Color

    /** Content on top of [accent]. Chosen by the caller to clear 4.5:1. */
    val onAccent: Color

    /** Inversion only. */
    data object Mono : ConveyTone {
        override val accent: Color = ConveyColor.OnSurface
        override val onAccent: Color = ConveyColor.Surface
    }

    /** A hue, with the content colour that reads on it. */
    data class Accent(override val accent: Color, override val onAccent: Color) : ConveyTone
}

/**
 * The corner family. [control] is for things you press; [surface] is for things you read.
 *
 * Neither has to be a circle or any preset: build one from any two [Shape]s, e.g.
 * `ConveyShapeSet(control = CutCornerShape(8.dp), surface = RectangleShape)`. The presets below
 * are conveniences.
 */
@Immutable
data class ConveyShapeSet(val control: Shape, val surface: Shape) {
    companion object {
        /** Fully round controls, generous cards. The library default. */
        val Pill = ConveyShapeSet(ConveyShape.Circle, ConveyShape.ExtraLarge)

        /** Rounded rectangles, tighter than [Pill]. */
        val Soft = ConveyShapeSet(ConveyShape.Large, ConveyShape.Large)

        /** Squircle controls and cards. */
        val Organic = ConveyShapeSet(ConveyShape.Squircle, ConveyShape.Squircle)

        /** Plain rectangles: square corners on controls and surfaces alike. */
        val Rectangle = ConveyShapeSet(ConveyShape.None, ConveyShape.None)
    }
}

/** How tall a control draws. */
enum class ConveyDensity(val controlHeight: Dp) {
    Compact(44.dp),
    Comfortable(52.dp),
    Spacious(64.dp),
}

/** The current [ConveyStyle]. Provided by [ConveySystem]. */
val LocalConveyStyle: ProvidableCompositionLocal<ConveyStyle> =
    staticCompositionLocalOf { ConveyStyle() }
