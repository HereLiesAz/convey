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

class ConveyMenuNestingTest {

    private val deep = ConveyMenuItem("Deep")
    private val inner = ConveyMenuItem("Inner", children = listOf(deep), nested = ConveyMenuNested.Drill)
    private val share = ConveyMenuItem("Share", children = listOf(ConveyMenuItem("Link"), inner), nested = ConveyMenuNested.Drill)
    private val more = ConveyMenuItem("More", children = listOf(ConveyMenuItem("A"), ConveyMenuItem("B")))
    private val items = listOf(ConveyMenuItem("Open"), more, share)

    private fun labels(rows: List<ConveyMenuRow>) = rows.map { it.item.label }

    @Test
    fun aMenuWithoutNestingListsItsItemsAsBefore() {
        val plain = listOf(ConveyMenuItem("One"), ConveyMenuItem("Two"), ConveyMenuItem("Three"))
        assertEquals(listOf("One", "Two", "Three"), labels(conveyMenuRows(plain, emptyList(), emptySet(), ConveyMenuDirection.Down)))
        // Item 0 is nearest the trigger, so going up it is drawn last.
        assertEquals(listOf("Three", "Two", "One"), labels(conveyMenuRows(plain, emptyList(), emptySet(), ConveyMenuDirection.Up)))
        assertTrue(conveyMenuRows(plain, emptyList(), emptySet(), ConveyMenuDirection.Down).all { it.expanded == null && it.depth == 0 })
    }

    @Test
    fun expandingAParentShowsItsChildrenBeneathItIndented() {
        val id = listOf<Any>("More")
        val closed = conveyMenuRows(items, emptyList(), emptySet(), ConveyMenuDirection.Down)
        assertEquals(false, closed.first { it.item.label == "More" }.expanded)
        val open = conveyMenuRows(items, emptyList(), setOf(id), ConveyMenuDirection.Down)
        assertEquals(listOf("Open", "More", "A", "B", "Share"), labels(open))
        assertEquals(listOf(0, 0, 1, 1, 0), open.map { it.depth })
        assertEquals(true, open[1].expanded)
        assertEquals(setOf(id), conveyMenuToggled(emptySet(), id))
        assertEquals(emptySet(), conveyMenuToggled(setOf(id), id))
    }

    @Test
    fun goingUpTheChildrenStayBeneathTheirParentOnScreen() {
        val open = conveyMenuRows(items, emptyList(), setOf(listOf<Any>("More")), ConveyMenuDirection.Up)
        // Visual order, top to bottom: Share, More, then More's children, then Open nearest the trigger.
        assertEquals(listOf("Share", "More", "B", "A", "Open"), labels(open))
    }

    @Test
    fun drillingFoldsToTheSubmenuWithABackRowAtTheTop() {
        val top = conveyMenuRows(items, emptyList(), emptySet(), ConveyMenuDirection.Down)
        assertTrue(top.none { it.back })
        val shareRow = top.first { it.item.label == "Share" }
        assertEquals(ConveyMenuChevron.Drill, shareRow.chevron)
        val level1 = conveyMenuRows(items, listOf(shareRow.chain), emptySet(), ConveyMenuDirection.Down, "Back")
        assertEquals(listOf("Back", "Link", "Inner"), labels(level1))
        assertTrue(level1.first().back)
        // Going up, the back row is still first (top) on screen.
        assertEquals(listOf("Back", "Inner", "Link"), labels(conveyMenuRows(items, listOf(shareRow.chain), emptySet(), ConveyMenuDirection.Up)))
    }

    @Test
    fun drillsNestToAnyDepthAndBackGoesUpOneLevelAtATime() {
        val stack1 = listOf(listOf<Any>("Share"))
        val stack2 = stack1 + listOf(listOf<Any>("Inner"))
        assertEquals(listOf("Back", "Deep"), labels(conveyMenuRows(items, stack2, emptySet(), ConveyMenuDirection.Down)))
        assertEquals(stack1, conveyMenuBack(stack2))
        assertEquals(emptyList(), conveyMenuBack(stack1))
        assertEquals(emptyList(), conveyMenuBack(emptyList()))
    }

    @Test
    fun aDrillThroughAnExpandedParentStillGoesBackOneDrill() {
        val nested = ConveyMenuItem("Tools", children = listOf(ConveyMenuItem("Sub", children = listOf(ConveyMenuItem("Leaf")), nested = ConveyMenuNested.Drill)))
        val stack = listOf(listOf<Any>("Tools", "Sub"))
        val rows = conveyMenuRows(listOf(nested), stack, emptySet(), ConveyMenuDirection.Down)
        assertEquals(listOf("Back", "Leaf"), labels(rows))
        // One back leaves the drill altogether, not a half level inside "Tools".
        assertEquals(emptyList(), conveyMenuBack(stack))
    }

