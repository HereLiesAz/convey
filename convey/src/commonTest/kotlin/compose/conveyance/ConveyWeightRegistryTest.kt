package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Every registry here passes an explicit handler: the platform default logs through android.util.Log
// on Android, which is not mocked in this source set when it runs as a host test.
class ConveyWeightRegistryTest {

    private val reports = mutableListOf<String>()

    private fun registry() = ConveyWeightRegistry(onViolation = { reports += it })

    private fun ConveyWeightRegistry.place(id: Any, weight: ConveyWeight) = register(id, weight, placed = true)

    @Test
    fun thereIsNoQuotaOnAnyLevelButHeroic() {
        val registry = registry()
        repeat(50) { registry.place("primary$it", ConveyWeight.Primary) }
        repeat(20) { registry.place("secondary$it", ConveyWeight.Secondary) }

        assertEquals(50, registry.primaryCount)
        assertFalse(registry.heroConflict)
        assertFalse(registry.reportHeroContest())
        assertTrue(reports.isEmpty(), "fifty Primaries must not be reported: $reports")
    }

    @Test
    fun aSecondPlacedHeroicIsAContestAndIsReported() {
        val registry = registry()
        registry.place("checkout", ConveyWeight.Heroic)
        registry.place("banner", ConveyWeight.Heroic)

        assertTrue(registry.heroConflict)
        assertTrue(registry.reportHeroContest())
        assertEquals(1, reports.size)
        assertTrue("HeroOfTheHill" in reports[0], reports[0])
        assertTrue("2 Heroic elements" in reports[0], reports[0])
    }

    @Test
    fun aContestResolvesTheWholeOutlineOneRungLowerButDeclarationsAreUntouched() {
        val registry = registry()
        registry.place("a", ConveyWeight.Heroic)
        registry.place("b", ConveyWeight.Heroic)
        registry.place("c", ConveyWeight.Primary)
        registry.place("d", ConveyWeight.Supporting)

        assertEquals(ConveyWeight.Primary, registry.resolvedWeight("a"))
        assertEquals(ConveyWeight.Primary, registry.resolvedWeight("b"))
        assertEquals(ConveyWeight.Secondary, registry.resolvedWeight("c"))
        assertEquals(ConveyWeight.Supporting, registry.resolvedWeight("d"), "the ladder floors at Supporting")
        assertEquals(ConveyWeight.Heroic, registry.declaredWeight("a"))
        assertEquals(ConveyWeight.Primary, registry.declaredWeight("c"))
    }

    @Test
    fun theOutlineRecoversWhenTheContestEnds() {
        val registry = registry()
        registry.place("a", ConveyWeight.Heroic)
        registry.place("b", ConveyWeight.Heroic)
        registry.place("c", ConveyWeight.Primary)

        registry.unregister("b")

        assertEquals(ConveyWeight.Heroic, registry.resolvedWeight("a"))
        assertEquals(ConveyWeight.Primary, registry.resolvedWeight("c"))
    }

    @Test
    fun anElementThatIsNotOnScreenDoesNotContest() {
        val registry = registry()
        registry.place("visible", ConveyWeight.Heroic)
        registry.register("offscreen", ConveyWeight.Heroic)

        assertEquals(1, registry.heroicCount)
        assertFalse(registry.heroConflict)

        registry.setPlaced("offscreen", true)
        assertTrue(registry.heroConflict)

        registry.setPlaced("offscreen", false)
        assertFalse(registry.heroConflict)
    }

    @Test
    fun changingAWeightKeepsWhetherTheElementIsPlaced() {
        val registry = registry()
        registry.place("a", ConveyWeight.Primary)
        registry.place("b", ConveyWeight.Heroic)

        registry.register("a", ConveyWeight.Heroic)

        assertTrue(registry.heroConflict, "re-registering must not silently unplace the element")
    }

    @Test
    fun aContestIsReportedOncePerContestNotOncePerRegistration() {
        val registry = registry()
        registry.place("a", ConveyWeight.Heroic)
        registry.place("b", ConveyWeight.Heroic)
        assertTrue(registry.reportHeroContest())

        registry.place("c", ConveyWeight.Heroic)
        assertFalse(registry.reportHeroContest(), "a third claimant must not be blamed for the first two")
        assertEquals(1, reports.size)

        registry.unregister("b")
        registry.unregister("c")
        registry.place("d", ConveyWeight.Heroic)
        assertTrue(registry.reportHeroContest(), "a new contest after the first ended is reported again")
        assertEquals(2, reports.size)
    }

