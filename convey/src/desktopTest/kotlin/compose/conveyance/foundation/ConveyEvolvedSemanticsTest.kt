package compose.conveyance.foundation

import androidx.compose.material3.Text
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The evolved elements' new semantics, under headless desktop semantics only (not a real screen
 * reader). Blocked states are used because they settle; a Yielding state would loop forever.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConveyEvolvedSemanticsTest {

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)
    private fun hasState(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    @Test
    fun aBlockedChipRefusesInsteadOfActingAndSaysWhy() = runComposeUiTest {
        var clicks = 0
        var refusals = 0
        setContent {
            ConveyChip(
                label = { Text("Pro") },
                onClick = { clicks++ },
                state = ConveyState.Blocked,
                labels = ConveyLabels(blocked = "Pro only"),
                onRefuse = { refusals++ },
                modifier = Modifier.testTag("chip"),
            )
        }
        val chip = onNodeWithTag("chip")
        chip.assert(hasState("Pro only"))
        chip.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(0, clicks)
        assertEquals(1, refusals)
    }

    @Test
    fun aRemovedChipOffersUndoAsAButton() = runComposeUiTest {
        var undone = 0
        setContent {
            ConveyChip(
                label = { Text("Noir") },
                onClick = {},
                onRemove = {},
                state = ConveyState.Residue,
                labels = ConveyLabels(residue = "Undo Noir"),
                onUndo = { undone++ },
                modifier = Modifier.testTag("chip"),
            )
        }
        val chip = onNodeWithTag("chip")
        chip.assert(hasRole(Role.Button))
        chip.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, undone)
    }

    @Test
    fun aSwitchIsASwitchWhoseStateFollowsChecked() = runComposeUiTest {
        var checked = false
        setContent {
            ConveySwitch(
                checked = checked,
                onCheckedChange = { checked = it },
                contentDescription = "Share location",
                modifier = Modifier.testTag("switch"),
            )
        }
        val node = onNodeWithTag("switch")
        node.assert(hasRole(Role.Switch))
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off))
        node.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(true, checked)
    }

    @Test
    fun aBlockedSwitchRefusesAndPublishesTheReason() = runComposeUiTest {
        var changes = 0
        var refusals = 0
        setContent {
            ConveySwitch(
                checked = false,
                onCheckedChange = { changes++ },
                state = ConveyState.Blocked,
                labels = ConveyLabels(rest = "Off", blocked = "Owners only"),
                onRefuse = { refusals++ },
                modifier = Modifier.testTag("switch"),
            )
        }
        val node = onNodeWithTag("switch")
        node.assert(hasState("Owners only"))
        node.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(0, changes)
        assertEquals(1, refusals)
    }

    @Test
    fun aLockedSegmentRefusesAndAnUnlockedOneSelects() = runComposeUiTest {
        val selections = mutableListOf<String>()
        val refusals = mutableListOf<String>()
        setContent {
            ConveySegmentedControl(
                options = listOf("Day", "Week", "Year"),
                selected = "Week",
                onSelect = { selections += it },
                labels = ConveyLabels(blocked = "Year needs Pro"),
                isLocked = { it == "Year" },
                onRefuse = { refusals += it },
            ) { option, _ -> Text(option) }
        }
        val radios = onAllNodes(hasRole(Role.RadioButton))
        radios[2].assert(hasState("Year needs Pro"))
        radios[2].performSemanticsAction(SemanticsActions.OnClick)
        radios[0].performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("Day"), selections)
        assertEquals(listOf("Year"), refusals)
    }

    @Test
    fun aBadgeWithALabelAnnouncesItsCount() = runComposeUiTest {
        setContent {
            ConveyBadge(count = 3, labels = ConveyLabels(rest = "unread")) {
                Text("anchor")
            }
        }
        onNode(
            SemanticsMatcher("announces 3 unread") {
                it.config.getOrNull(SemanticsProperties.ContentDescription) == listOf("3 unread")
            },
        ).assertExists()
    }
}
