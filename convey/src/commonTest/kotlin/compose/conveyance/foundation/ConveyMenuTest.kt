package compose.conveyance.foundation

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyDensity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyMenuTest {

    private fun item(state: ConveyState, labels: ConveyLabels = ConveyLabels()) =
        ConveyMenuItem("Delete", state, labels)

    @Test
    fun theMenuOpensOnlyFromATriggerThatAcceptsTheAct() {
        listOf(ConveyState.Rest, ConveyState.Focused, ConveyState.Selected, ConveyState.Pressed).forEach {
            assertTrue(conveyMenuCanOpen(it), "$it")
        }
        listOf(ConveyState.Blocked, ConveyState.Yielding, ConveyState.Refused, ConveyState.Settled, ConveyState.Residue)
            .forEach { assertFalse(conveyMenuCanOpen(it), "$it") }
    }

    @Test
    fun theTriggerRefusesWhenBlocked() {
        assertEquals(ConveyMenuTriggerAction.Toggle, conveyMenuTriggerAction(ConveyState.Rest))
        assertEquals(ConveyMenuTriggerAction.Refuse, conveyMenuTriggerAction(ConveyState.Blocked))
        assertEquals(ConveyMenuTriggerAction.None, conveyMenuTriggerAction(ConveyState.Yielding))
    }

    @Test
    fun aPressRightAfterAnOutsideDismissalDoesNotReopenTheMenu() {
        assertTrue(conveyMenuShouldToggle(null))
        assertFalse(conveyMenuShouldToggle(0L))
        assertFalse(conveyMenuShouldToggle(399L))
        assertTrue(conveyMenuShouldToggle(400L))
        assertTrue(conveyMenuShouldToggle(5_000L))
    }

    @Test
    fun anItemIsChosenWhenItAcceptsTheActAndRefusesWhenBlocked() {
        assertEquals(ConveyMenuItemAction.Choose, conveyMenuItemAction(ConveyState.Rest))
        assertEquals(ConveyMenuItemAction.Refuse, conveyMenuItemAction(ConveyState.Blocked))
        // Already chosen, refused or working: pressing again does nothing.
        listOf(ConveyState.Settled, ConveyState.Refused, ConveyState.Yielding).forEach {
            assertEquals(ConveyMenuItemAction.None, conveyMenuItemAction(it), "$it")
        }
    }

    @Test
    fun aBlockedItemShowsItsReasonInsteadOfGreyingOut() {
        val blocked = item(ConveyState.Blocked, ConveyLabels(blocked = "Needs Pro"))
        assertEquals("Needs Pro", conveyMenuItemReason(blocked))
        assertEquals("Needs Pro", conveyMenuItemStateDescription(blocked))
        assertEquals(ConveyMenuGlyph.Lock, conveyMenuItemGlyph(ConveyState.Blocked))
    }

    @Test
    fun aRefusedItemKeepsTheReasonAndPrefersItsOwnRefusalLabel() {
        val refused = item(ConveyState.Refused, ConveyLabels(blocked = "Needs Pro"))
        assertEquals("Needs Pro", conveyMenuItemReason(refused))
        val own = item(ConveyState.Refused, ConveyLabels(blocked = "Needs Pro", refused = "Upgrade first"))
        assertEquals("Upgrade first", conveyMenuItemReason(own))
        assertEquals("Upgrade first", conveyMenuItemStateDescription(own))
    }

    @Test
    fun blockedWithNoReasonStillSaysSomethingToSemantics() {
        val bare = item(ConveyState.Blocked)
        assertNull(conveyMenuItemReason(bare))
        assertEquals("unavailable", conveyMenuItemStateDescription(bare))
    }

    @Test
    fun aRestingItemAddsNothingToItsLabel() {
        val rest = item(ConveyState.Rest, ConveyLabels(blocked = "Needs Pro"))
        assertNull(conveyMenuItemReason(rest))
        assertNull(conveyMenuItemStateDescription(rest))
        assertEquals(ConveyMenuGlyph.None, conveyMenuItemGlyph(ConveyState.Rest))
    }

    @Test
    fun aChosenItemSaysDoneAndShowsACheck() {
        assertEquals("done", conveyMenuItemStateDescription(item(ConveyState.Settled)))
        assertEquals("chosen", conveyMenuItemStateDescription(item(ConveyState.Settled, ConveyLabels(settled = "chosen"))))
        assertEquals(ConveyMenuGlyph.Check, conveyMenuItemGlyph(ConveyState.Settled))
    }

    @Test
    fun triggerDescriptionSaysOpenOrClosedOrWhy() {
        val labels = ConveyLabels(blocked = "Needs Pro")
        assertEquals("expanded", conveyMenuTriggerDescription(true, ConveyState.Rest, labels))
        assertEquals("collapsed", conveyMenuTriggerDescription(false, ConveyState.Rest, labels))
        assertEquals("Needs Pro", conveyMenuTriggerDescription(false, ConveyState.Blocked, labels))
        assertEquals("working", conveyMenuTriggerDescription(false, ConveyState.Yielding, labels))
    }

    @Test
    fun controlsNeverDrawBelowTheTouchFloor() {
        ConveyDensity.entries.forEach { assertTrue(conveyMenuControlHeight(it) >= 48.dp, "$it") }
        assertEquals(52.dp, conveyMenuControlHeight(ConveyDensity.Comfortable))
        assertEquals(64.dp, conveyMenuControlHeight(ConveyDensity.Spacious))
    }

    @Test
    fun itemsRiseFromFurtherBackTheFurtherTheyAre() {
        assertEquals(14f, conveyMenuRiseDp(0, 0f))
        assertEquals(28f, conveyMenuRiseDp(1, 0f))
        assertEquals(42f, conveyMenuRiseDp(2, 0f))
        assertEquals(0f, conveyMenuRiseDp(2, 1f))
        // Overshoot carries the item a little past its place.
        assertTrue(conveyMenuRiseDp(0, 1.1f) < 0f)
    }

    private val window = IntSize(400, 800)
    private val anchor = IntRect(left = 100, top = 600, right = 250, bottom = 652) // 150 x 52
    private val popup = IntSize(190, 200)

    @Test
    fun theMenuRisesAboveItsTriggerCentred() {
        val at = conveyMenuPopupOffset(anchor, window, popup, ConveyMenuDirection.Up, gap = 8)
        assertEquals(IntOffset(100 + (150 - 190) / 2, 600 - 8 - 200), at)
    }

    @Test
    fun theMenuFallsBelowItsTriggerWhenAskedTo() {
        // 652 (anchor bottom) + 8 (gap) = 660 leaves room for a 100 px popup in an 800 px window.
        val at = conveyMenuPopupOffset(anchor, window, IntSize(190, 100), ConveyMenuDirection.Down, gap = 8)
        assertEquals(IntOffset(80, 660), at)
    }

    @Test
    fun theMenuStaysInsideTheWindow() {
        val top = conveyMenuPopupOffset(IntRect(0, 50, 150, 102), window, popup, ConveyMenuDirection.Up, gap = 8)
        assertEquals(IntOffset(0, 0), top)
        val bottom = conveyMenuPopupOffset(IntRect(300, 760, 400, 800), window, popup, ConveyMenuDirection.Down, gap = 8)
        assertEquals(IntOffset(210, 600), bottom)
    }

    @Test
    fun aMenuWiderThanTheWindowIsPinnedToTheLeftEdge() {
        val at = conveyMenuPopupOffset(anchor, IntSize(100, 800), IntSize(190, 100), ConveyMenuDirection.Up, gap = 0)
        assertEquals(0, at.x)
    }
}
