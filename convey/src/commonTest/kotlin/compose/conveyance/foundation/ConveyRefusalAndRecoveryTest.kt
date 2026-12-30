package compose.conveyance.foundation

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.animation.core.FastOutSlowInEasing
import compose.conveyance.ConveyGrammar
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** What an element does when the answer is no, when work fails, and when it is stopped halfway. */
@OptIn(ExperimentalCoroutinesApi::class)
class ConveyRefusalAndRecoveryTest {

    @Test
    fun underReducedMotionARefusalIsHeldStillLongEnoughToBeSeen() {
        val reduced = ConveyGrammar.Default.reduced()
        assertEquals(0L, reduced.refuseMillis(), "nothing shakes")
        assertTrue(reduced.refusalHoldMillis() >= 500L, "but the refusal is still shown")
        assertEquals(ConveyGrammar.Default.refuseMillis(), ConveyGrammar.Default.refusalHoldMillis())
    }

    @Test
    fun workThatThrowsIsAFailureAndNeverLeavesTheElementWorking() = runTest {
        val controller = ConveyStateController(refuseMillis = 100L, failureMillis = 900L)
        val job = launch {
            assertFailsWith<IllegalStateException> { controller.yieldWhile { error("offline") } }
        }
        runCurrent()
        assertEquals(ConveyState.Refused, controller.state)
        advanceTimeBy(500L)
        assertEquals(ConveyState.Refused, controller.state, "held for as long as a failure's reason takes to read")
        advanceTimeBy(500L)
        assertEquals(ConveyState.Rest, controller.state)
        job.join()
    }

    @Test
    fun cancellingTheWorkReturnsTheElementToWhereItWas() = runTest {
        val controller = ConveyStateController(initial = ConveyState.Selected)
        val job = launch { controller.yieldWhile { awaitCancellation() } }
        runCurrent()
        assertEquals(ConveyState.Yielding, controller.state)
        job.cancel()
        job.join()
        assertEquals(ConveyState.Selected, controller.state)
    }

    @Test
    fun anEscortWithNowhereToGoSaysSoOncePerGate() = runTest {
        val findings = mutableListOf<String>()
        val registry = ConveyEscortRegistry(onViolation = { findings += it })
        assertFalse(registry.escortTo("nowhere"))
        assertFalse(registry.escortTo("nowhere"))
        assertEquals(1, findings.size)
        assertTrue("nowhere" in findings.single())
        registry.register("somewhere") {}
        assertTrue(registry.escortTo("somewhere"))
        assertEquals(1, findings.size)
    }

    @Test
    fun everyRefusalFollowsOneCurve() {
        val amplitude = 10f
        var passed = 0f
        for ((target, percent) in refuseShakeSteps(amplitude)) {
            passed += percent
            assertEquals(target, conveyRefuseShakeOffset(passed / 100f, amplitude), 0.01f)
        }
        assertEquals(0f, conveyRefuseShakeOffset(0f, amplitude))
        // Halfway through the first swing: that swing's own easing, not a sine.
        assertEquals(-amplitude * FastOutSlowInEasing.transform(0.5f), conveyRefuseShakeOffset(0.1f, amplitude), 0.01f)
    }

    // ── Seal ─────────────────────────────────────────────────────────────────

    @Test
    fun aSealSaysWhatItIsAndWhatPressingItDoes() {
        assertEquals("needs terms", conveySealStateDescription(sealed = false, sealing = false, unmetGate = "terms"))
        assertEquals("sealing", conveySealStateDescription(sealed = false, sealing = true, unmetGate = null))
        assertEquals("sealed", conveySealStateDescription(sealed = true, sealing = false, unmetGate = "terms"))
        assertEquals("begin: Send", conveySealActionLabel("Send", sealed = false, sealing = false, holds = true))
        assertEquals("Send", conveySealActionLabel("Send", sealed = false, sealing = false, holds = false))
        assertEquals("stop", conveySealActionLabel("Send", sealed = false, sealing = true, holds = true))
        assertEquals(null, conveySealActionLabel("Send", sealed = true, sealing = false, holds = true))
    }

