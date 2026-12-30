package compose.conveyance.foundation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Verb
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyJobWitness
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import compose.conveyance.conveyEmployment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The jobs check, held against what elements do rather than what they say. */
@OptIn(ExperimentalTestApi::class)
class ConveyJobAuditDesktopTest {

    private fun ComposeUiTest.show(witness: ConveyJobWitness) {
        waitForIdle()
        witness.observe(onRoot(useUnmergedTree = true).fetchSemanticsNode())
    }

    private fun audit(content: @Composable () -> Unit): ConveyJobWitness {
        val witness = ConveyJobWitness()
        runComposeUiTest {
            setContent { ConveySystem { Column { content() } } }
            show(witness)
        }
        return witness
    }

    @Test
    fun wordsWithNothingBehindThemAreContradicted() {
        val witness = audit {
            Box(
                Modifier.size(40.dp).testTag("mute")
                    .conveyEmployment(ConveyJob.Report, ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Warn),
            )
        }
        val finding = witness.findings.single()
        assertEquals("mute", finding.element)
        assertEquals(setOf(ConveyJob.Report), finding.contradicted, "it never says anything")
        assertEquals(setOf(ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Warn), finding.unproven)
        assertFailsWith<AssertionError> { witness.assertEmployed() }
    }

    @Test
    fun groundThatCanBePressedIsNotGround() {
        val witness = audit { Box(Modifier.size(40.dp).conveyEmployment(ambient = true).clickable { }) }
        assertTrue(witness.findings.single().ambientThatWorks)
        assertFailsWith<AssertionError> { witness.assertEmployed() }
        audit { Box(Modifier.size(40.dp).conveyEmployment(ambient = true)) }.assertEmployed(strict = true)
    }

    @Test
    fun theLabelOfAButtonIsNotAReport() {
        val pressed = audit { Text("Save", Modifier.conveyEmployment(ConveyJob.Report).clickable { }) }
        assertEquals(setOf(ConveyJob.Report), pressed.findings.single().contradicted)
        audit {
            Text("Save", Modifier.conveyEmployment(ConveyJob.Report).clickable { }.semantics { stateDescription = "saved" })
        }.assertEmployed()
    }

    @Test
    fun anOfferProvesEveryJobItClaimsByLivingThroughItsPhases() = runComposeUiTest {
        var phase by mutableStateOf(ConveyOfferPhase.Invite)
        setContent {
            ConveySystem {
                ConveyOffer(
                    act = Act.send("job.send", SubjectId("m"), ElementId("out")),
                    purpose = "Send", phase = phase, onInvoke = {}, onInterrupt = {},
                ) { Text("Send") }
            }
        }
        val witness = ConveyJobWitness()
        show(witness)
        assertEquals(
            setOf(ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Warn, ConveyJob.Interrupt),
            witness.findings.single().unproven, "at rest it has proven none of these",
        )
        for (next in ConveyOfferPhase.entries) {
            phase = next
            show(witness)
        }
        witness.assertEmployed(strict = true)
    }

