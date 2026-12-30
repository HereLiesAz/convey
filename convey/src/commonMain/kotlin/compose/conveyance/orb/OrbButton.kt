package compose.conveyance.orb

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import compose.conveyance.ConveyWeight

/** What an orb button draws inside its circle. */
sealed interface OrbIcon {
    /** A vector, tinted with the button's ink. */
    class Vector(val image: ImageVector) : OrbIcon {
        override fun equals(other: Any?): Boolean = other is Vector && other.image == image
        override fun hashCode(): Int = image.hashCode()
    }

    /**
     * Anything else, drawn by the caller in the button's ink (see [OrbIcons.DottedSquare]).
     *
     * Two are the same icon when their keys are equal, and the orb morphs only between different icons.
     * The key is the lambda itself unless one is given: give one where a lambda is rebuilt on recomposition.
     */
    class Draw private constructor(private val key: Any, val content: @Composable (ink: Color) -> Unit) : OrbIcon {
        constructor(content: @Composable (ink: Color) -> Unit) : this(content, content)

        override fun equals(other: Any?): Boolean = other is Draw && other.key == key
        override fun hashCode(): Int = key.hashCode()

        companion object {
            /** A drawn icon known by [key] rather than by its lambda. */
            fun keyed(key: Any, content: @Composable (ink: Color) -> Unit): Draw = Draw(key, content)
        }
    }
}

/**
 * One button of the orb's panel. Every button is an icon in a circle; [label] is its accessibility
 * description and its click label, never drawn.
 *
 * Emphasis is [weight]: [ConveyWeight.Heroic] is the filled hero, [ConveyWeight.Primary] a
 * high-contrast outline, anything quieter a grey outline. Offer one Heroic button at a time.
 *
 * @param id stable identity; the host maps it back to its own action.
 * @param longPress what a long press on this button does instead, or `null`. It is never listed itself.
 * @param destructive draws the ink in the error colour.
 * @param caption words drawn beside the circle while the panel is a column, for a button whose icon alone does not say what
 *   it does (usually the hero). `null` draws nothing; [label] stays the accessibility description either way.
 */
@Immutable
data class OrbButton(
    val id: String,
    val label: String,
    val weight: ConveyWeight,
    val icon: OrbIcon,
    val longPress: OrbButton? = null,
    val destructive: Boolean = false,
    val caption: String? = null,
)
