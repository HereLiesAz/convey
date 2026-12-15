package compose.conveyance.foundation

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.AnnotatedString
import compose.conveyance.ConveyGrammar

// Masked entry for ConveyField: the pure decisions live here so they can be unit-tested without a
// composition. Nothing in this file logs, formats or stores a value; the secret only ever flows
// through the functions below as an argument.

/** The default mask glyph: a bullet, as the platform's `PasswordVisualTransformation` uses. */
const val ConveyDefaultMaskCharacter: Char = '•'

/**
 * The words a masked [ConveyField]'s show/hide control says to a screen reader. The control's
 * description is the action it would take ([show] while the text is hidden, [hide] while it is
 * shown); its state description says how the text is now ([hidden] or [shown]). None of them ever
 * carries the value.
 *
 * @param show What the control does while the text is hidden.
 * @param hide What the control does while the text is shown.
 * @param shown The control's state description while the text is shown.
 * @param hidden The control's state description while the text is hidden.
 */
@Immutable
data class ConveyRevealLabels(
    val show: String = "Show text",
    val hide: String = "Hide text",
    val shown: String = "shown",
    val hidden: String = "hidden",
)

/**
 * Whether [next] is [previous] with exactly one character (one Unicode code point) typed or pasted
 * at the end. Only then does a masked field show the new character in the clear for a moment;
 * deleting, replacing, inserting in the middle, or pasting several characters does not.
 */
internal fun conveyMaskAppendedOne(previous: String, next: String): Boolean {
    if (next.length <= previous.length || !next.startsWith(previous)) return false
    val added = next.length - previous.length
    return when (added) {
        1 -> !next[next.lastIndex].isSurrogate()
        2 -> next[next.length - 2].isHighSurrogate() && next[next.lastIndex].isLowSurrogate()
        else -> false
    }
}

/**
 * The index where the clear tail starts after an edit from [previous] to [next], or -1 for none.
 * It is [previous]'s length when one character was appended (see [conveyMaskAppendedOne]) and
 * [reveal] is true; every other edit hides everything.
 */
internal fun conveyMaskRevealStart(previous: String, next: String, reveal: Boolean): Int =
    if (reveal && conveyMaskAppendedOne(previous, next)) previous.length else -1

/**
 * How long the just-typed character stays in the clear, in milliseconds; 0 for never.
 *
 * The time comes from the motion grammar so a product tunes it where it tunes every other duration:
 * it is the period of the `yield` meaning (one rhythmic period). A snapped `yield` (what reduced
 * motion makes of every meaning, see [ConveyGrammar.reduced]) is 0: under reduced motion nothing
 * is held, so there is no reveal and the character masks at once. [override] replaces the grammar's
 * time when it is positive; 0 or less turns the reveal off. A snapped grammar wins over [override].
 */
internal fun conveyMaskRevealMillis(grammar: ConveyGrammar, override: Long?): Long {
    val spec = grammar["yield"]
    if (spec is SnapSpec<*>) return 0L
    if (override != null) return override.coerceAtLeast(0L)
    return if (spec is TweenSpec<*>) spec.durationMillis.toLong().coerceAtLeast(0L) else 1100L
}

/**
 * The text a masked field draws: [mask] for every character, except the characters from
 * [clearFrom] on, which stay as typed (-1 for none). A UTF-16 unit maps to one mask glyph, as the
 * platform's `PasswordVisualTransformation` does, so the offset mapping is the identity and the
 * cursor and selection land where they would in the clear text.
 */
internal fun conveyMaskText(text: String, mask: Char, clearFrom: Int): String {
    if (text.isEmpty()) return text
    val from = if (clearFrom in 0..text.length) clearFrom else text.length
    return buildString(text.length) {
        for (i in text.indices) append(if (i >= from) text[i] else mask)
    }
}

/** A [VisualTransformation] that masks all of the text but the tail from [clearFrom] (-1: all masked). */
internal class ConveyMaskTransformation(
    private val mask: Char,
    private val clearFrom: Int = -1,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(AnnotatedString(conveyMaskText(text.text, mask, clearFrom)), OffsetMapping.Identity)

    override fun equals(other: Any?): Boolean =
        other is ConveyMaskTransformation && other.mask == mask && other.clearFrom == clearFrom

    override fun hashCode(): Int = 31 * mask.code + clearFrom

    // The mask and the tail's index say nothing about the text, but keep the value out of any print anyway.
    override fun toString(): String = "ConveyMaskTransformation"
}

/**
 * The keyboard options a masked field uses: the caller's own, with a password keyboard when they
 * left the type at its default (so a number pad or an email keyboard they chose stays) and
 * autocorrect off, so a keyboard neither suggests from nor learns the secret. Unmasked fields keep
 * the caller's options as given.
 */
internal fun conveyMaskKeyboardOptions(options: KeyboardOptions, masked: Boolean): KeyboardOptions {
    if (!masked) return options
    val keepsType = options.keyboardType != KeyboardType.Unspecified && options.keyboardType != KeyboardType.Text
    return options.copy(
        keyboardType = if (keepsType) options.keyboardType else KeyboardType.Password,
        autoCorrectEnabled = false,
    )
}

/** What the show/hide control reads as: its [ConveyRevealLabels] action and state, for [shown]. */
internal fun conveyRevealDescription(labels: ConveyRevealLabels, shown: Boolean): Pair<String, String> =
    if (shown) labels.hide to labels.shown else labels.show to labels.hidden