    // ── Sieve ────────────────────────────────────────────────────────────────

    private fun sieve(items: List<Int>, vararg facets: Pair<String, (Int) -> Boolean>) =
        ConveySieveState(items, facets.map { ConveyFacetSpec(it.first, it.first, it.second) })

    @Test
    fun aFacetNothingMatchesRefusesInsteadOfEmptyingTheList() {
        val state = sieve(listOf(1, 2, 3), "even" to { it % 2 == 0 }, "huge" to { it > 100 })
        assertIs<ConveySievePressResult.Refused<String>>(state.toggleOrEscort("huge"))
        assertEquals(3, state.filteredItems.size)
        state.toggleOrEscort("even")
        // Dropping "even" would not make room for it either, so it does not offer to.
        assertIs<ConveySievePressResult.Refused<String>>(state.toggleOrEscort("huge"))
        assertEquals(listOf(2), state.filteredItems)
    }

    @Test
    fun restoringOneGhostRestoresEverythingItsPivotDropped() {
        val state = sieve(listOf(1, 2, 3, 4, 9), "low" to { it < 5 }, "even" to { it % 2 == 0 }, "nine" to { it == 9 })
        state.toggleOrEscort("low")
        state.toggleOrEscort("even")
        state.toggleOrEscort("nine")
        state.toggleOrEscort("nine")
        assertEquals(setOf("nine"), state.activeKeys)
        val dropped = state.ghostDroppedKeys.toSet()
        state.restoreGhost(dropped.first())
        assertEquals(setOf("low", "even"), state.activeKeys)
        assertTrue(state.ghostDroppedKeys.isEmpty())
        assertEquals(listOf(2, 4), state.filteredItems)
    }

    // ── Expansion ────────────────────────────────────────────────────────────

    @Test
    fun anExpandedTileGrowsFromItsOwnBounds() {
        val tile = Rect(10f, 20f, 60f, 70f)
        val surface = Size(400f, 300f)
        assertEquals(tile, conveyExpandBounds(tile, surface, inset = 16f, growth = 0f))
        assertEquals(Rect(16f, 16f, 384f, 284f), conveyExpandBounds(tile, surface, inset = 16f, growth = 1f))
        val middle = conveyExpandBounds(null, surface, inset = 0f, growth = 0f)
        assertEquals(surface.width / 2f, middle.left)
        // A spring passes its end; the bounds never turn inside out.
        val under = conveyExpandBounds(null, surface, inset = 0f, growth = -0.2f)
        assertTrue(under.width >= 0f && under.height >= 0f)
    }

    // ── Prose, Delta ─────────────────────────────────────────────────────────

    @Test
    fun aSentenceDoesNotRunItsVerbTwice() {
        assertTrue(conveyProseActionAccepts(ConveyOfferPhase.Invite))
        assertTrue(conveyProseActionAccepts(ConveyOfferPhase.Failure))
        assertTrue(conveyProseActionAccepts(ConveyOfferPhase.Interrupted))
        assertFalse(conveyProseActionAccepts(ConveyOfferPhase.Progress))
        assertFalse(conveyProseActionAccepts(ConveyOfferPhase.Success))
    }

    @Test
    fun aSmallDifferenceNeverReadsAsNone() {
        assertEquals("+\$0.4", conveyDeltaText(10.4f, 10f, prefix = "\$"))
        assertEquals("-0.05", conveyDeltaText(1f, 1.05f))
        assertEquals("+1", conveyDeltaText(1.996f, 1f))
        assertEquals("+12", conveyDeltaText(22.3f, 10f))
        assertEquals("Same", conveyDeltaText(1.001f, 1f))
    }
}