    @Test
    fun statefulElementsProveTheirJobsAcrossTheNineStates() = runComposeUiTest {
        var state by mutableStateOf(ConveyState.Rest)
        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) {
                Column {
                    ConveySwitch(checked = true, onCheckedChange = {}, state = state, contentDescription = "Dark mode")
                    ConveyChip(label = { Text("Noir") }, onClick = {}, state = state)
                    ConveySegmentedControl(listOf("Day", "Year"), "Day", {}, state = state) { option, _ -> Text(option) }
                    ConveyListItem(title = { Text("Row") }, onClick = {}, state = state)
                }
            }
        }
        val witness = ConveyJobWitness()
        for (next in ConveyState.entries - ConveyState.Residue) {
            state = next
            show(witness)
        }
        assertEquals(4, witness.size)
        witness.assertEmployed(strict = true)
    }

    /** Every element with a claim, once, in an ordinary state: none may be contradicted by its own semantics. */
    @Test
    fun noElementClaimsAStandingJobItDoesNotDo() {
        val seen = mutableListOf<String>()
        fun check(name: String, content: @Composable () -> Unit) {
            val witness = audit(content)
            assertTrue(witness.size > 0, "$name declares no employment")
            seen += witness.findings.filter { it.contradicted.isNotEmpty() || it.ambientThatWorks }.map { "$name: $it" }
        }
        check("Field") { ConveyField("", {}, "Name") }
        check("Slider") { ConveySlider(3f, {}, "Volume") }
        check("ScrubField") { ConveyScrubField(3f, {}, label = "Size") }
        check("Stepper") { ConveyStepper(3, {}) }
        check("Hold") { ConveyHold({}) }
        check("Choice") { ConveyChoice(listOf(ConveyChoiceOption("a", "A"), ConveyChoiceOption("b", "B")), setOf("a"), {}, "Pick") }
        check("Disclosure") { ConveyDisclosure("More", false, {}) { Text("in") } }
        check("Sheet") { ConveySheet(true, "Sheet", {}) { Text("in") } }
        check("Menu") { ConveyMenu("File", listOf(ConveyMenuItem("A")), false, {}, {}) }
        check("Tabs") { ConveyTabs(listOf(ConveyTabItem("A"), ConveyTabItem("B")), 0, {}) { Text("p") } }
        check("Notice") { ConveyNotice(state = ConveyState.Blocked, labels = ConveyLabels(blocked = "Offline"), actionLabel = "Open", onAction = {}) }
        check("Rail") { ConveyRail(listOf(ConveyRailStep("A"), ConveyRailStep("B")), 0) }
        check("Tell") { ConveyTell("t", labels = ConveyLabels(rest = "Swipe to archive")) { used -> Text("Swipe", Modifier.clickable { used() }) } }
        check("Fab") { ConveyFab(true, {}, collapsedIcon = { Text("+") }, actions = listOf(ConveyFabAction(icon = { Text("n") }, label = "New", onClick = {}), ConveyFabAction(icon = { Text("o") }, label = "Open", onClick = {}))) }
        check("Fab, closed") { ConveyFab(false, {}, collapsedIcon = { Text("+") }) }
        check("NavigationBar") { ConveyNavigationBar(listOf("A", "B"), "A", {}, icon = { _, _ -> Text("i") }, label = { d, _ -> Text(d) }) }
        check("MorphControl") { ConveyMorphControl(false, {}, {}, 4f, {}, collapsedLabel = { Text("Size") }, valueBadge = { Text("$it") }) }
        check("Seal") { ConveySeal(Act.destroyIrreversibly("s", SubjectId("s"), ElementId("l")), "Erase", rememberConveySealState(), {}) }
        check("HorizonLine") { ConveyHorizonLine(4, rememberConveyHorizonLineState()) }
        check("Lens") { ConveyLensBar(listOf("Price", "Size"), rememberConveyLensState()) }
        check("Tradeoff") { ConveyTradeoff(rememberConveyTradeoffState(listOf(ConveyTradeoffAxis<Int>("p", "Price") { 1f }))) }
        check("Sieve") { ConveySieve(rememberConveySieveState(listOf(1, 2), listOf(ConveyFacetSpec<Int, String>("a", "Odd") { it % 2 == 1 }))) }
        check("Delta") { ConveyDeltaReadout(4f, 5f) }
        check("Shortlist") { ConveyShortlist(ConveyShortlistState<Int>().apply { add(ConveyShortlistItem("a", "A", 1)); add(ConveyShortlistItem("b", "B", 2)) }) }
        check("Bench") { ConveyBench(ConveyBenchState<Int>().apply { place(ConveyBenchItem("a", "A", 1)) }, { i, _ -> Text(i.label) }) }
        check("ReturnPin") { ConveyReturnPinRail(ConveyReturnPinState().apply { pin("a", "A", 0.5f) }, {}) }
        check("Pleat") { ConveyPleat("a", rememberConveyPleatState(), { Text("Row") }, { Text("peek") }, { Text("full") }) }
        check("Thread") { Text("Row", Modifier.conveyThreadItem(rememberConveyThreadState(emptyList()), "a")) }
        check("Tug") { Text("Row", Modifier.conveyDependent(rememberConveyTugState(), "a", "b", "A")) }
        check("Staging") {
            ConveyStaging(rememberConveyStagingState(listOf(ConveyStagingItem("a", "A", 1, true), ConveyStagingItem("b", "B", 2, false, "No name"))), {})
        }
        check("Ledger") { ConveyLedger(rememberConveyLedgerState(listOf(ConveyLedgerEntry("a", "Total", "4")))) }
        check("Receipt") {
            ConveyReceipt(ConveyReceiptState().apply { seal("Paid") }, "Invoice", {}, onReverse = {})
        }
        check("Checkpoint") { ConveyCheckpoint(ConveyCheckpointStage("a", "Address", false), rememberConveyCheckpointState()) { Text("form") } }
        check("Prose") {
            ConveyProse(listOf(ConveyProseToken.Action("s", "Send") {}, ConveyProseToken.Quantity("amount", 4f, 0f..10f) {}, ConveyProseToken.Choice("w", listOf("A", "B"), 0) {}))
        }
        check("Strata") { ConveyStrata(rememberConveyStrataState(ConveyStratum("a", "First", 1)), { Text(it.label) }) }
        check("Fidelity") { ConveyFidelity(rememberConveyFidelityState(), { Text("# raw") }, { Text("raw") }) }
        check("Scope") { ConveyScopeBlock("a", "Intro", rememberConveyScopeState()) { Text("body") } }
        check("Margin") { ConveyMargin("a", listOf(ConveyMarginNote("n", "Az", "why")), rememberConveyMarginState()) { Text("body") } }
        check("Graft") { ConveyGraftSeam(ConveyGraftState<Int>().apply { lift("a", "A", 0, 1) }, 1, {}) }
        check("Burn") { ConveyBurnEdge(ConveyBurnState<Int>(10L).apply { runBurn(listOf(ConveyBurnItem("a", 1, "A", 0L)), 100L) }, {}) }
        check("Nucleation") {
            val state = rememberConveyNucleationState<String>()
            androidx.compose.runtime.LaunchedEffect(Unit) { state.nucleate("Edit", Offset(4f, 4f)) }
            ConveyNucleationHost(state) { Box(Modifier.size(80.dp)) }
        }
        check("Chemistry") {
            val state = rememberConveyChemistryState(listOf(ConveyReaction("photo", "person", Verb.Send, "Send") { _, _ -> }))
            Text("Sunset", Modifier.conveyReagent(state, ConveyValence(SubjectId("p"), "photo", "Sunset")))
            Text("Maya", Modifier.conveyReagent(state, ConveyValence(SubjectId("u"), "person", "Maya")))
        }
        check("Baton") { ConveyBatonDock(ConveyBatonState(handoffAfterMillis = 0L).apply { start("a", "Export", "x"); fail("a", "Offline") }) }
        check("Reversal") {
            val state = rememberConveyReversalState<String>()
            androidx.compose.runtime.LaunchedEffect(Unit) { state.destroy("a") }
            ConveyReversal("a", state) { Text("Row") }
        }
        assertEquals("", seen.joinToString("\n"))
    }

    @Test
    fun aReactionCanBeHadWithoutADrag() = runComposeUiTest {
        val sent = mutableListOf<String>()
        setContent {
            ConveySystem {
                val state = rememberConveyChemistryState(
                    listOf(ConveyReaction("photo", "person", Verb.Send, "Send") { a, b -> sent += "${a.label} to ${b.label}" }),
                )
                Column {
                    Text("Sunset", Modifier.testTag("photo").conveyReagent(state, ConveyValence(SubjectId("p"), "photo", "Sunset")))
                    Text("Maya", Modifier.conveyReagent(state, ConveyValence(SubjectId("u"), "person", "Maya")))
                }
            }
        }
        waitForIdle()
        val actions = onNodeWithTag("photo").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(listOf("Send: Maya"), actions.map { it.label })
        runOnIdle { actions.single().action() }
        assertEquals(listOf("Sunset to Maya"), sent)
    }
}
