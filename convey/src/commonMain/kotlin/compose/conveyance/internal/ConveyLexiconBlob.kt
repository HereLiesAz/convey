package compose.conveyance.internal

/**
 * Streams the newline-delimited records of a chunked data blob without ever joining the chunks.
 *
 * [ConveyNounData] is about 10 million characters; joining it first (as the loaders once did)
 * left a second full copy of it live next to the constant-pool originals for the lifetime of the
 * process. A chunk boundary can fall in the middle of a record, so the unfinished tail of one
 * chunk is carried into the next.
 */
internal inline fun forEachBlobLine(chunks: Array<String>, action: (String) -> Unit) {
    val carry = StringBuilder()
    for (chunk in chunks) {
        var start = 0
        while (true) {
            val newline = chunk.indexOf('\n', start)
            if (newline < 0) {
                carry.appendRange(chunk, start, chunk.length)
                break
            }
            if (carry.isEmpty()) {
                action(chunk.substring(start, newline))
            } else {
                carry.appendRange(chunk, start, newline)
                action(carry.toString())
                carry.clear()
            }
            start = newline + 1
        }
    }
    if (carry.isNotEmpty()) action(carry.toString())
}

/**
 * The shared token normalisation of every lexicon lookup: edge punctuation and digits are dropped
 * ("ran." and "said," and the quoted "said" all mean their bare word), a trailing possessive is
 * dropped, and the result is lower-cased. Inner punctuation survives, because WordNet lemmas
 * carry it ("vice-chairman", "venae_cavae").
 *
 * This is the same edge trim `parseSvoHeuristic` applies when it tokenises a sentence, so a word
 * means the same thing to the chunker and to the classifiers.
 */
internal fun normalizeLexiconToken(word: String): String {
    var core = word.trim { !it.isLetter() }
    if (core.endsWith("'s") || core.endsWith("’s")) core = core.dropLast(2)
    return core.lowercase()
}
