package compose.conveyance.foundation

import compose.conveyance.ConveyGrammar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConveyStateTest {

    @Test
    fun theVocabularyIsExactlyTheNineStates() {
        assertEquals(
            listOf("Rest", "Pressed", "Focused", "Selected", "Blocked", "Yielding", "Settled", "Refused", "Residue"),
            ConveyState.entries.map { it.name },
        )
    }

    @Test
    fun onlyPressedRefusedAndSettledAreTransient() {
        assertEquals(
            setOf(ConveyState.Pressed, ConveyState.Refused, ConveyState.Settled),
            ConveyState.entries.filter { it.isTransient }.toSet(),
        )
    }

    @Test
    fun aBlockedYieldingRefusedSettledOrRemovedElementDoesNotAcceptTheAct() {
        listOf(ConveyState.Blocked, ConveyState.Yielding, ConveyState.Refused, ConveyState.Settled, ConveyState.Residue)
            .forEach { assertFalse(it.acceptsAct, "$it must not accept the act") }
        listOf(ConveyState.Rest, ConveyState.Focused, ConveyState.Selected, ConveyState.Pressed)
            .forEach { assertTrue(it.acceptsAct, "$it must accept the act") }
    }

    @Test
    fun labelsFallBackToRestAndRefusedFallsBackToBlockedFirst() {
        val labels = ConveyLabels(rest = "Send", blocked = "Needs a recipient", settled = "Sent")
        assertEquals("Send", labels.forState(ConveyState.Rest))
        assertEquals("Send", labels.forState(ConveyState.Pressed))
        assertEquals("Send", labels.forState(ConveyState.Yielding))
        assertEquals("Sent", labels.forState(ConveyState.Settled))
        assertEquals("Needs a recipient", labels.forState(ConveyState.Refused))
        assertEquals("Why not", labels.copy(refused = "Why not").forState(ConveyState.Refused))
        assertNull(ConveyLabels().forState(ConveyState.Rest))
    }

    @Test
    fun refuseShowsRefusedForTheGrammarsDurationThenReturnsToBlocked() = runTest {
        val controller = ConveyStateController(ConveyState.Blocked, refuseMillis = 260)
        val job = launch { controller.refuse() }
        runCurrent()
        assertEquals(ConveyState.Refused, controller.state)
        advanceTimeBy(259)
        assertEquals(ConveyState.Refused, controller.state)
        advanceTimeBy(2)
        job.join()
        assertEquals(ConveyState.Blocked, controller.state)
    }

    @Test
    fun refuseFromAnArbitraryStateReturnsToIt() = runTest {
        val controller = ConveyStateController(ConveyState.Selected)
        controller.refuse()
        assertEquals(ConveyState.Selected, controller.state)
    }

    @Test
    fun yieldWhileSettlesAndRestsOnSuccess() = runTest {
        val controller = ConveyStateController(refuseMillis = 260, settleMillis = 500)
        var seenDuringWork: ConveyState? = null
        val job = launch { controller.yieldWhile { seenDuringWork = controller.state; true } }
        runCurrent()
        assertEquals(ConveyState.Yielding, seenDuringWork)
        assertEquals(ConveyState.Settled, controller.state)
        advanceTimeBy(501)
        job.join()
        assertEquals(ConveyState.Rest, controller.state)
    }

    @Test
    fun yieldWhileRefusesAndEndsWhereToldOnFailure() = runTest {
        val controller = ConveyStateController(refuseMillis = 260)
        val ok = controller.yieldWhile(failedTo = ConveyState.Blocked) { false }
        assertFalse(ok)
        assertEquals(ConveyState.Blocked, controller.state)
    }

    @Test
    fun refuseMillisReadsTheGrammarsRefuseMeaning() {
        assertEquals(260L, ConveyGrammar.Default.refuseMillis())
        assertEquals(0L, ConveyGrammar.Default.reduced().refuseMillis())
        assertEquals(130L, ConveyGrammar.Default.scaled(2f).refuseMillis())
    }

    @Test
    fun yieldPeriodReadsTheGrammarsYieldMeaning() {
        assertEquals(1100L, ConveyGrammar.Default.yieldPeriodMillis())
        assertEquals(550L, ConveyGrammar.Default.scaled(2f).yieldPeriodMillis())
        assertEquals(1100L, ConveyGrammar.Default.reduced().yieldPeriodMillis())
    }
}
