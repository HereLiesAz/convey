package compose.conveyance

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The WordNet/VerbNet data behind [ConveyVerbLexicon] and [ConveyNounLexicon], as one thing to
 * prepare.
 *
 * **Footprint.** The data is compiled into the library (about 12 million characters of string
 * constants) and parsed into hash maps the first time either lexicon is asked a question: about
 * 40 ms for the verbs and 300 ms for the nouns on a desktop JVM, with roughly 30 MB of parsed
 * maps afterwards. Android and wasm are slower. Nothing is parsed until a lexicon is used, so an
 * app that never renders kinetic text pays only the size of the constants in its binary.
 *
 * **First use.** [ConveySvoScene], [ConveyKineticSentence] and the Body block call [warmUp]
 * themselves and render plain text until it returns, so composition never waits on the parse. An
 * app that wants the data ready before its first kinetic screen calls [warmUp] from a launched
 * coroutine at startup. Calling a lexicon directly before then is still correct, only slower:
 * the call performs the parse itself.
 */
object ConveyLexicons {

    /** True once both lexicons are parsed, so classifying never blocks. */
    val isLoaded: Boolean get() = ConveyVerbLexicon.isLoaded && ConveyNounLexicon.isLoaded

    /**
     * Parses both lexicons on [Dispatchers.Default] and returns when they are ready. Safe to call
     * from several places at once (each lexicon parses exactly once) and cheap after the first
     * call. On single-threaded targets the dispatcher is the calling thread, so the work still
     * happens, just not off it.
     */
    suspend fun warmUp() {
        if (isLoaded) return
        withContext(Dispatchers.Default) {
            ConveyVerbLexicon.warmUp()
            ConveyNounLexicon.warmUp()
        }
    }
}
