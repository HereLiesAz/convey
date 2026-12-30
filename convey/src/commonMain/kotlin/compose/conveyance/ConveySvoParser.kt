package compose.conveyance

/**
 * A subject/verb/object triple extracted from a sentence by [parseSvoHeuristic] — see that
 * function's own doc comment for exactly how, and for why it is explicitly *not* a real syntactic
 * parser.
 */
data class ConveySvoParts(val subject: String, val verb: String, val obj: String)

/**
 * [ConveySvoParts] with positions: which of [tokens] (the sentence split on whitespace,
 * punctuation intact) are the subject, the verb and the object. [ConveySvoScene] needs the
 * positions, not just the words, because it renders the whole sentence and animates only these
 * three tokens in place.
 *
 * @param confidence the verb's score in the chunker's ranking; at least
 *   [ConveySvoChunker.MIN_CONFIDENCE], by construction, or there would be no parse.
 */
data class ConveySvoParse(
    val tokens: List<String>,
    val subjectIndex: Int,
    val verbIndex: Int,
    val objectIndex: Int,
    val confidence: Int,
) {
    /** The three chosen words with their edge punctuation removed. */
    val parts: ConveySvoParts
        get() = ConveySvoParts(
            subject = ConveySvoChunker.core(tokens[subjectIndex]),
            verb = ConveySvoChunker.core(tokens[verbIndex]),
            obj = ConveySvoChunker.core(tokens[objectIndex]),
        )
}

/**
 * Splits [sentence] into a subject/verb/object triple, or returns null when it cannot do so with
 * confidence. **Not a real syntactic parser** — building one is out of scope for this library (see
 * the "Implementation status" section of `docs/Procedural Animation of Subject-Verb-Object
 * Typography.md`); this is a scored chunker over WordNet data, and it declines rather than guess.
 *
 * The verb is the highest-scoring token of [ConveySvoChunker.MIN_CONFIDENCE] or more; see
 * [ConveySvoChunker] for the signals. Determiners, prepositions, pronouns, conjunctions and
 * auxiliaries can never be the verb, so "The dog chased the cat" gives `dog`/`chased`/`cat` even
 * though WordNet also has a verb "dog". Each noun phrase's head is taken as its last noun-like
 * word ("the quick brown fox" gives `fox`), which deliberately ignores modifiers rather than
 * attempting to parse them.
 *
 * Returns null for fewer than 3 words, when no token is a confident verb, and when no word
 * follows the verb for it to act on — callers fall back to ordinary kinetic text (see
 * [ConveySvoScene]) rather than force a shape that does not fit.
 */
fun parseSvoHeuristic(sentence: String): ConveySvoParts? = ConveySvoChunker.parse(sentence)?.parts

/** [parseSvoHeuristic] with token positions, for callers that render the whole sentence. */
fun parseSvo(sentence: String): ConveySvoParse? = ConveySvoChunker.parse(sentence)

/**
 * The chunker behind [parseSvoHeuristic]. Every candidate verb is scored from signals the
 * WordNet data supports without a part-of-speech tagger:
 *
 * - **Verb-only form** (+3): a word with a verb entry and no noun entry cannot be a noun.
 * - **Verbal inflection** (+2): an "-ed"/"-ing" form, or an irregular form from `verb.exc`
 *   ("sat", "told"), whose base differs from the word.
 * - **Verb frame** (+2): the next word is a determiner, preposition or pronoun — what follows a
 *   verb that takes an object or a complement ("chased *the*", "sat *on*", "told *her*").
 * - **Auxiliary before** (+2): "has chased", "will run".
 * - **Determiner before** (-3): the first word after "the"/"a"/"my" is inside a noun phrase.
 * - **Three-word sentence** (+2): the middle word of "Dogs chase cats" has nowhere else to be.
 *
 * Any word with a verb entry starts at 1. A token also needs [MIN_CONFIDENCE] to win, which a
 * lone ambiguous word ("fox" in "quick brown fox") never reaches. Ties go to the earlier token.
 */
object ConveySvoChunker {

    /** The lowest verb score the chunker will act on; below it [parse] returns null. */
    const val MIN_CONFIDENCE = 3

    private val DETERMINERS = setOf(
        "the", "a", "an", "this", "that", "these", "those", "my", "your", "his", "her", "its",
        "our", "their", "some", "any", "no", "every", "each", "all", "both", "another", "such",
    )

    private val PREPOSITIONS = setOf(
        "of", "in", "on", "at", "to", "for", "with", "by", "from", "into", "onto", "over", "under",
        "above", "below", "across", "through", "between", "among", "about", "against", "toward",
        "towards", "near", "off", "out", "up", "down", "upon", "within", "without", "around",
        "behind", "beside", "beyond", "during", "before", "after", "since", "until", "than", "as",
        "like", "past", "along", "inside", "outside", "beneath", "throughout",
    )

    private val PRONOUNS = setOf(
        "i", "you", "he", "she", "it", "we", "they", "me", "him", "us", "them", "who", "whom",
        "which", "what", "myself", "yourself", "himself", "herself", "itself", "ourselves",
        "themselves", "there", "here",
    )

    private val CONJUNCTIONS = setOf(
        "and", "or", "but", "nor", "so", "yet", "if", "because", "while", "although", "though",
        "when", "where", "whether", "unless", "once",
    )

    private val AUXILIARIES = setOf(
        "is", "are", "was", "were", "be", "been", "being", "am", "has", "have", "had", "do",
        "does", "did", "will", "would", "can", "could", "shall", "should", "may", "might", "must",
        "not", "n't", "never", "also", "just",
    )