    @Test
    fun aStaleDrillPathFallsBackToTheLevelThatStillExists() {
        val stale = listOf(listOf<Any>("Gone"))
        assertEquals(labels(conveyMenuRows(items, emptyList(), emptySet(), ConveyMenuDirection.Down)), labels(conveyMenuRows(items, stale, emptySet(), ConveyMenuDirection.Down)))
        val half = listOf(listOf<Any>("Share"), listOf<Any>("Gone"))
        assertEquals(listOf("Back", "Link", "Inner"), labels(conveyMenuRows(items, half, emptySet(), ConveyMenuDirection.Down)))
    }

    @Test
    fun pressingAParentExpandsOrDrillsAndAnItemWithoutChildrenChooses() {
        assertEquals(ConveyMenuItemAction.Expand, conveyMenuPressAction(more))
        assertEquals(ConveyMenuItemAction.Drill, conveyMenuPressAction(share))
        assertEquals(ConveyMenuItemAction.Choose, conveyMenuPressAction(ConveyMenuItem("Open")))
        assertEquals(ConveyMenuItemAction.Back, conveyMenuPressAction(ConveyMenuItem("Back"), back = true))
        assertEquals(ConveyMenuItemAction.Refuse, conveyMenuPressAction(more.copy(state = ConveyState.Blocked)))
    }

    @Test
    fun anExpandableParentReportsExpandedOrCollapsed() {
        assertEquals("collapsed", conveyMenuItemStateDescription(more, expanded = false))
        assertEquals("expanded", conveyMenuItemStateDescription(more, expanded = true))
        assertNull(conveyMenuItemStateDescription(more))
        // A state's own words still win.
        assertEquals("done", conveyMenuItemStateDescription(more.copy(state = ConveyState.Settled), expanded = true))
    }

    @Test
    fun theRailCentresItsIconColumnOverTheTriggerAndStaysInTheWindow() {
        val window = IntSize(400, 800)
        val anchor = IntRect(left = 100, top = 600, right = 250, bottom = 652)
        val content = IntSize(200, 100)
        val up = conveyMenuRailPopupOffset(anchor, window, content, ConveyMenuDirection.Up, gap = 8, iconSize = 52)
        assertEquals(IntOffset(100 + (150 - 52) / 2, 600 - 8 - 100), up)
        val down = conveyMenuRailPopupOffset(anchor, window, content, ConveyMenuDirection.Down, gap = 8, iconSize = 52)
        assertEquals(IntOffset(149, 660), down)
        val edge = conveyMenuRailPopupOffset(IntRect(300, 600, 400, 652), window, content, ConveyMenuDirection.Up, gap = 8, iconSize = 52)
        assertEquals(200, edge.x)
    }

    @Test
    fun indentGrowsWithDepthAndChevronsPointTheRightWay() {
        assertEquals(0f, conveyMenuIndentDp(0))
        assertEquals(32f, conveyMenuIndentDp(2))
        assertEquals(90f, conveyMenuChevronAngle(ConveyMenuChevron.Expand, expanded = false))
        assertEquals(270f, conveyMenuChevronAngle(ConveyMenuChevron.Expand, expanded = true))
        assertEquals(0f, conveyMenuChevronAngle(ConveyMenuChevron.Drill, expanded = false))
    }

    @Test
    fun aCollapsedParentIsRetainedUntilItsExitEndsAndReExpandingCancelsIt() {
        val a = listOf<Any>("More")
        assertEquals(setOf(a), conveyMenuRetainedAfter(setOf(a), emptySet(), emptySet()))
        assertEquals(setOf(a), conveyMenuRetainedAfter(emptySet(), emptySet(), setOf(a)))
        assertEquals(emptySet(), conveyMenuRetainedAfter(emptySet(), setOf(a), setOf(a)))
        assertEquals(emptySet(), conveyMenuRetainedAfter(setOf(a), setOf(a), emptySet()))
    }

    @Test
    fun retainedChildrenStayInTheRowsAsLeavingAndTheParentReadsCollapsed() {
        val id = listOf<Any>("More")
        val rows = conveyMenuRows(items, emptyList(), emptySet(), ConveyMenuDirection.Down, retainedIds = setOf(id))
        assertEquals(listOf("Open", "More", "A", "B", "Share"), labels(rows))
        assertEquals(false, rows[1].expanded)
        assertEquals(listOf(false, false, true, true, false), rows.map { it.leaving })
    }

    @Test
    fun descendantsOfACollapsingParentAllLeaveEvenIfTheyAreExpanded() {
        val inner = ConveyMenuItem("Mid", children = listOf(ConveyMenuItem("Leaf")))
        val top = ConveyMenuItem("Top", children = listOf(inner))
        val topId = listOf<Any>("Top")
        val midId = listOf<Any>("Top", "Mid")
        val rows = conveyMenuRows(listOf(top), emptyList(), setOf(midId), ConveyMenuDirection.Down, retainedIds = setOf(topId))
        assertEquals(listOf("Top", "Mid", "Leaf"), labels(rows))
        assertEquals(listOf(false, true, true), rows.map { it.leaving })
        // Going Up the order is mirrored but they still leave.
        val up = conveyMenuRows(listOf(top), emptyList(), setOf(midId), ConveyMenuDirection.Up, retainedIds = setOf(topId))
        assertTrue(up.drop(1).all { it.leaving })
    }
}
