package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyTabsTest {

    private val tabs = listOf(
        ConveyTabItem("Sketches"),
        ConveyTabItem("Walls", badge = "4"),
        ConveyTabItem("Archive", blockedReason = "Needs a Pro studio to open"),
    )

    @Test
    fun aTabIsBlockedExactlyWhenItHasAReason() {
        assertEquals(listOf(false, false, true), tabs.map { it.blocked })
    }

    @Test
    fun pressingAnAvailableUnselectedTabSelectsIt() {
        assertEquals(TabPress.Select(1), tabPress(tabs, index = 1, selectedIndex = 0))
    }

    @Test
    fun pressingTheSelectedTabDoesNothing() {
        assertEquals(TabPress.Ignore, tabPress(tabs, index = 0, selectedIndex = 0))
    }

    @Test
    fun pressingABlockedTabRefusesAndNeverSelects() {
        assertEquals(TabPress.Refuse(2), tabPress(tabs, index = 2, selectedIndex = 0))
    }

    @Test
    fun pressingOutOfRangeDoesNothing() {
        assertEquals(TabPress.Ignore, tabPress(tabs, index = 3, selectedIndex = 0))
        assertEquals(TabPress.Ignore, tabPress(tabs, index = -1, selectedIndex = 0))
    }

    @Test
    fun selectedIndexIsClamped() {
        assertEquals(0, tabsClampSelected(-4, 3))
        assertEquals(2, tabsClampSelected(9, 3))
        assertEquals(1, tabsClampSelected(1, 3))
        assertEquals(0, tabsClampSelected(5, 0))
    }

    @Test
    fun theBlockedTargetIsTheExplicitOneElseTheFirstBlockedOtherTab() {
        assertEquals(2, tabsBlockedTarget(tabs, selectedIndex = 0, blockedIndex = null))
        assertEquals(1, tabsBlockedTarget(tabs, selectedIndex = 0, blockedIndex = 1))
        assertEquals(2, tabsBlockedTarget(tabs, selectedIndex = 0, blockedIndex = 7))
        assertNull(tabsBlockedTarget(tabs.take(2), selectedIndex = 0, blockedIndex = null))
    }

    @Test
    fun theSelectedTabIsNeverItsOwnBlockedTarget() {
        val onlyBlockedIsSelected = listOf(ConveyTabItem("A", blockedReason = "no"), ConveyTabItem("B"))
        assertNull(tabsBlockedTarget(onlyBlockedIsSelected, selectedIndex = 0, blockedIndex = null))
    }

    @Test
    fun leanDirectionPointsFromSelectedToTarget() {
        assertEquals(1, tabsLeanDirection(selected = 0, target = 2))
        assertEquals(-1, tabsLeanDirection(selected = 2, target = 0))
        assertEquals(0, tabsLeanDirection(selected = 1, target = 1))
        assertEquals(0, tabsLeanDirection(selected = 1, target = null))
    }

    @Test
    fun theIndicatorLeansTowardTheTabAndTheViewIsPulledTheSameWayItsContentSlides() {
        assertEquals(12f, tabsIndicatorLeanDp(1))
        assertEquals(-12f, tabsIndicatorLeanDp(-1))
        assertEquals(0f, tabsIndicatorLeanDp(0))
        assertEquals(-14f, tabsPanelLeanDp(1))
        assertEquals(14f, tabsPanelLeanDp(-1))
    }

    @Test
    fun theReasonComesFromTheTargetTabFirstThenTheLabels() {
        val labels = ConveyLabels(blocked = "Not yet", refused = "Still not")
        assertEquals("Needs a Pro studio to open", tabsWhy(tabs, 2, labels, ConveyState.Blocked))
        assertEquals("Needs a Pro studio to open", tabsWhy(tabs, 2, labels, ConveyState.Refused))
        assertEquals("Not yet", tabsWhy(tabs, 1, labels, ConveyState.Blocked))
        assertEquals("Still not", tabsWhy(tabs, 1, labels, ConveyState.Refused))
        assertEquals("Not yet", tabsWhy(tabs, null, ConveyLabels(blocked = "Not yet"), ConveyState.Refused))
    }

    @Test
    fun noReasonIsGivenOutsideBlockedAndRefused() {
        val labels = ConveyLabels(rest = "Tabs", blocked = "Not yet", refused = "Still not")
        ConveyState.entries
            .filter { it != ConveyState.Blocked && it != ConveyState.Refused }
            .forEach { assertNull(tabsWhy(tabs, 2, labels, it), "$it must not carry a reason") }
        assertNull(tabsWhy(tabs.take(2), 1, ConveyLabels(), ConveyState.Blocked))
    }

    @Test
    fun onlyPanelsWithinOnePanelWidthOfTheIndicatorAreComposed() {
        assertEquals(listOf(0), tabsVisiblePanels(0f, 3, null))
        assertEquals(listOf(0, 1), tabsVisiblePanels(0.5f, 3, null))
        assertEquals(listOf(1), tabsVisiblePanels(1f, 3, null))
        assertEquals(listOf(1, 2), tabsVisiblePanels(1.4f, 3, null))
    }

    @Test
    fun aLeanedTowardTargetIsComposedSoItCanPeek() {
        assertEquals(listOf(0, 2), tabsVisiblePanels(0f, 3, peek = 2))
        assertEquals(listOf(0), tabsVisiblePanels(0f, 3, peek = 7))
    }

    @Test
    fun anOvershootPastTheLastPanelStaysInRange() {
        assertTrue(tabsVisiblePanels(2.05f, 3, null).all { it in 0..2 })
    }
}
