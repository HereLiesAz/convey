package compose.conveyance

/**
 * Splits [text] into user-perceived characters, so a per-glyph effect never cuts one in half.
 *
 * `String.forEach` walks UTF-16 code units: an emoji becomes two lone surrogates, an "e" with a
 * combining accent becomes two glyphs, a flag becomes two letters. This keeps together:
 *
 * - surrogate pairs;
 * - a base character and the combining marks, variation selectors, skin-tone modifiers and tag
 *   characters that follow it;
 * - zero-width-joiner sequences (family and profession emoji);
 * - pairs of regional indicators (flags);
 * - keycaps, CR LF, and Hangul jamo syllables.
 *
 * It is a compact subset of Unicode's grapheme-cluster rules (UAX 29), not a full implementation:
 * there is no `Intl.Segmenter` in common Kotlin, and a table-driven segmenter would add far more
 * data than this one use needs. Scripts whose letters change shape with their neighbours cannot be
 * split at all; see [needsContextualShaping].
 */
internal fun splitGraphemes(text: String): List<String> {
    if (text.isEmpty()) return emptyList()
    val clusters = ArrayList<String>()
    var start = 0
    var i = 0
    var previous = -1
    var regionalIndicators = 0
    var pictographicBeforeJoiner = false

    while (i < text.length) {
        val cp = codePointAt(text, i)
        val width = if (cp > 0xFFFF) 2 else 1

        if (i == start) {
            previous = cp
            regionalIndicators = if (isRegionalIndicator(cp)) 1 else 0
            pictographicBeforeJoiner = isPictographic(cp)
            i += width
            continue
        }

        val joins = when {
            previous == '\r'.code && cp == '\n'.code -> true
            isControl(previous) || isControl(cp) -> false
            isExtend(cp) -> true
            previous == ZERO_WIDTH_JOINER && pictographicBeforeJoiner && isPictographic(cp) -> true
            isRegionalIndicator(cp) && isRegionalIndicator(previous) && regionalIndicators % 2 == 1 -> true
            joinsHangul(previous, cp) -> true
            else -> false
        }

        if (!joins) {
            clusters.add(text.substring(start, i))
            start = i
            regionalIndicators = if (isRegionalIndicator(cp)) 1 else 0
            pictographicBeforeJoiner = isPictographic(cp)
        } else {
            if (isRegionalIndicator(cp)) regionalIndicators++
            // A joiner keeps the pictographic state of the character it follows; an extender
            // (skin tone, variation selector) does too.
            if (isPictographic(cp)) pictographicBeforeJoiner = true
        }
        previous = cp
        i += width
    }
    clusters.add(text.substring(start))
    return clusters
}

/**
 * True when [text] contains a script whose letters take their shape, order or direction from their
 * neighbours: Arabic and Syriac (joining), Hebrew (right to left), the Indic, Thai, Lao, Tibetan,
 * Myanmar and Khmer scripts (reordering vowels and conjuncts), Mongolian and N'Ko.
 *
 * Such text must be laid out as one run. Cut into per-letter `Text`s it loses its joins, shows its
 * letters in the wrong order, or both.
 */
internal fun needsContextualShaping(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val cp = codePointAt(text, i)
        if (cp >= 0x0590 && isContextualScript(cp)) return true
        i += if (cp > 0xFFFF) 2 else 1
    }
    return false
}

private fun isContextualScript(cp: Int): Boolean =
    cp in 0x0590..0x08FF || // Hebrew, Arabic, Syriac, Thaana, N'Ko, Arabic extended
        cp in 0x0900..0x0FFF || // Indic scripts, Thai, Lao, Tibetan
        cp in 0x1000..0x109F || // Myanmar
        cp in 0x1780..0x17FF || // Khmer
        cp in 0x1800..0x18AF || // Mongolian
        cp in 0xFB1D..0xFDFF || // Hebrew and Arabic presentation forms
        cp in 0xFE70..0xFEFF // Arabic presentation forms B

private const val ZERO_WIDTH_JOINER = 0x200D
private const val ZERO_WIDTH_NON_JOINER = 0x200C

private fun codePointAt(text: String, index: Int): Int {
    val high = text[index]
    if (high.isHighSurrogate() && index + 1 < text.length) {
        val low = text[index + 1]
        if (low.isLowSurrogate()) {
            return 0x10000 + ((high.code - 0xD800) shl 10) + (low.code - 0xDC00)
        }
    }
    return high.code
}

private fun isControl(cp: Int): Boolean =
    cp < 0x20 || cp in 0x7F..0x9F || cp == 0x2028 || cp == 0x2029

private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF

private fun isExtend(cp: Int): Boolean = when {
    cp == ZERO_WIDTH_JOINER || cp == ZERO_WIDTH_NON_JOINER -> true
    cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF -> true // variation selectors
    cp in 0x1F3FB..0x1F3FF -> true // emoji skin-tone modifiers
    cp in 0xE0020..0xE007F -> true // tag characters (subdivision flags)
    cp == 0x20E3 -> true // combining enclosing keycap
    cp <= 0xFFFF -> {
        val category = cp.toChar().category
        category == CharCategory.NON_SPACING_MARK ||
            category == CharCategory.ENCLOSING_MARK ||
            category == CharCategory.COMBINING_SPACING_MARK
    }
    else -> false
}

/** The emoji and symbol blocks a zero-width joiner can bind together. An approximation of Extended_Pictographic. */
private fun isPictographic(cp: Int): Boolean =
    cp in 0x1F300..0x1FAFF || cp in 0x1F000..0x1F2FF || cp in 0x2600..0x27BF ||
        cp in 0x2B00..0x2BFF || cp in 0x2190..0x21FF || cp in 0x2300..0x23FF ||
        cp == 0x00A9 || cp == 0x00AE || cp == 0x203C || cp == 0x2049 || cp == 0x2122 ||
        cp == 0x2139 || cp == 0x24C2 || cp in 0x25A0..0x25FF || cp == 0x3030 || cp == 0x303D ||
        cp == 0x3297 || cp == 0x3299 || cp in 0x2934..0x2935

private fun isHangulL(cp: Int) = cp in 0x1100..0x115F || cp in 0xA960..0xA97C
private fun isHangulV(cp: Int) = cp in 0x1160..0x11A7 || cp in 0xD7B0..0xD7C6
private fun isHangulT(cp: Int) = cp in 0x11A8..0x11FF || cp in 0xD7CB..0xD7FB
private fun isHangulSyllable(cp: Int) = cp in 0xAC00..0xD7A3
private fun isHangulLV(cp: Int) = isHangulSyllable(cp) && (cp - 0xAC00) % 28 == 0

private fun joinsHangul(previous: Int, next: Int): Boolean = when {
    isHangulL(previous) -> isHangulL(next) || isHangulV(next) || isHangulSyllable(next)
    isHangulLV(previous) || isHangulV(previous) -> isHangulV(next) || isHangulT(next)
    isHangulSyllable(previous) || isHangulT(previous) -> isHangulT(next)
    else -> false
}
