package compose.conveyance.dev

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import compose.conveyance.ConveyJobWitness
import compose.conveyance.ConveySystem
import compose.conveyance.assertConveySurfaceClean
import compose.conveyance.assertWordsMatchActs
import compose.conveyance.foundation.ConveyActRegistry
import compose.conveyance.foundation.ConveyEscortRegistry
import compose.conveyance.foundation.LocalConveyActRegistry
import compose.conveyance.foundation.LocalConveyEscortRegistry
import compose.conveyance.toAuditFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The commission screen from an empty desk to a proposal on disk and back, through what a person can press. */
@OptIn(ExperimentalTestApi::class)
class CommissionScreenTest {
    private val directory: File = createTempDirectory("commission").toFile()
    private val store = FileCommissionStore(directory)
    private val violations = mutableListOf<String>()
    private var visit by mutableStateOf(0)
    private var acts: ConveyActRegistry? = null
    private var escorts: ConveyEscortRegistry? = null

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    private fun ComposeUiTest.open() {
        setContent {
            ConveySystem(onViolation = { violations += it }) {
                acts = LocalConveyActRegistry.current
                escorts = LocalConveyEscortRegistry.current
                key(visit) { CommissionScreen(store, Modifier.verticalScroll(rememberScrollState()), Dispatchers.Unconfined) }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.press(label: String) {
        onNode(hasContentDescription(label).and(hasClickAction()).or(hasText(label).and(hasClickAction())), useUnmergedTree = false)
            .performScrollTo().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.type(field: String, text: String) {
        onNode(hasSetTextAction().and(hasText(field))).performTextInput(text)
        waitForIdle()
    }

    private fun ComposeUiTest.fillIn() {
        type("Client", "Maya")
        press("Wall +")
        onNodeWithContentDescription("Width").performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
        waitForIdle()
    }

    @Test
    fun aProposalIsWrittenSentAndTakenBack() = runComposeUiTest {
        val witness = ConveyJobWitness()
        fun look() = witness.observe(onRoot(useUnmergedTree = true).fetchSemanticsNode())
        open()
        look()

        press("Send")
        assertEquals(0, store.sent(), "nobody to send it to")
        onNode(hasSetTextAction().and(hasText("Client"))).assertIsFocused()
        type("Client", "Maya")
        press("Send")
        assertEquals(0, store.sent(), "nothing to paint")

        press("Wall +")
        onNodeWithContentDescription("Width").performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
        waitForIdle()
        onNodeWithText("$2850").assertExists()
        press("Spray")
        onNodeWithText("$2100").assertExists()
        acts!!.assertWordsMatchActs()
        assertConveySurfaceClean(
            acts!!.toAuditFrame("commission", escorts = escorts),
        )
        look()

        press("Send")
        waitUntil { onAllNodesWithText("$2100 to Maya").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("To: Maya\nWall: 10.0 x 3.0 m\nSpray\nTotal: $2100\n", File(store.outbox, "proposal-1.txt").readText())
        onNodeWithText("Sent 1").assertExists()
        look()

        press("Undo Proposal")
        assertEquals(0, store.sent())
        onNodeWithText("Sent 0").assertExists()
        onNodeWithText("$2100").assertExists()

        witness.assertEmployed()
        assertEquals(emptyList(), violations)
    }

    @Test
    fun aRemovedWallIsOutOfThePriceAndCanComeBack() = runComposeUiTest {
        open()
        fillIn()
        press("Remove")
        assertEquals(0, onAllNodesWithText("$2850").fetchSemanticsNodes().size)
        press("Undo wall")
        onNodeWithText("$2850").assertExists()
        assertEquals(1, store.draft().walls.size)
    }

    @Test
    fun aFailedSendSaysWhyAndCanBeTriedAgain() = runComposeUiTest {
        store.outbox.writeText("a file where the folder should be")
        open()
        fillIn()
        press("Send")
        onNodeWithText("The outbox cannot be written").assertExists()
        store.outbox.delete()
        press("The outbox cannot be written")
        assertEquals(1, store.sent())
    }

    @Test
    fun theDraftIsThereWhenYouComeBack() = runComposeUiTest {
        open()
        fillIn()
        visit++
        waitForIdle()
        onNodeWithText("$2850").assertExists()
        assertEquals("Maya", store.draft().client)
    }

    @Test
    fun aSentProposalIsNotADraftToSendAgain() = runComposeUiTest {
        open()
        fillIn()
        press("Send")
        waitUntil { onAllNodesWithText("$2850 to Maya").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(Commission(), store.draft())
        press("Undo Proposal")
        assertEquals("Maya", store.draft().client, "taken back, it is a draft again")
        press("Send")
        waitUntil { onAllNodesWithText("$2850 to Maya").fetchSemanticsNodes().isNotEmpty() }
        visit++
        waitForIdle()
        onNodeWithText("$0").assertExists()
        assertEquals(1, store.sent())
    }

    @Test
    fun aDraftThatCannotBeReadOrKeptSaysSo() = runComposeUiTest {
        File(directory, "draft.properties").writeText("client=\\u00zz")
        open()
        onNodeWithText("Not saved", substring = true).assertExists()
        assertEquals("client=\\u00zz", File(directory, "draft.unread").readText())
        type("Client", "Maya")
        assertEquals(0, onAllNodesWithText("Not saved", substring = true).fetchSemanticsNodes().size)
        File(directory, "draft.properties.next").mkdirs()
        type("Client", "!")
        onNodeWithText("Not saved", substring = true).assertExists()
    }

    /** Does [act] on a desk, and leaves the screen while the store is still in the middle of it. */
    private fun leaveDuring(draft: Commission, slow: Set<String>, act: CommissionDesk.() -> Unit) = runBlocking {
        val begun = CountDownLatch(1)
        val left = CountDownLatch(1)
        fun wait(name: String) {
            if (name !in slow) return
            begun.countDown()
            left.await()
        }
        val held = object : CommissionStore by store {
            override fun send(proposal: Commission): String { wait("send"); return store.send(proposal) }
            override fun recall(reference: String) { wait("recall"); store.recall(reference) }
        }
        store.save(draft)
        val job = Job()
        val desk = CommissionDesk(held, CoroutineScope(job + Dispatchers.Default))
        desk.load()
        desk.act()
        begun.await()
        job.cancel()
        left.countDown()
        job.cancelAndJoin()
    }

    @Test
    fun leavingWhileItIsBeingSentDoesNotLeaveItToSendAgain() {
        leaveDuring(Commission("Maya", listOf(Wall("wall1"))), setOf("send")) { sendProposal() }
        assertEquals(1, store.sent())
        assertEquals(Commission(), store.draft())
    }

    @Test
    fun leavingWhileItIsBeingTakenBackDoesNotLoseIt() {
        val commission = Commission("Maya", listOf(Wall("wall1")))
        leaveDuring(commission, setOf("recall")) {
            sendProposal()
            while (receipt.phase != compose.conveyance.foundation.ConveyReceiptPhase.Sealed) Thread.sleep(10)
            recall()
            startOver()
        }
        assertEquals(0, store.sent())
        assertEquals(commission, store.draft())
    }

    @Test
    fun theAreaShownIsTheAreaPriced() {
        val quote = Commission(walls = listOf(Wall("wall1", width = 3.5f, height = 1.5f)))
        assertEquals("5.25", quote.areaText)
        assertEquals(499, quote.price)
        assertEquals("30", Commission(walls = listOf(Wall("wall1", width = 10f))).areaText)
    }

    @Test
    fun everyGalleryComposesAndClaimsOnlyWhatItsElementsDo() {
        val galleries = mapOf<String, @androidx.compose.runtime.Composable () -> Unit>(
            "Element" to { ElementGallery() }, "Scrub" to { ScrubGallery() }, "Shapes" to { ShapesGallery() },
            "Menu" to { MenuGallery() }, "Inventions" to { InventionsGallery() },
            "Archetypes" to { ArchetypesGallery() }, "Work" to { WorkGallery() },
        )
        val untrue = galleries.flatMap { (name, gallery) ->
            val witness = ConveyJobWitness()
            runComposeUiTest {
                mainClock.autoAdvance = false
                setContent { ConveySystem { androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) { gallery() } } }
                mainClock.advanceTimeBy(1_000)
                witness.observe(onRoot(useUnmergedTree = true).fetchSemanticsNode())
            }
            assertTrue(witness.size > 0, name)
            witness.findings.filter { it.contradicted.isNotEmpty() || it.ambientThatWorks }.map { "$name: $it" }
        }
        assertEquals("", untrue.joinToString("\n"))
    }
}
