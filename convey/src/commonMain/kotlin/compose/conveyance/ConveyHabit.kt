package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/*
 * ConveyHabit — behavioral plasticity that replaces Settings pages and preference toggles.
 *
 * Built on the same observation principle as [ConveyPracticeRegistry]: instead of exiling
 * preferences to a separate Settings screen, an element watches consecutive identical choices.
 * Once the person makes the same choice [threshold] times in a row, the element quietly promotes
 * that choice to its new [effectiveDefault] and sets [justAdapted] so the element can offer a
 * single in-place reversal ([reverseAdaptation]). Reversing restores the previous default and
 * raises the threshold (backoff) so the interface learns from the correction instead of nagging.
 */

/**
 * Tracks repeated choices of type [T] for one element/context and adapts its default in place.
 *
 * @param key stable identity for this habit (e.g. `"newsletter.disposition"`).
 * @param initialDefault the shipped default before the person teaches the interface otherwise.
 * @param initialThreshold how many consecutive identical choices promote a new default (default `3`).
 */
@Stable
class ConveyHabitState<T>(
    val key: Any,
    val initialDefault: T,
    initialThreshold: Int = 3,
) {
    init {
        require(initialThreshold >= 2) { "initialThreshold must be at least 2, was $initialThreshold" }
    }

    var threshold by mutableIntStateOf(initialThreshold)
        private set

    var adaptedDefault by mutableStateOf<T?>(null)
        private set

    var lastCandidate by mutableStateOf<T?>(null)
        private set

    var streak by mutableIntStateOf(0)
        private set

    /** True immediately after an adaptation promoted a new default, until acknowledged or reversed. */
    var justAdapted by mutableStateOf(false)
        private set

    private var previousDefault: T = initialDefault

    /** The default this element should currently present. */
    val effectiveDefault: T
        get() = adaptedDefault ?: initialDefault

    /**
     * Records a genuine choice made by the person. Returns `true` if this choice just promoted
     * [choice] to the new [effectiveDefault].
     */
    fun record(choice: T): Boolean {
        if (choice == effectiveDefault) {
            lastCandidate = null
            streak = 0
            justAdapted = false
            return false
        }
        if (choice == lastCandidate) {
            streak += 1
        } else {
            lastCandidate = choice
            streak = 1
        }
        if (streak >= threshold) {
            previousDefault = effectiveDefault
            adaptedDefault = choice
            lastCandidate = null
            streak = 0
            justAdapted = true
            return true
        }
        return false
    }

    /**
     * Reverses the most recent adaptation in place, restoring [previousDefault] and raising
     * [threshold] by 2 so the interface respects the correction instead of re-adapting immediately.
     */
    fun reverseAdaptation() {
        adaptedDefault = if (previousDefault == initialDefault) null else previousDefault
        justAdapted = false
        lastCandidate = null
        streak = 0
        threshold += 2
    }

    /** Dismisses the [justAdapted] notice while keeping the newly learned default. */
    fun acknowledgeAdaptation() {
        justAdapted = false
    }
}

/** Remembers a [ConveyHabitState] across recompositions. */
@Composable
fun <T> rememberConveyHabitState(
    key: Any,
    initialDefault: T,
    initialThreshold: Int = 3,
): ConveyHabitState<T> = remember(key, initialDefault, initialThreshold) {
    ConveyHabitState(
        key = key,
        initialDefault = initialDefault,
        initialThreshold = initialThreshold,
    )
}
