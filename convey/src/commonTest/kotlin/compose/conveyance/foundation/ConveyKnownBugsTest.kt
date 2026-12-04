package compose.conveyance.foundation

import androidx.compose.ui.geometry.Rect
import compose.conveyance.ConveyEmploymentRegistry
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Regression tests for the known bugs cleared together: the Refuse shake timed by the grammar
 * everywhere, the yield loop following motion policy, the offer crediting its own jobs, and the
 * origin registry staying bounded.
 */
class ConveyKnownBugsTest {

    @Test
    fun theRefuseShakeSpendsExactlyTheRefuseDurationAndEndsAtRest() {
        val steps = refuseShakeSteps(6f)
        assertEquals(100, steps.sumOf { it.second }, "the shake's shares must add up to the whole `refuse` duration")
        assertEquals(0f, steps.last().first, "the shake must end where it started")
        assertEquals(-6f, steps.first().first)
    }

    @Test
    fun theShakeStepsAddUpToExactlyTheRefuseDurationWhateverItIs() {
        val percents = refuseShakeSteps(6f).map { it.second }
        for (total in listOf(0, 1, 2, 3, 7, 99, 101, 259, 260, 1000)) {
            val parts = refuseShakeDurations(total, percents)
            assertEquals(total, parts.sum(), "a $total ms refuse shakes for $total ms: $parts")
            assertTrue(parts.all { it >= 0 }, "$parts")
        }
        assertEquals(listOf(52, 78, 65, 65), refuseShakeDurations(260, percents))
    }

    @Test
    fun theDefaultGrammarShakesForItsRefuseDurationAndAReducedOneDoesNot() {
        assertEquals(260L, ConveyGrammar.Default.refuseMillis())
        assertEquals(0L, ConveyGrammar.Default.reduced().refuseMillis(), "reduced motion plays no shake")
    }

    @Test
    fun theYieldLoopRunsOnlyUnderFullMotion() {
        assertNull(yieldLoopPasses(ConveyMotionPolicy.Full), "Full loops until the state changes")
        assertEquals(1, yieldLoopPasses(ConveyMotionPolicy.Economy), "Economy plays one pass")
        assertEquals(0, yieldLoopPasses(ConveyMotionPolicy.Rest), "Rest does not move at all")
    }

    @Test
    fun aSnapYieldMeaningCapsTheLoopAtRest() {
        assertEquals(ConveyMotionPolicy.Full, ConveyGrammar.Default.yieldMaxMotion())
        assertEquals(ConveyMotionPolicy.Rest, ConveyGrammar.Default.reduced().yieldMaxMotion())
        // The ceiling only ever calms: a Full platform under a snap grammar still rests.
        assertEquals(ConveyMotionPolicy.Rest, ConveyMotionPolicy.Full.atMost(ConveyGrammar.Default.reduced().yieldMaxMotion()))
    }

    @Test
    fun everyOfferIsEmployedWithoutItsCallerTypingAJob() {
        for (canInterrupt in listOf(false, true)) {
            val findings = mutableListOf<String>()
            val registry = ConveyEmploymentRegistry(onViolation = { findings += it })
            val id = Any()
            registry.register(id, conveyOfferJobs(canInterrupt), ambient = false, derived = setOf(ConveyJob.Invite))
            assertEquals(emptyList(), findings, "an offer (interrupt: $canInterrupt) must not be reported")
            val credited = registry.creditedJobs(id)!!
            assertTrue(credited.size >= 4, "$credited")
            assertTrue(ConveyJob.Invite in credited)
            assertEquals(canInterrupt, ConveyJob.Interrupt in credited)
        }
    }

    @Test
    fun anOfferDeclaresNoDerivedJobByHand() {
        val derivedOnly = setOf(ConveyJob.Invite, ConveyJob.Locate, ConveyJob.Identify, ConveyJob.Receive)
        assertTrue(conveyOfferJobs(canInterrupt = true).none { it in derivedOnly })
    }

    @Test
    fun theOriginRegistryForgetsTheLeastRecentlyLaidOutOriginPastItsCapacity() {
        val registry = ConveyOriginRegistry(capacity = 2)
        val a = Rect(0f, 0f, 1f, 1f)
        val b = Rect(0f, 0f, 2f, 2f)
        val c = Rect(0f, 0f, 3f, 3f)
        registry.register("a", a)
        registry.register("b", b)
        registry.register("a", a) // laid out again: now the newest
        registry.register("c", c)
        assertEquals(2, registry.size)
        assertEquals(a, registry.boundsFor("a"), "a re-laid-out origin is kept")
        assertNull(registry.boundsFor("b"), "the least recently laid-out origin is forgotten")
        assertEquals(c, registry.boundsFor("c"))
    }

    @Test
    fun theOriginRegistryKeepsAnOriginAfterItsElementIsGoneAndUpdatesItsBounds() {
        val registry = ConveyOriginRegistry()
        registry.register("row", Rect(0f, 0f, 10f, 10f))
        registry.register("row", Rect(0f, 20f, 10f, 30f))
        assertEquals(1, registry.size)
        assertEquals(Rect(0f, 20f, 10f, 30f), registry.boundsFor("row"))
    }

    @Test
    fun anOriginRegistryNeedsRoomForOneOrigin() {
        assertFailsWith<IllegalArgumentException> { ConveyOriginRegistry(capacity = 0) }
    }
}
