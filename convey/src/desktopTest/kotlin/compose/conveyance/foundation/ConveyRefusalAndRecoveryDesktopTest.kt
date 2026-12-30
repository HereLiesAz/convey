package compose.conveyance.foundation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Gate
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveySystem
import kotlinx.coroutines.awaitCancellation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The composables behind [ConveyRefusalAndRecoveryTest]'s rules, driven headlessly. */
@OptIn(ExperimentalTestApi::class)
class ConveyRefusalAndRecoveryDesktopTest {

    private fun state(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    private val heavy = Act.destroyIrreversibly("t.erase", SubjectId("s"), ElementId("d"))

    // ── Seal ─────────────────────────────────────────────────────────────────

    @Test
    fun aSealHeldShortDoesNothingAndHeldFullSealsOnce() = runComposeUiTest {
        var sealed = 0
        val held = conveySealDurationMillis(heavy)
        setContent {
            ConveySeal(heavy, "Send", rememberConveySealState(), onSeal = { sealed++ }, Modifier.testTag("seal"))
        }
        mainClock.autoAdvance = false
        onNodeWithTag("seal").performTouchInput { down(center) }
        mainClock.advanceTimeBy(held / 2)
        onNodeWithTag("seal").assert(state("sealing"))
        onNodeWithTag("seal").performTouchInput { up() }
        mainClock.advanceTimeBy(held * 2)
        assertEquals(0, sealed)
        onNodeWithTag("seal").assert(state("ready"))
        onNodeWithTag("seal").performTouchInput { down(center) }
        mainClock.advanceTimeBy(held + 100)
        onNodeWithTag("seal").performTouchInput { up() }
        mainClock.advanceTimeBy(100)
        assertEquals(1, sealed)
        onNodeWithTag("seal").assert(state("sealed")).assertIsEnabled()
    }

    @Test
    fun aSealIsHeldFromTheKeyboardAndStoppableFromAScreenReader() = runComposeUiTest {
        var sealed = 0
        val held = conveySealDurationMillis(heavy)
        lateinit var seal: ConveySealState
        setContent {
            seal = rememberConveySealState()
            ConveySeal(heavy, "Send", seal, onSeal = { sealed++ }, Modifier.testTag("seal"))
        }
        mainClock.autoAdvance = false
        onNodeWithTag("seal").requestFocus()
        onNodeWithTag("seal").performKeyInput { keyDown(Key.Enter) }
        mainClock.advanceTimeBy(held / 2)
        onNodeWithTag("seal").performKeyInput { keyUp(Key.Enter) }
        mainClock.advanceTimeBy(held)
        assertEquals(0, sealed, "a key let go early is a hold let go early")

        onNodeWithTag("seal").performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(held / 2)
        onNodeWithTag("seal").performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(held * 2)
        assertEquals(0, sealed, "a second activation stops it")

        onNodeWithTag("seal").performSemanticsAction(SemanticsActions.OnClick)
        mainClock.advanceTimeBy(held + 200)
        assertEquals(1, sealed)
    }

    @Test
    fun aGatedSealRefusesAndEscorts() = runComposeUiTest {
        var sealed = 0
        var escorted = 0
        val registry = ConveyEscortRegistry().apply { register("terms") { escorted++ } }
        val gated = Act.send(
            id = "t.send",
            subject = SubjectId("s"),
            to = ElementId("d"),
            requires = listOf(Gate("terms.read", ElementId("terms")) { false }),
        )
        setContent {
            CompositionLocalProvider(LocalConveyEscortRegistry provides registry) {
                ConveySeal(gated, "Send", rememberConveySealState(), onSeal = { sealed++ }, Modifier.testTag("seal"))
            }
        }
        onNodeWithTag("seal").assert(state("needs terms")).assertIsEnabled().performClick()
        waitForIdle()
        assertEquals(0, sealed)
        assertEquals(1, escorted)
    }

    // ── Hold ─────────────────────────────────────────────────────────────────

    @Test
    fun aHoldBlockedWhileHeldDoesNotConfirm() = runComposeUiTest {
        var confirmed = 0
        var held by mutableStateOf(ConveyState.Rest)
        setContent {
            ConveyHold(onConfirm = { confirmed++ }, modifier = Modifier.testTag("hold"), state = held, holdMillis = 600L)
        }
        mainClock.autoAdvance = false
        onNodeWithTag("hold").performTouchInput { down(center) }
        mainClock.advanceTimeBy(300)
        held = ConveyState.Blocked
        mainClock.advanceTimeBy(1_000)
        onNodeWithTag("hold").performTouchInput { up() }
        mainClock.advanceTimeBy(500)
        assertEquals(0, confirmed)
    }

    // ── Tug ──────────────────────────────────────────────────────────────────

    @Test
    fun aFingerOnTheControlPullsTheTugBeforeTheActRuns() = runComposeUiTest {
        val tug = ConveyTugState()
        var acted = 0
        setContent {
            Box(Modifier.conveyTugSource(tug, "delete").testTag("source")) {
                Text("Delete", Modifier.clickable { acted++ })
            }
        }
        onNodeWithTag("source").performTouchInput { down(center) }
        waitForIdle()
        assertEquals("delete", tug.activeSourceId)
        assertEquals(1f, tug.tension)
        assertEquals(0, acted)
        onNodeWithTag("source").performTouchInput { up() }
        waitForIdle()
        assertEquals(1, acted)
    }

    // ── Prose ────────────────────────────────────────────────────────────────

    @Test
    fun oneDragStepsAQuantityMoreThanOnce() = runComposeUiTest {
        var value by mutableStateOf(10f)
        setContent {
            ConveyProse(listOf(ConveyProseToken.Quantity("q", value, 0f..100f, format = { "n" + it.toInt() }) { value = it }))
        }
        onNodeWithText("n10").performTouchInput {
            down(center)
            repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(10f * density, 0f)) }
            up()
        }
        waitForIdle()
        assertTrue(value >= 14f, "a 120 dp drag in 18 dp steps was $value")
    }

    // ── Aperture ─────────────────────────────────────────────────────────────

    @Test
    fun anAskThatIsCancelledClosesTheAperture() = runComposeUiTest {
        lateinit var aperture: ConveyApertureState
        var shown by mutableStateOf(true)
        setContent {
            aperture = rememberConveyApertureState(permission = "camera", request = { awaitCancellation() })
            if (shown) ConveyAperture(aperture, Modifier.size(200.dp, 120.dp).testTag("aperture")) { Text("Feed") }
        }
        onNode(hasContentDescription("Camera. Press to open")).performClick()
        mainClock.advanceTimeBy(500)
        assertEquals(ConveyAperturePhase.Asking, aperture.phase)
        shown = false
        waitForIdle()
        assertEquals(ConveyAperturePhase.Closed, aperture.phase)
    }

    // ── Burn, Baton ──────────────────────────────────────────────────────────

    @Test
    fun aBurnWithNobodyToCommitToKeepsWhatItHolds() = runComposeUiTest {
        val burn = ConveyBurnState<String>(coldAfterMillis = 1_000L, ghostWindowMillis = 500L)
        var restored = 0
        setContent { ConveyBurnEdge(burn, onRestore = { restored += it.size }) }
        burn.runBurn(listOf(ConveyBurnItem(id = "a", value = "a", label = "a", lastTouchedAtMillis = 0L)), nowMillis = 1_000_000L)
        waitForIdle()
        assertEquals(1, burn.compostedItems.size)
        mainClock.advanceTimeBy(5_000L)
        waitForIdle()
        assertEquals(1, burn.compostedItems.size, "nothing was let go")
    }

    @Test
    fun aDockYouDrawYourselfIsWhereBatonsLand() = runComposeUiTest {
        val coords = ConveyBatonDockCoords()
        setContent {
            CompositionLocalProvider(LocalConveyBatonDock provides coords) {
                Box(Modifier.size(40.dp).conveyBatonDock())
            }
        }
        waitForIdle()
        val bounds = assertNotNull(coords.dockBoundsInRoot)
        assertTrue(bounds.width > 0f)
    }

    // ── One stop per control, and a reason you can see ───────────────────────

    @Test
    fun eachControlIsOneTabStop() = runComposeUiTest {
        lateinit var focus: FocusManager
        var moves = 0
        var inside by mutableStateOf(false)
        setContent {
            focus = LocalFocusManager.current
            Column {
                Box(Modifier.size(10.dp).testTag("before").focusable())
                Column(Modifier.onFocusChanged { inside = it.hasFocus }) {
                    ConveySwitch(checked = false, onCheckedChange = {})
                    ConveyChip(label = { Text("Chip") }, selected = false, onClick = {}, onRemove = {})
                    ConveyCard(onClick = {}) { Text("Card") }
                    ConveyListItem(title = { Text("Row") }, onClick = {})
                    ConveySegmentedControl(listOf("A", "B"), "A", {}) { option, _ -> Text(option) }
                }
                Box(Modifier.size(10.dp).focusable())
            }
        }
        onNodeWithTag("before").requestFocus()
        runOnIdle { focus.moveFocus(FocusDirection.Next) }
        waitForIdle()
        while (inside && moves < 20) {
            moves++
            runOnIdle { focus.moveFocus(FocusDirection.Next) }
            waitForIdle()
        }
        // Switch, chip, card, row, two options.
        assertEquals(6, moves)
    }

    @Test
    fun pressingWhatIsLockedDrawsWhy() = runComposeUiTest {
        val why = "Year needs Pro"
        setContent {
            Column {
                ConveySegmentedControl(
                    options = listOf("Month", "Year"),
                    selected = "Month",
                    onSelect = {},
                    labels = ConveyLabels(blocked = why),
                    isLocked = { it == "Year" },
                ) { option, _ -> Text(option) }
                ConveyTabs(
                    tabs = listOf(ConveyTabItem("One"), ConveyTabItem("Two", blockedReason = "Finish One first")),
                    selectedIndex = 0,
                    onSelect = {},
                ) { Text("panel $it") }
                ConveyRail(
                    steps = listOf(ConveyRailStep("Cart"), ConveyRailStep("Pay", gate = ConveyGate("cart") { false }, blockedLabel = "Cart is empty")),
                    current = 0,
                    onStepSelected = {},
                )
                ConveyListItem(title = { Text("Row") }, state = ConveyState.Blocked, labels = ConveyLabels(blocked = "Owners only"), onClick = {})
            }
        }
        onNodeWithText(why).assertDoesNotExist()
        onNodeWithText("Year").performClick()
        onNodeWithText("Two").performClick()
        onNode(hasContentDescription("Pay")).performClick()
        waitForIdle()
        onNodeWithText(why).assertExists()
        onNodeWithText("Finish One first").assertExists()
        onNodeWithText("Cart is empty").assertExists()
    }

    @Test
    fun aSegmentedControlIsAsTallAsItsOptions() = runComposeUiTest {
        setContent {
            Box(Modifier.size(300.dp, 600.dp)) {
                ConveySegmentedControl(listOf("A", "B"), "A", {}, Modifier.testTag("seg")) { option, _ -> Text(option) }
            }
        }
        val bounds = onNodeWithTag("seg").getUnclippedBoundsInRoot()
        assertTrue(bounds.bottom - bounds.top < 120.dp, "it was ${bounds.bottom - bounds.top} tall")
    }

    // ── Controls that could be opened and not closed ─────────────────────────

    @Test
    fun anExpandedMorphControlFoldsFromItsValue() = runComposeUiTest {
        var expanded by mutableStateOf(true)
        setContent {
            ConveyMorphControl(
                expanded = expanded,
                onToggle = { expanded = true },
                onCollapse = { expanded = false },
                value = 40f,
                onValueChange = {},
                collapsedLabel = { Text("Opacity") },
                valueBadge = { Text("40") },
            )
        }
        onNodeWithText("40").performClick()
        waitForIdle()
        assertFalse(expanded)
    }

    @Test
    fun anExpandedFabClosesFromItsOwnIcon() = runComposeUiTest {
        var expanded by mutableStateOf(true)
        setContent {
            ConveyFab(
                expanded = expanded,
                onToggle = { expanded = !expanded },
                collapsedIcon = { Text("+") },
                actions = listOf(ConveyFabAction("New note", onClick = {})),
            )
        }
        onNode(hasContentDescription("Close")).performClick()
        waitForIdle()
        assertFalse(expanded)
    }

    @Test
    fun aFailedSubmitIsPressedToTryAgainAndIsNeverDisabled() = runComposeUiTest {
        var pressed = 0
        var failed by mutableStateOf(false)
        setContent {
            ConveySubmitButton(
                onClick = { pressed++ },
                isLoading = !failed,
                isSuccess = false,
                isError = failed,
                idleColor = Color.Blue,
                idleContent = { Text("Send") },
                loadingContent = { Text("…") },
                successContent = { Text("ok") },
                modifier = Modifier.testTag("submit"),
            )
        }
        onNodeWithTag("submit").assert(state("in progress")).assertIsEnabled().performClick()
        assertEquals(0, pressed)
        failed = true
        waitForIdle()
        onNodeWithTag("submit").assert(state("failed")).performClick()
        assertEquals(1, pressed)
    }

    @Test
    fun anAttentionGridTileExpandsOverTheGridAndFoldsBack() = runComposeUiTest {
        setContent {
            ConveyAttentionGrid(
                items = listOf("a", "b"),
                modifier = Modifier.size(400.dp, 300.dp),
                columns = 2,
                content = { item, _, expand -> Box(Modifier.size(80.dp).clickable { expand() }) { Text(item) } },
                expandedContent = { item, collapse -> Box(Modifier.fillMaxSize().clickable { collapse() }) { Text("open $item") } },
            )
        }
        onNodeWithText("a").performClick()
        waitForIdle()
        onNodeWithText("open a").assertExists().performClick()
        waitForIdle()
        onNodeWithText("open a").assertDoesNotExist()
        onNodeWithText("a").assertExists()
    }

    @Test
    fun aSystemRecordsWhatItsConstructsAreFor() = runComposeUiTest {
        var audit: ConveyConstructRegistry? = null
        setContent {
            ConveySystem(style = ConveyStyle()) {
                audit = LocalConveyConstructRegistry.current
                ConveyConstruct(purpose = "Shows the total", modifier = Modifier.width(50.dp).testTag("c")) { Text("12") }
            }
        }
        waitForIdle()
        assertTrue("Shows the total" in assertNotNull(audit).audit())
        onNodeWithTag("c").assertExists()
    }

    // ── Things left behind ───────────────────────────────────────────────────

    @Test
    fun aRemovedChipWithNoWayBackOffersNone() = runComposeUiTest {
        var undo by mutableStateOf<(() -> Unit)?>(null)
        setContent {
            ConveyChip(label = { Text("Chip") }, selected = false, onClick = {}, state = ConveyState.Residue, onUndo = undo)
        }
        onNodeWithText("Undo", useUnmergedTree = true).assertDoesNotExist()
        undo = {}
        waitForIdle()
        onNodeWithText("Undo", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aSliderFillsFromTheReadingEdge() = runComposeUiTest {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                ConveySlider(value = 80f, onValueChange = {}, label = "v", modifier = Modifier.width(300.dp).testTag("slider"))
            }
        }
        fun row(): List<Color> {
            waitForIdle()
            val map = onNodeWithTag("slider").captureToImage().toPixelMap()
            return List(map.width) { map[it, map.height / 2] }
        }
        val ltr = row()
        direction = LayoutDirection.Rtl
        val rtl = row().asReversed()
        val same = ltr.indices.count { ltr[it] == rtl[it] }
        assertTrue(same > ltr.size * 0.8, "right to left mirrors left to right: $same of ${ltr.size} pixels match")
    }

    @Test
    fun aNoticesDotGoesWhenTheNoticeComesBack() = runComposeUiTest {
        var notice by mutableStateOf(ConveyState.Rest)
        setContent {
            ConveyNotice(state = notice, labels = ConveyLabels(blocked = "Offline"), dotLabel = "1", onReopen = {})
        }
        waitForIdle()
        val dot = hasContentDescription("Reopen notice", substring = true)
        assertTrue(onAllNodes(dot, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
        notice = ConveyState.Blocked
        waitForIdle()
        assertTrue(onAllNodes(dot, useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }
}
