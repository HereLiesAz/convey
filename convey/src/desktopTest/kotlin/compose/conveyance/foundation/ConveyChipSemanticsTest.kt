package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import compose.conveyance.tokens.ConveySize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
class ConveyChipSemanticsTest {

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun defaultsToACheckboxWhoseOnOffStateFollowsSelected() = runComposeUiTest {
        var selected by mutableStateOf(false)
        setContent {
            ConveyChip(
                label = { Text("Filter") },
                selected = selected,
                onClick = { selected = !selected },
                modifier = Modifier.testTag("chip"),
            )
        }
        val chip = onNodeWithTag("chip")
        chip.assert(hasRole(Role.Checkbox))
        chip.assertHasClickAction()
        chip.assertIsOff()
        selected = true
        waitForIdle()
        chip.assertIsOn()
    }

    @Test
    fun radioButtonRoleConveysSelectedProperty() = runComposeUiTest {
        var selected by mutableStateOf(true)
        setContent {
            ConveyChip(
                label = { Text("Choice") },
                selected = selected,
                onClick = {},
                role = Role.RadioButton,
                modifier = Modifier.testTag("chip"),
            )
        }
        val chip = onNodeWithTag("chip")
        chip.assert(hasRole(Role.RadioButton))
        chip.assertIsSelected()
        selected = false
        waitForIdle()
        chip.assertIsNotSelected()
    }

    @Test
    fun buttonRoleHasNoToggleState() = runComposeUiTest {
        setContent {
            ConveyChip(
                label = { Text("Action") },
                onClick = {},
                role = Role.Button,
                modifier = Modifier.testTag("chip"),
            )
        }
        val chip = onNodeWithTag("chip")
        chip.assert(hasRole(Role.Button))
        chip.assert(SemanticsMatcher("no toggle state") { it.config.getOrNull(SemanticsProperties.ToggleableState) == null })
    }

    @Test
    fun semanticClickActivates() = runComposeUiTest {
        var clicks = 0
        setContent {
            ConveyChip(label = { Text("x") }, onClick = { clicks++ }, modifier = Modifier.testTag("chip"))
        }
        onNodeWithTag("chip").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, clicks)
    }

    @Test
    fun enterAndSpaceActivateAFocusedChip() = runComposeUiTest {
        var clicks = 0
        setContent {
            ConveyChip(label = { Text("x") }, onClick = { clicks++ }, modifier = Modifier.testTag("chip"))
        }
        val chip = onNodeWithTag("chip")
        chip.performSemanticsAction(SemanticsActions.RequestFocus)
        chip.assertIsFocused()
        chip.performKeyInput { pressKey(Key.Enter) }
        assertEquals(1, clicks)
        chip.performKeyInput { pressKey(Key.Spacebar) }
        assertEquals(2, clicks)
    }

    @Test
    fun deleteKeyAndCustomActionRemove() = runComposeUiTest {
        var removed = 0
        setContent {
            ConveyChip(
                label = { Text("tag") },
                onClick = {},
                onRemove = { removed++ },
                removeLabel = "Remove tag",
                modifier = Modifier.testTag("chip"),
            )
        }
        val chip = onNodeWithTag("chip")
        chip.assert(
            SemanticsMatcher("custom remove action") {
                it.config.getOrNull(SemanticsActions.CustomActions)?.map { a -> a.label } == listOf("Remove tag")
            },
        )
        chip.performSemanticsAction(SemanticsActions.RequestFocus)
        chip.performKeyInput { pressKey(Key.Delete) }
        assertEquals(1, removed)
        chip.performKeyInput { pressKey(Key.Backspace) }
        assertEquals(2, removed)
        runOnIdle { chip.fetchSemanticsNode().config[SemanticsActions.CustomActions].single().action() }
        assertEquals(3, removed)
    }

    @Test
    fun interactiveChipMeetsTheMinimumTouchTarget() = runComposeUiTest {
        setContent {
            ConveyChip(label = { Text("x") }, onClick = {}, modifier = Modifier.testTag("chip"))
        }
        onNodeWithTag("chip")
            .assertHeightIsAtLeast(ConveySize.Component.MinTouchTarget)
            .assertWidthIsAtLeast(ConveySize.Component.MinTouchTarget)
    }

    @Test
    fun decorativeChipPublishesNoRoleAndIsNotFocusable() = runComposeUiTest {
        setContent {
            Column {
                ConveyChip(label = { Text("static") }, modifier = Modifier.testTag("chip"))
            }
        }
        val chip = onNodeWithTag("chip", useUnmergedTree = true)
        chip.assert(SemanticsMatcher("no role") { it.config.getOrNull(SemanticsProperties.Role) == null })
        assertFalse(chip.fetchSemanticsNode().config.contains(SemanticsProperties.Focused))
    }
}
