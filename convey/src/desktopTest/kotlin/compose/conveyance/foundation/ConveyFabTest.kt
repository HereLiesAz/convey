package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ConveyFabTest {

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    @Test
    fun collapsedFabComposesAndHidesItsActions() = runComposeUiTest {
        // The collapsed icon used to sit in a graphicsLayer helper that called itself: composing
        // a collapsed FAB overflowed the stack.
        setContent {
            ConveyFab(
                expanded = false,
                onToggle = {},
                modifier = Modifier.testTag("fab"),
                collapsedIcon = { Box(Modifier.size(24.dp)) },
                actions = listOf(ConveyFabAction("New note", onClick = {})),
            )
        }

        onNodeWithTag("fab").assertExists()
        onNodeWithText("New note").assertDoesNotExist()
    }

    @Test
    fun expandedFabShowsEachLabelAsAButtonThatActsAndCloses() = runComposeUiTest {
        var expanded by mutableStateOf(false)
        var notes = 0
        var folders = 0
        setContent {
            ConveyFab(
                expanded = expanded,
                onToggle = { expanded = !expanded },
                modifier = Modifier.testTag("fab"),
                collapsedIcon = { Box(Modifier.size(24.dp)) },
                actions = listOf(
                    ConveyFabAction("New note", onClick = { notes++ }),
                    ConveyFabAction("New folder", onClick = { folders++ }),
                ),
            )
        }

        onNodeWithTag("fab").performClick()
        assertTrue(expanded)

        onNodeWithText("New note").assertExists().assert(hasRole(Role.Button))
        onNodeWithText("New folder").assertExists()
        val label = onNodeWithText("New folder").fetchSemanticsNode().config
            .getOrNull(SemanticsActions.OnClick)?.label
        assertEquals("New folder", label)

        onNodeWithText("New folder").performClick()

        assertEquals(1, folders)
        assertEquals(0, notes)
        assertFalse(expanded, "choosing an action closes the FAB")
        onNodeWithText("New folder").assertDoesNotExist()
    }
}
