package compose.conveyance.foundation

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ConveyReversalStateTest {

    @Test
    fun destroyMarksAnItemPendingWithoutRemovingItYet() {
        val state = ConveyReversalState(initial = listOf("a", "b", "c"))

        state.destroy("b")

        assertEquals("b", state.pending)
        assertEquals(listOf("a", "b", "c"), state.items)
    }

    @Test
    fun restoreClearsThePendingItemWithoutRemovingIt() {
        val state = ConveyReversalState(initial = listOf("a", "b"))
        state.destroy("a")

        state.restore()

        assertNull(state.pending)
        assertEquals(listOf("a", "b"), state.items)
    }

    @Test
    fun commitRemovesThePendingItemAndClearsPending() {
        val state = ConveyReversalState(initial = listOf("a", "b", "c"))
        state.destroy("b")

        state.commit()

        assertNull(state.pending)
        assertEquals(listOf("a", "c"), state.items)
    }

    @Test
    fun commitWithNothingPendingIsANoOp() {
        val state = ConveyReversalState(initial = listOf("a", "b"))

        state.commit()

        assertNull(state.pending)
        assertEquals(listOf("a", "b"), state.items)
    }

    @Test
    fun destroyingASecondItemCommitsTheFirstPendingOneImmediately() {
        // Only one reversal window is open at a time -- see ConveyReversalState.destroy's doc.
        val state = ConveyReversalState(initial = listOf("a", "b", "c"))
        state.destroy("a")

        state.destroy("b")

        assertEquals("b", state.pending)
        assertEquals(listOf("b", "c"), state.items) // "a" was committed, "b" stays pending
    }

    @Test
    fun anElapsedWindowCommitsOnTheStatesOwnClock() = runTest {
        val committed = mutableListOf<String>()
        val state = ConveyReversalState(
            initial = listOf("a", "b"),
            windowMillis = 1000L,
            scope = backgroundScope,
            onCommit = { committed += it },
        )

        state.destroy("a")
        advanceTimeBy(999L)
        runCurrent()
        assertEquals("a", state.pending)

        advanceTimeBy(2L)
        runCurrent()

        assertNull(state.pending)
        assertEquals(listOf("b"), state.items)
        assertEquals(listOf("a"), committed)
    }

    @Test
    fun destroyUsesItsOwnWindowOverTheDefault() = runTest {
        val state = ConveyReversalState(listOf("a"), windowMillis = 1000L, scope = backgroundScope)

        state.destroy("a", windowMillis = 5000L)
        advanceTimeBy(4000L)
        runCurrent()

        assertEquals("a", state.pending)
    }

    @Test
    fun restoringStopsTheClockSoNothingCommitsLater() = runTest {
        val committed = mutableListOf<String>()
        val state = ConveyReversalState(listOf("a"), 1000L, backgroundScope) { committed += it }
        state.destroy("a")

        state.restore()
        advanceTimeBy(5000L)
        runCurrent()

        assertEquals(listOf("a"), state.items)
        assertTrue(committed.isEmpty())
    }

    @Test
    fun destroyingThePendingItemAgainKeepsItsWindowRunning() = runTest {
        val committed = mutableListOf<String>()
        val state = ConveyReversalState(listOf("a"), 1000L, backgroundScope) { committed += it }
        state.destroy("a")
        advanceTimeBy(600L)

        state.destroy("a")

        // Re-destroying must neither commit the item early nor leave it with no clock.
        assertEquals("a", state.pending)
        assertTrue(committed.isEmpty())
        advanceTimeBy(500L)
        runCurrent()
        assertNull(state.pending)
        assertEquals(listOf("a"), committed)
    }

    @Test
    fun onCommitIsNotCalledForARestoredItemButIsForASupersededOne() {
        val committed = mutableListOf<String>()
        val state = ConveyReversalState(listOf("a", "b")) { committed += it }

        state.destroy("a")
        state.restore()
        state.destroy("a")
        state.destroy("b")

        assertEquals(listOf("a"), committed)
    }

    @Test
    fun aStateWithoutAScopeLeavesTimingToTheComposable() {
        assertFalse(ConveyReversalState(listOf("a")).timesItself)
    }

    @Test
    fun attachGivesAnOpenWindowAClockAndDetachTakesItAway() = runTest {
        val state = ConveyReversalState(listOf("a"), windowMillis = 1000L)
        state.destroy("a")
        assertFalse(state.timesItself)

        state.attach(backgroundScope)
        assertTrue(state.timesItself)
        advanceTimeBy(1001L)
        runCurrent()
        assertNull(state.pending)

        state.detach(backgroundScope)
        assertFalse(state.timesItself)
    }

    private val stringSaver: Saver<String, Any> = Saver(save = { it }, restore = { it as String })

    /** Saver.save needs a SaverScope receiver; this one accepts everything, like a test registry. */
    private val saverScope = object : SaverScope {
        override fun canBeSaved(value: Any): Boolean = true
    }

    @Test
    fun theSaverRoundTripsItemsAndThePendingItem() {
        val saver = conveyReversalStateSaver(stringSaver)
        val original = ConveyReversalState(listOf("a", "b", "c"))
        original.destroy("b")

        val saved = with(saver) { saverScope.save(original) }
        assertNotNull(saved)
        val restored = saver.restore(saved)

        assertNotNull(restored)
        assertEquals(listOf("a", "b", "c"), restored.items)
        assertEquals("b", restored.pending)
    }

    @Test
    fun theSaverDoesNotResurrectACommittedDeletion() {
        val saver = conveyReversalStateSaver(stringSaver)
        val original = ConveyReversalState(listOf("a", "b"))
        original.destroy("a")
        original.commit()

        val restored = saver.restore(with(saver) { saverScope.save(original) }!!)

        assertEquals(listOf("b"), restored!!.items)
        assertNull(restored.pending)
    }
}
