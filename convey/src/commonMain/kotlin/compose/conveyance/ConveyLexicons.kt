package compose.conveyance

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The WordNet/VerbNet data behind [ConveyVerbLexicon] and [ConveyNounLexicon], as one thing to
 * prepare.
 *
 * **Footprint.** The data is compiled into the library (about 12 million characters of string
 * constants) and parsed into hash maps the first time either lexicon is asked a question.
 * Measured on a cold desktop JVM (a few runs, so read these as orders of magnitude): about 0.2 s
 * and 6 MB of heap for the verbs, and 0.4 to 0.5 s and 45 to 50 MB for the nouns. Android and
 * wasm are slower. Nothing is parsed until a lexicon is used, so an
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
