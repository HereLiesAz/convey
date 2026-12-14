package compose.conveyance.foundation

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConveyMenuDesktopTest {

    private val tree = listOf(
        ConveyMenuItem("Open", icon = { Text("o", modifier = Modifier.testTag("icon-open")) }),
        ConveyMenuItem("More", children = listOf(ConveyMenuItem("Alpha"), ConveyMenuItem("Beta"))),
        ConveyMenuItem(
            "Share",
            nested = ConveyMenuNested.Drill,
            children = listOf(
                ConveyMenuItem("Link"),
                ConveyMenuItem("Deep", nested = ConveyMenuNested.Drill, children = listOf(ConveyMenuItem("Leaf"))),
            ),
        ),
    )

    private fun androidx.compose.ui.test.ComposeUiTest.menu(
        unfold: ConveyMenuUnfold? = null,
        iconOnly: Boolean = false,
        chosen: MutableList<String> = mutableListOf(),
        policy: ConveyMotionPolicy = ConveyMotionPolicy.Rest,
    ) = setContent {
        ConveySystem(motionPolicy = policy) {
            var open by remember { mutableStateOf(true) }
            ConveyMenu(
                label = "Actions",
                items = tree,
                expanded = open,
                onExpandedChange = { open = it },
                onItemClick = { chosen += it.label; open = false },
                unfold = unfold,
                icon = if (iconOnly) ({ Text("i") }) else null,
                iconOnly = iconOnly,
            )
        }
    }

    @Test
    fun anExpandableParentUnfoldsItsChildrenInlineAndReportsExpanded() = runComposeUiTest {
        menu()
        waitForIdle()
        onNodeWithText("Alpha").assertDoesNotExist()
        val parent = onNodeWithText("More")
        assertEquals("collapsed", parent.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        parent.performClick()
        waitForIdle()
        onNodeWithText("Alpha").assertIsDisplayed()
        assertEquals("expanded", onNodeWithText("More").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        // Indented beneath the parent.
        assertTrue(onNodeWithText("Alpha").getBoundsInRoot().left > onNodeWithText("More").getBoundsInRoot().left)
        onNodeWithText("More").performClick()
        waitForIdle()
        onNodeWithText("Alpha").assertDoesNotExist()
    }

    @Test
    fun drillingReplacesTheListAndTheBackRowReturnsOneLevel() = runComposeUiTest {
        menu()
        waitForIdle()
        onNodeWithText("Share").performClick()
        waitForIdle()
        onNodeWithText("Link").assertIsDisplayed()
        onNodeWithText("Open").assertDoesNotExist()
        onNodeWithText("Back").assertIsDisplayed()
        onNodeWithText("Deep").performClick()
        waitForIdle()
        onNodeWithText("Leaf").assertIsDisplayed()
        onNodeWithText("Link").assertDoesNotExist()
        onNodeWithText("Back").performClick()
        waitForIdle()
        onNodeWithText("Link").assertIsDisplayed()
        onNodeWithText("Back").performClick()
        waitForIdle()
        onNodeWithText("Open").assertIsDisplayed()
        onNodeWithText("Back").assertDoesNotExist()
    }

    @Test
    fun choosingALeafCallsBackAndTheCallerClosesTheMenu() = runComposeUiTest {
        val chosen = mutableListOf<String>()
        menu(chosen = chosen)
        waitForIdle()
        onNodeWithText("Share").performClick()
        waitForIdle()
        onNodeWithText("Link").performClick()
        waitForIdle()
        assertEquals(listOf("Link"), chosen)
        onNodeWithText("Link").assertDoesNotExist()
    }

    @Test
    fun aParentIsNotChosenItOnlyOpens() = runComposeUiTest {
        val chosen = mutableListOf<String>()
        menu(chosen = chosen)
        waitForIdle()
        onNodeWithText("More").performClick()
        waitForIdle()
        assertTrue(chosen.isEmpty())
    }

    @Test
    fun aRailShowsTheIconsStackedWithAFloatingLabelBesideEach() = runComposeUiTest {
        menu(unfold = ConveyMenuUnfold.Down)
        waitForIdle()
        val open = onNodeWithText("Open").getBoundsInRoot()
        val more = onNodeWithText("More").getBoundsInRoot()
        val share = onNodeWithText("Share").getBoundsInRoot()
        // One column: a row each, stacked top to bottom, item 0 nearest the trigger.
        assertTrue(open.top < more.top && more.top < share.top)
        assertEquals(open.left, more.left)
        // The label is a pill beside the icon, not under it: the row is wider than it is tall.
        onNodeWithTag("icon-open", useUnmergedTree = true).assertIsDisplayed()
        val icon = onNodeWithTag("icon-open", useUnmergedTree = true).getBoundsInRoot()
        assertTrue(icon.right <= onNodeWithText("Open").getBoundsInRoot().right)
        onAllNodesWithText("Alpha").assertCountEquals(0)
    }

    @Test
    fun railUnfoldsUpOrDownFromTheTrigger() = runComposeUiTest {
        menu(unfold = ConveyMenuUnfold.Up)
        waitForIdle()
        val upOpen = onNodeWithText("Open").getBoundsInRoot()
        val upShare = onNodeWithText("Share").getBoundsInRoot()
        // Up: item 0 is nearest the trigger, so it is the lowest.
        assertTrue(upOpen.top > upShare.top)
    }

    @Test
    fun railNestingWorksAndTheBackRowIsAnIconWithAFloatingLabel() = runComposeUiTest {
        menu(unfold = ConveyMenuUnfold.Down)
        waitForIdle()
        onNodeWithText("More").performClick()
        waitForIdle()
        assertTrue(onNodeWithText("Alpha").getBoundsInRoot().left > onNodeWithText("More").getBoundsInRoot().left)
        onNodeWithText("Share").performClick()
        waitForIdle()
        val back = onNodeWithText("Back")
        back.assertIsDisplayed()
        assertTrue(back.getBoundsInRoot().top < onNodeWithText("Link").getBoundsInRoot().top)
        back.performClick()
        waitForIdle()
        onNodeWithText("Open").assertIsDisplayed()
    }

    @Test
    fun anIconOnlyTriggerIsLabelledForAccessibility() = runComposeUiTest {
        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                ConveyMenu(
                    label = "Actions",
                    items = tree,
                    expanded = false,
                    onExpandedChange = {},
                    onItemClick = {},
                    icon = { Text("i") },
                    iconOnly = true,
                )
            }
        }
        waitForIdle()
        onNodeWithContentDescription("Actions").assertIsDisplayed()
        onNodeWithText("Actions").assertDoesNotExist()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.collapseKeepsChildrenWhileFolding(unfold: ConveyMenuUnfold?) {
        mainClock.autoAdvance = false
        menu(unfold = unfold, policy = ConveyMotionPolicy.Full)
        mainClock.advanceTimeBy(3_000)
        onNodeWithText("More").performClick()
        mainClock.advanceTimeBy(3_000)
        onNodeWithText("Alpha").assertIsDisplayed()
        onNodeWithText("More").performClick()
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(40)
        // Collapsed is reported at once; the children are still drawn but not reachable.
        assertEquals("collapsed", onNodeWithText("More").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription))
        onNodeWithText("Alpha", useUnmergedTree = true).assertExists()
        onNodeWithText("Alpha").assertDoesNotExist()
        mainClock.advanceTimeBy(3_000)
        onNodeWithText("Alpha", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithText("Beta", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun collapsingFoldsTheChildrenAwayInTheList() = runComposeUiTest { collapseKeepsChildrenWhileFolding(null) }

    @Test
    fun collapsingFoldsTheChildrenAwayInTheRailDown() = runComposeUiTest {
        collapseKeepsChildrenWhileFolding(ConveyMenuUnfold.Down)
    }

    @Test
    fun collapsingFoldsTheChildrenAwayInTheRailUp() = runComposeUiTest { collapseKeepsChildrenWhileFolding(ConveyMenuUnfold.Up) }

    @Test
    fun underReducedMotionCollapsingRemovesTheChildrenAtOnce() = runComposeUiTest {
        mainClock.autoAdvance = false
        menu(policy = ConveyMotionPolicy.Rest)
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("More").performClick()
        mainClock.advanceTimeBy(1_000)
        onNodeWithText("Alpha").assertIsDisplayed()
        onNodeWithText("More").performClick()
        mainClock.advanceTimeByFrame()
        onNodeWithText("Alpha", useUnmergedTree = true).assertDoesNotExist()
    }
}