    private val FUNCTION_WORDS: Set<String> =
        DETERMINERS + PREPOSITIONS + PRONOUNS + CONJUNCTIONS + AUXILIARIES

    /** A sentence token that carries letters: its position in the token list and its bare word. */
    private class Word(val tokenIndex: Int, val core: String, val endsClause: Boolean) {
        val lower: String = core.lowercase()
        val isFunction: Boolean get() = lower in FUNCTION_WORDS
    }

    /** A token's letters with edge punctuation and digits trimmed off ("cat." gives "cat"). */
    internal fun core(token: String): String = token.trim { !it.isLetter() }

    fun parse(sentence: String): ConveySvoParse? {
        val tokens = sentence.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val words = ArrayList<Word>(tokens.size)
        tokens.forEachIndexed { index, token ->
            val core = core(token)
            if (core.isNotEmpty()) {
                val last = token.last()
                words.add(Word(index, core, endsClause = last == ',' || last == ';' || last == ':'))
            }
        }

        // The verb is looked for clause by clause, so a participle in a trailing clause
        // ("..., chasing the gazelle") never outranks the main verb. The first clause with a
        // confident verb wins.
        var start = 0
        while (start < words.size) {
            var end = start
            while (end < words.size - 1 && !words[end].endsClause) end++
            parseClause(tokens, words, start, end)?.let { return it }
            start = end + 1
        }
        return null
    }

    private fun parseClause(tokens: List<String>, words: List<Word>, start: Int, end: Int): ConveySvoParse? {
        if (end - start + 1 < 3) return null

        var bestIndex = -1
        var bestScore = MIN_CONFIDENCE - 1
        for (i in (start + 1)..(end - 1)) {
            val score = verbScore(words, i, start, end) ?: continue
            if (score > bestScore) {
                bestScore = score
                bestIndex = i
            }
        }
        if (bestIndex < 0) return null

        val subject = subjectHead(words, start, bestIndex)
        val obj = objectHead(words, bestIndex, end) ?: return null
        return ConveySvoParse(
            tokens = tokens,
            subjectIndex = subject.tokenIndex,
            verbIndex = words[bestIndex].tokenIndex,
            objectIndex = obj.tokenIndex,
            confidence = bestScore,
        )
    }

    /** The verb score of `words[i]` inside the clause `start..end`, or null when it cannot be the verb. */
    private fun verbScore(words: List<Word>, i: Int, start: Int, end: Int): Int? {
        val word = words[i]
        if (word.isFunction) return null
        val verbLemma = ConveyVerbLexicon.lemmatize(word.core) ?: return null

        var score = 1
        if (ConveyNounLexicon.lemmatize(word.core) == null) score += 3

        val lower = word.lower
        val inflected = verbLemma != lower &&
            (lower.endsWith("ed") || lower.endsWith("ing") || ConveyVerbLexicon.isIrregularForm(word.core))
        if (inflected) score += 2

        val previous = words[i - 1].lower
        val next = words[i + 1].lower
        if (previous in DETERMINERS) score -= 3
        if (previous in AUXILIARIES) score += 2
        if (next in DETERMINERS || next in PREPOSITIONS || next in PRONOUNS) score += 2
        if (end - start + 1 == 3) score += 2
        return score
    }

    /** The head noun of the noun phrase that ends just before the verb. */
    private fun subjectHead(words: List<Word>, clauseStart: Int, verbIndex: Int): Word {
        var end = verbIndex - 1
        // A trailing auxiliary or adverb ("The dog has", "The dog never", "She quickly") is not the subject.
        while (end > clauseStart && isAdjunct(words[end])) end--
        var start = end
        while (start > clauseStart && !words[start - 1].isFunction) start--
        return headOf(words, start, end) ?: words[end]
    }

    private fun isAdjunct(word: Word): Boolean =
        word.lower in AUXILIARIES || (word.lower.endsWith("ly") && ConveyNounLexicon.lemmatize(word.core) == null)

    /**
     * The head of the first noun phrase after the verb. When a second noun phrase follows it
     * directly ("gave John a book") that one is the thing acted on, and the first is its recipient.
     */
    private fun objectHead(words: List<Word>, verbIndex: Int, clauseEnd: Int): Word? {
        var start = verbIndex + 1
        while (start <= clauseEnd && words[start].isFunction) start++
        // Only function words are left: a pronoun can be the object ("chased him"), a preposition cannot
        // ("looked at"), and then there is no object to act on.
        if (start > clauseEnd) return words.subList(verbIndex + 1, clauseEnd + 1).firstOrNull { it.lower in PRONOUNS && it.lower != "there" && it.lower != "here" }
        var end = start
        while (end < clauseEnd && !words[end + 1].isFunction) end++
        val first = headOf(words, start, end)

        val secondStart = end + 1
        if (end == start && secondStart < clauseEnd && words[secondStart].lower in DETERMINERS) {
            var secondEnd = secondStart + 1
            while (secondEnd < clauseEnd && !words[secondEnd + 1].isFunction) secondEnd++
            if (!words[secondStart + 1].isFunction) return headOf(words, secondStart + 1, secondEnd)
        }
        return first
    }

    /** The last noun-like word of `words[start..end]`, else the last word of the run. */
    private fun headOf(words: List<Word>, start: Int, end: Int): Word? {
        if (start > end) return null
        for (i in end downTo start) {
            if (ConveyNounLexicon.lemmatize(words[i].core) != null) return words[i]
        }
        return words[end]
    }
}
