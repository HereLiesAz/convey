package compose.conveyance

/** One sentence and the triple the chunker must produce for it, or null for "declines". */
internal data class SvoVector(val sentence: String, val subject: String?, val verb: String?, val obj: String?)

/**
 * The chunker's expected behaviour as data. `commonTest/resources/svo-vectors.json` holds the same
 * list for other implementations of the chunker; the desktop test keeps the two equal.
 */
internal val SVO_VECTORS: List<SvoVector> = listOf(
    SvoVector("The cheetah hunts the gazelle", "cheetah", "hunts", "gazelle"),
    SvoVector("The quick cheetah pursues the quick gazelle", "cheetah", "pursues", "gazelle"),
    SvoVector("The dog chased the cat", "dog", "chased", "cat"),
    SvoVector("The cat sat on the mat.", "cat", "sat", "mat"),
    SvoVector("The quick brown fox jumps over the lazy dog.", "fox", "jumps", "dog"),
    SvoVector("The dog carried the stick", "dog", "carried", "stick"),
    SvoVector("He told her the exciting news", "He", "told", "news"),
    SvoVector("I love you", "I", "love", "you"),
    SvoVector("Dogs chase cats", "Dogs", "chase", "cats"),
    SvoVector("The running dog bit the man", "dog", "bit", "man"),
    SvoVector("The scientist calmly considered the data, weighing each possibility before she decided.", "scientist", "considered", "data"),
    SvoVector("The cheetah sprints across the plain, chasing the fleeing gazelle with relentless speed.", "cheetah", "sprints", "plain"),
    SvoVector("She quickly ran home", "She", "ran", "home"),
    SvoVector("Maria gave John a book", "Maria", "gave", "book"),
    SvoVector("The dog chased the cat quickly.", "dog", "chased", "cat"),
    SvoVector("A rock broke the window", "rock", "broke", "window"),
    SvoVector("The cheetah gazelle", null, null, null),
    SvoVector("cheetah hunts", null, null, null),
    SvoVector("cheetah", null, null, null),
    SvoVector("", null, null, null),
    SvoVector("Birds fly south in winter", null, null, null),
    SvoVector("Speed and grace are not opposites; they are the same motion, seen from two directions.", null, null, null),
)
