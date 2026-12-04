package compose.conveyance.foundation

import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** ConveyUnderstudy's rules without a screen: the growth, the reading and the phases. */
class ConveyUnderstudyTest {

    private fun state(dismissed: MutableList<Boolean> = mutableListOf()) =
        ConveyUnderstudyState(ConveyUnderstudyDefaultWindowMillis) { dismissed += true }.also { it.label = "note" }

    @Test
    fun theExampleGrowsOutOfTheControlThatMakesItems() {
        val g = conveyUnderstudyGrowFrom(Rect(10f, 10f, 50f, 30f), Rect(0f, 100f, 300f, 180f))
        assertEquals(10f, g.translationX)
        assertEquals(-90f, g.translationY)
        assertEquals(40f / 300f, g.scaleX)
        assertEquals(20f / 80f, g.scaleY)
        val flat = conveyUnderstudyGrowFrom(Rect(0f, 0f, 10f, 10f), Rect(0f, 0f, 0f, 0f))
        assertEquals(1f, flat.scaleX)
        assertEquals(1f, flat.scaleY)
    }

    @Test
    fun theLiveRegionReadsTheExampleAndItsSteps() {
        assertEquals(
            "Example note: Groceries. Swipe to archive",
            conveyUnderstudyReading("note", "  Groceries ", listOf("swipe to archive")),
        )
        assertEquals("Example note", conveyUnderstudyReading("note", " ", listOf(" ")))
        assertEquals("Example note: A b. One. Two", conveyUnderstudyReading("note", "A\n b", listOf("one", "", "two")))
    }

    @Test
    fun anEmptyCollectionPerformsOnceAndRests() {
        val s = state()
        assertEquals(ConveyUnderstudyPhase.Waiting, s.phase)
        s.update(0)
        assertEquals(ConveyUnderstudyPhase.Performing, s.phase)
        assertEquals(1, s.performs)
        s.update(0)
        assertEquals(1, s.performs, "it performs once")
        s.finishPerform(1)
        assertEquals(ConveyUnderstudyPhase.Resting, s.phase)
    }

    @Test
    fun aCollectionThatStartsFullNeverShowsTheExample() {
        val dismissed = mutableListOf<Boolean>()
        val s = state(dismissed)
        s.update(3)
        assertEquals(ConveyUnderstudyPhase.Gone, s.phase)
        assertTrue(dismissed.isEmpty(), "nobody saw it leave")
        s.update(0)
        assertEquals(ConveyUnderstudyPhase.Gone, s.phase)
    }

    @Test
    fun theFirstRealItemFoldsItToAGhostAndTheWindowEndsItForGood() {
        val dismissed = mutableListOf<Boolean>()
        val s = state(dismissed)
        s.update(0)
        s.finishPerform(1)
        s.update(1)
        assertEquals(ConveyUnderstudyPhase.Ghost, s.phase)
        assertEquals("Example note removed", s.announcement)
        s.dismiss()
        assertEquals(ConveyUnderstudyPhase.Gone, s.phase)
        assertEquals(listOf(true), dismissed)
        s.update(0)
        assertEquals(ConveyUnderstudyPhase.Gone, s.phase, "it does not return when the list empties again")
    }

    @Test
    fun aRealItemDuringTheLoopFoldsItToo() {
        val s = state()
        s.update(0)
        s.update(2)
        assertEquals(ConveyUnderstudyPhase.Ghost, s.phase)
    }

    @Test
    fun pressingTheGhostBringsTheExampleBackAtRest() {
        val s = state()
        s.update(0)
        s.finishPerform(1)
        s.update(1)
        s.held = true
        s.restore()
        assertEquals(ConveyUnderstudyPhase.Resting, s.phase)
        assertFalse(s.held)
        assertEquals("Example note back", s.announcement)
    }

    @Test
    fun aLaterPerformanceIsNotCutShortByAnEarlierOnesFinish() {
        val s = state()
        s.update(0)
        s.finishPerform(1)
        s.replay()
        assertEquals(ConveyUnderstudyPhase.Performing, s.phase)
        s.finishPerform(1)
        assertEquals(ConveyUnderstudyPhase.Performing, s.phase, "the first run's end does not rest the second")
        s.finishPerform(2)
        assertEquals(ConveyUnderstudyPhase.Resting, s.phase)
    }

    @Test
    fun restoreAndReplayDoNothingOutOfPhase() {
        val s = state()
        s.restore()
        s.replay()
        assertEquals(ConveyUnderstudyPhase.Waiting, s.phase)
        assertEquals(0, s.performs)
    }

    @Test
    fun theGhostIsTheSameStripAsTheWeb() {
        assertEquals(28f, ConveyUnderstudyGhostHeight.value)
        assertEquals(0.55f, ConveyUnderstudyRestAlpha)
        assertEquals(10_000L, ConveyUnderstudyDefaultWindowMillis)
    }
}
