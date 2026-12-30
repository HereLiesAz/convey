package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The elements that hold content: what they publish, what a press does, what they leave behind. */
@OptIn(ExperimentalTestApi::class)
class ConveySurfacesDesktopTest {
    private fun state(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
    private val words = ConveyLabels(blocked = "Needs a name", residue = "Removed")

    // ── Disclosure ───────────────────────────────────────────────────────────

    @Test
    fun aDisclosureOpensClosesAndRefusesWhileBlocked() = runComposeUiTest {
        var open by mutableStateOf(false)
        var held by mutableStateOf(ConveyState.Rest)
        var refused = 0
        setContent {
            ConveyDisclosure("Terms", open, { open = !open }, state = held, labels = words, onBlockedPress = { refused++ }) { Text("the small print") }
        }
        val header = onNode(button)
        header.assert(state("collapsed"))
        onNodeWithText("the small print").assertDoesNotExist()
        header.performClick()
        waitForIdle()
        header.assert(state("expanded"))
        onNodeWithText("the small print").assertIsDisplayed()
        header.requestFocus().performKeyInput { keyDown(Key.Enter); keyUp(Key.Enter) }
        waitForIdle()
        onNodeWithText("the small print").assertDoesNotExist()
        held = ConveyState.Blocked
        waitForIdle()
        header.assert(state("Needs a name")).performClick()
        assertEquals(false to 1, open to refused)
    }

    // ── List item ────────────────────────────────────────────────────────────

    @Test
    fun aRowIsPressedRefusedAndTakenBack() = runComposeUiTest {
        var held by mutableStateOf(ConveyState.Rest)
        val did = mutableListOf<String>()
        setContent {
            ConveySystem {
                ConveyListItem(
                    { Text("Wall 3") }, Modifier.testTag("row"), subtitle = { Text("north side") }, state = held, labels = words,
                    onClick = { did += "open" }, onRefuse = { did += "refuse" }, onUndo = { did += "undo" },
                )
            }
        }
        val row = onNodeWithTag("row")
        row.assert(button).performClick()
        row.requestFocus().performKeyInput { keyDown(Key.Enter); keyUp(Key.Enter) }
        held = ConveyState.Selected
        waitForIdle()
        row.assertIsSelected()
        held = ConveyState.Blocked
        waitForIdle()
        row.assert(state("Needs a name")).performClick()
        held = ConveyState.Residue
        waitForIdle()
        onNodeWithText("north side").assertDoesNotExist()
        onNodeWithText("Undo").performClick()
        waitForIdle()
        assertEquals(listOf("open", "open", "refuse", "undo"), did)
    }

    @Test
    fun aRowWithNothingToDoIsNotAButton() = runComposeUiTest {
        setContent { ConveySystem { ConveyListItem({ Text("Wall 3") }, Modifier.testTag("row")) } }
        onNodeWithTag("row").assertHasNoClickAction()
        onNode(button).assertDoesNotExist()
    }

    // ── Avatar ───────────────────────────────────────────────────────────────

    @Test
    fun anAvatarSaysWhoAndWhetherTheyAreThere() = runComposeUiTest {
        var presence by mutableStateOf<ConveyPresence?>(null)
        setContent {
            // A presence can breathe for as long as it lasts, unless the policy says otherwise.
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) { ConveyAvatar("Ada Lovelace", Modifier.testTag("face"), presence = presence) }
        }
        onNodeWithText("AL").assertIsDisplayed()
        for (next in ConveyPresence.entries) {
            presence = next
            waitForIdle()
            val said = onNodeWithTag("face").fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
            assertTrue("Ada Lovelace" in said && defaultConveyPresenceLabel(next) in said, said)
        }
    }

    // ── Card ─────────────────────────────────────────────────────────────────

    @Test
    fun aCardIsPressedRefusedAndTakenBack() = runComposeUiTest {
        var held by mutableStateOf(ConveyState.Rest)
        val did = mutableListOf<String>()
        setContent {
            ConveySystem {
                ConveyCard(
                    Modifier.testTag("card"), state = held, labels = words,
                    onClick = { did += "open" }, onRefuse = { did += "refuse" }, onUndo = { did += "undo" },
                ) { Text("Mural") }
            }
        }
        val card = onNodeWithTag("card")
        card.assert(button).performClick()
        held = ConveyState.Blocked
        waitForIdle()
        card.assert(state("Needs a name")).performClick()
        held = ConveyState.Residue
        waitForIdle()
        onNodeWithText("Mural").assertDoesNotExist()
        onNodeWithText("Undo").performClick()
        waitForIdle()
        assertEquals(listOf("open", "refuse", "undo"), did)
    }

    // ── Top bar ──────────────────────────────────────────────────────────────

    @Test
    fun aTopBarKeepsItsEndsAtTheEndsAndItsActionsLive() = runComposeUiTest {
        var searched = 0
        setContent {
            ConveySystem {
                Column(Modifier.width(400.dp)) {
                    ConveyTopBar(
                        title = { Text("A title long enough to want the whole width of the bar and then some") },
                        leading = { Text("menu", Modifier.testTag("menu")) },
                        actions = { ConveyChip({ Text("Search") }, onClick = { searched++ }, modifier = Modifier.testTag("search")) },
                    )
                }
            }
        }
        onNodeWithTag("search").performClick()
        assertEquals(1, searched)
        val menu = onNodeWithTag("menu").getUnclippedBoundsInRoot()
        val search = onNodeWithTag("search").getUnclippedBoundsInRoot()
        assertTrue(menu.left < 20.dp && search.right <= 400.dp && search.right > 380.dp, "menu ${menu.left}, search ${search.right}")
    }
}
