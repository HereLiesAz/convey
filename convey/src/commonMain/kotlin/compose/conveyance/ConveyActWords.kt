package compose.conveyance

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Verb
import compose.conveyance.foundation.ConveyActRegistry

/*
 * The words on an act, held against what the act does. An offer's purpose is what a person is promised;
 * its act is what happens. "Save" on something that sends, or "Show" on something that deletes, is a lie
 * the types cannot see, so this reads the promise with the library's own WordNet data.
 *
 * It is a test tool, like [ConveyJobWitness]: no element calls it, so an app that uses none of the
 * language engine still carries none of its data.
 */

/** Plain verbs for each kind of consequence. A label's verb belongs where it shares a WordNet sense with one of these. */
private val ConsequenceWords: Map<Verb, List<String>> = mapOf(
    Verb.Reveal to listOf("show", "display", "reveal", "view", "visit", "browse", "exit"),
    Verb.Create to listOf("create", "add", "compose", "write", "invent", "build"),
    Verb.Destroy to listOf("destroy", "delete", "remove", "erase", "discard", "trash"),
    Verb.Alter to listOf("alter", "change", "edit", "modify", "rename", "update", "adjust"),
    Verb.Send to listOf("send", "mail", "transmit", "submit", "publish", "post", "ship", "forward", "email"),
)

/** How far down a verb's senses, commonest first, a promise is still what a reader would take it to mean. */
private const val PromisedSenses = 3
private const val ConsequenceSenses = 4

/** A verb with more senses than this ("make" has 49, "go" 30) promises nothing in particular. */
private const val VagueSenses = 20

/**
 * What the words of an offer's [purpose] promise: the kinds of consequence its leading verb shares a
 * WordNet sense with. Looking ([Verb.Enter], [Verb.Return], [Verb.Reveal]) is all [Verb.Reveal].
 *
 * Empty when the words promise nothing it can judge: they do not open with an English verb ("New note"),
 * the verb is too vague ("Make"), or it names no consequence ("Continue"). Labels are imperatives, so only
 * the first word is read; negation, objects and other languages are not understood.
 */
fun conveyPromiseOf(purpose: String): Set<Verb> {
    val head = purpose.trim().substringBefore(' ')
    val senses = ConveyVerbLexicon.senses(head)
    if (senses.isEmpty() || senses.size > VagueSenses) return emptySet()
    val meant = senses.take(PromisedSenses).toSet()
    return ConsequenceWords.filterValues { words ->
        words.any { word -> ConveyVerbLexicon.senses(word).take(ConsequenceSenses).any { it in meant } }
    }.keys
}

/** The promises that are honest on an act of each verb. Null where words are not held against the act. */
private fun honestPromises(verb: Verb): Set<Verb>? = when (verb) {
    // The two a person must not learn afterwards: that it is gone, and that it has left.
    Verb.Destroy -> setOf(Verb.Destroy)
    Verb.Send -> setOf(Verb.Send)
    // "Post a comment" makes one, "Edit a copy" makes one.
    Verb.Create -> setOf(Verb.Create, Verb.Alter, Verb.Send)
    Verb.Reveal, Verb.Enter, Verb.Return -> setOf(Verb.Reveal)
    // "Add to cart", "Remove the tag", "Show the grid", "Submit changes" all alter something.
    else -> null
}

/**
 * Says so when [purpose] promises something other than what [act] does, or null when it does not or
 * cannot be told ([conveyPromiseOf]). A promise is broken only if nothing the words could mean is true.
 */
fun conveyWordsFinding(act: Act, purpose: String): String? {
    val honest = honestPromises(act.verb) ?: return null
    val promised = conveyPromiseOf(purpose)
    if (promised.isEmpty() || promised.any { it in honest }) return null
    return "CONVEY WORDS VIOLATION: \"$purpose\" (${act.id.value}) promises to " +
        promised.joinToString(" or ") { it.name.lowercase() } + ", and the act is a ${act.verb.name.lowercase()}.\n" +
        "Say what it does, or do what it says."
}

/** [conveyWordsFinding] for every act offered on the surface now, in reading order. */
fun ConveyActRegistry.wordsFindings(): List<String> = entries.mapNotNull { conveyWordsFinding(it.act, it.purpose) }

/** Throws [AssertionError] listing [wordsFindings] if any offer's words promise what its act does not do. */
fun ConveyActRegistry.assertWordsMatchActs() {
    val findings = wordsFindings()
    if (findings.isNotEmpty()) throw AssertionError(findings.joinToString("\n\n"))
}
