package compose.conveyance

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf

/**
 * Where [conveyPracticeDecay]'s operation counts and "already taught" marks live. One registry
 * serves one [ConveySystem] (see [LocalConveyPracticeRegistry]); it is in-memory and lasts as long
 * as that system does. Whether practice should survive an app restart, so a returning person's
 * first minute back does not reset ceremony to first-time levels, is a product decision this
 * library does not make: [seed] a key's count, and [markTaught] a key, from your own storage.
 */
@Stable
class ConveyPracticeRegistry {
    private val counts = mutableStateMapOf<Any, Int>()
    private val taught = mutableStateMapOf<Any, Boolean>()

    /**
     * Records one genuine operation of the element identified by [key]. Call this from the
     * actual interaction handler (e.g. inside `onClick`), not from composition, since a
     * recomposition is not a person doing the thing.
     */
    fun recordOperation(key: Any) {
        counts[key] = (counts[key] ?: 0) + 1
    }

    /** The number of recorded operations for [key]. Zero for a key that has never operated. */
    fun operationCount(key: Any): Int = counts[key] ?: 0

    /** Sets [key]'s operation count directly, e.g. restored from your own persistence layer. */
    fun seed(key: Any, count: Int) {
        require(count >= 0) { "count must not be negative, was $count" }
        counts[key] = count
    }

    /** Records that the Tell for [key] has been shown in full, so it is never shown again here. */
    fun markTaught(key: Any) {
        taught[key] = true
    }

    /** Whether the Tell for [key] has already been shown in full. */
    fun isTaught(key: Any): Boolean = taught[key] == true
}