    @Test
    fun aHandlerThatThrowsLeavesTheRegistryUsableAndIsNotCalledAgainForTheSameContest() {
        var calls = 0
        val registry = ConveyWeightRegistry(onViolation = { calls++; throw IllegalStateException("strict") })
        registry.place("a", ConveyWeight.Heroic)
        registry.place("b", ConveyWeight.Heroic)

        assertFailsWith<IllegalStateException> { registry.reportHeroContest() }
        assertFalse(registry.reportHeroContest())

        assertEquals(1, calls)
        assertEquals(ConveyWeight.Primary, registry.resolvedWeight("a"))
        registry.unregister("a")
        assertEquals(ConveyWeight.Heroic, registry.resolvedWeight("b"))
    }

    @Test
    fun withEnforcementOffTheOutlineStillResolvesButNothingIsReported() {
        val registry = ConveyWeightRegistry(enforce = false, onViolation = { reports += it })
        registry.place("a", ConveyWeight.Heroic)
        registry.place("b", ConveyWeight.Heroic)

        assertFalse(registry.reportHeroContest())
        assertTrue(reports.isEmpty())
        assertEquals(ConveyWeight.Primary, registry.resolvedWeight("a"))
    }

    @Test
    fun anUnknownIdHasNoWeight() {
        val registry = registry()
        assertNull(registry.declaredWeight("nobody"))
        assertNull(registry.resolvedWeight("nobody"))
    }

    @Test
    fun theLadderStepsDownOneRungAndFloorsAtSupporting() {
        assertEquals(ConveyWeight.Primary, ConveyWeight.Heroic.demoted())
        assertEquals(ConveyWeight.Secondary, ConveyWeight.Primary.demoted())
        assertEquals(ConveyWeight.Tertiary, ConveyWeight.Secondary.demoted())
        assertEquals(ConveyWeight.Supporting, ConveyWeight.Tertiary.demoted())
        assertEquals(ConveyWeight.Supporting, ConveyWeight.Supporting.demoted())
        assertEquals(5, ConveyWeight.entries.size)
    }

    @Test
    fun snapshotListsEveryLevelAndFlagsAContest() {
        val registry = registry()
        registry.place("a", ConveyWeight.Heroic)
        registry.place("b", ConveyWeight.Tertiary)

        assertEquals(
            "ConveyWeight Snapshot:\n" +
                "  Heroic:     1  (at most 1)\n" +
                "  Primary:    0\n" +
                "  Secondary:  0\n" +
                "  Tertiary:   1\n" +
                "  Supporting: 0\n",
            registry.snapshot(),
        )

        registry.place("c", ConveyWeight.Heroic)
        assertTrue("HeroOfTheHill" in registry.snapshot())
    }

    @Test
    @Suppress("DEPRECATION")
    fun theOldNamesStillResolve() {
        val registry = registry()
        registry.place("a", ConveyWeight.Heroic)
        registry.place("b", ConveyWeight.Supporting)

        assertEquals(ConveyWeight.Heroic, ConveyWeight.Hero)
        assertEquals(ConveyWeight.Supporting, ConveyWeight.Ghost)
        assertEquals(1, registry.heroCount)
        assertEquals(1, registry.ghostCount)
    }

    @Test
    fun strictHandlerThrowsAfterTheSinkHasSeenTheFinding() {
        val seen = mutableListOf<String>()
        val handler = conveyViolationHandler({ { seen += it } }, strict = true)

        val failure = assertFailsWith<ConveyViolationException> { handler("two titles") }

        assertEquals("two titles", failure.message)
        assertEquals(listOf("two titles"), seen)
    }

    @Test
    fun nonStrictHandlerReportsAndNeverThrows() {
        val seen = mutableListOf<String>()
        val handler = conveyViolationHandler({ { seen += it } }, strict = false)

        handler("one")
        handler("two")

        assertEquals(listOf("one", "two"), seen)
    }

    @Test
    fun theSinkIsLookedUpOnEveryCallSoANewLambdaTakesEffect() {
        val first = mutableListOf<String>()
        val second = mutableListOf<String>()
        var current: (String) -> Unit = { first += it }
        val handler = conveyViolationHandler({ current }, strict = false)

        handler("a")
        current = { second += it }
        handler("b")

        assertEquals(listOf("a"), first)
        assertEquals(listOf("b"), second)
    }
}
