package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Explicit handlers throughout: see ConveyWeightRegistryTest.
class ConveyEmploymentRegistryTest {

    private val reports = mutableListOf<String>()

    private fun registry(minimumJobs: Int = 4, enforce: Boolean = true) =
        ConveyEmploymentRegistry(minimumJobs, enforce) { reports += it }

    @Test
    fun anElementWithFourDeclarableJobsIsNotReported() {
        val registry = registry()

        registry.register(
            "icon",
            declared = setOf(ConveyJob.Progress, ConveyJob.Report, ConveyJob.Group, ConveyJob.Separate),
            ambient = false,
        )

        assertEquals(0, registry.underEmployedCount)
        assertTrue(reports.isEmpty(), "$reports")
    }

    @Test
    fun declaringTheDerivedJobsCreditsNothingAndIsReported() {
        val registry = registry()

        registry.register(
            "padded",
            declared = setOf(ConveyJob.Invite, ConveyJob.Locate, ConveyJob.Group, ConveyJob.Separate),
            ambient = false,
        )

        assertEquals(setOf(ConveyJob.Group, ConveyJob.Separate), registry.creditedJobs("padded"))
        assertEquals(1, registry.underEmployedCount)
        assertEquals(2, reports.size)
        assertTrue("Invite, Locate cannot be declared" in reports[0], reports[0])
        assertTrue("earns only 2 job(s)" in reports[1], reports[1])
    }

    @Test
    fun jobsTheLibraryCanProveAreCreditedWithoutBeingTyped() {
        val registry = registry()

        registry.register(
            "fab",
            declared = setOf(ConveyJob.Progress, ConveyJob.Report),
            ambient = false,
            derived = setOf(ConveyJob.Invite, ConveyJob.Locate),
        )

        assertEquals(4, registry.creditedJobs("fab")?.size)
        assertEquals(0, registry.underEmployedCount)
        assertTrue(reports.isEmpty(), "$reports")
    }

    @Test
    fun anElementWithNoJobsIsReportedAsUnderEmployed() {
        val registry = registry()

        registry.register("label", declared = emptySet(), ambient = false)

        assertEquals(1, registry.underEmployedCount)
        assertEquals(1, reports.size)
        assertTrue("earns only 0 job(s)" in reports[0], reports[0])
    }

    @Test
    fun anAmbientElementThatDeclaresJobsIsAmbientThatWorks() {
        val registry = registry()

        registry.register("divider", declared = setOf(ConveyJob.Separate), ambient = true)

        assertEquals(1, registry.ambientThatWorksCount)
        assertEquals(1, reports.size)
        assertTrue("AmbientThatWorks" in reports[0], reports[0])
        assertTrue("declares jobs" in reports[0], reports[0])
    }

    @Test
    fun anAmbientElementThatOffersAnActIsAmbientThatWorks() {
        val registry = registry()

        registry.register("texture", declared = emptySet(), ambient = true, derived = setOf(ConveyJob.Invite))

        assertEquals(1, registry.ambientThatWorksCount)
        assertTrue("offers an Act" in reports.single(), reports.single())
    }

    @Test
    fun anHonestlyAmbientElementIsNeverReported() {
        val registry = registry()

        registry.register("ground", declared = emptySet(), ambient = true)

        assertEquals(1, registry.ambientCount)
        assertEquals(0, registry.ambientThatWorksCount)
        assertEquals(0, registry.underEmployedCount)
        assertTrue(reports.isEmpty(), "$reports")
    }

    @Test
    fun thereIsNoAmbientBudget() {
        val registry = registry()

        repeat(100) { registry.register("ground$it", declared = emptySet(), ambient = true) }

        assertEquals(100, registry.ambientCount)
        assertTrue(reports.isEmpty(), "$reports")
    }

    @Test
    fun minimumJobsIsConfigurable() {
        val registry = registry(minimumJobs = 2)

        registry.register("pair", declared = setOf(ConveyJob.Group, ConveyJob.Separate), ambient = false)

        assertEquals(0, registry.underEmployedCount)
        assertTrue(reports.isEmpty(), "$reports")
    }

    @Test
    fun withEnforcementOffTheCountsAreKeptAndNothingIsReported() {
        val registry = registry(enforce = false)

        registry.register("label", declared = setOf(ConveyJob.Report), ambient = false)

        assertEquals(1, registry.underEmployedCount)
        assertTrue(reports.isEmpty())
    }

    @Test
    fun findingsGoToTheRegistrysOwnHandlerNotToAShared() {
        val other = mutableListOf<String>()
        val a = registry()
        val b = ConveyEmploymentRegistry { other += it }

        a.register("x", declared = emptySet(), ambient = false)

        assertEquals(1, reports.size)
        assertTrue(other.isEmpty())
        assertEquals(0, b.underEmployedCount)
    }

    @Test
    fun unregisteringForgetsTheElement() {
        val registry = registry()
        registry.register("label", declared = setOf(ConveyJob.Report), ambient = false)

        registry.unregister("label")

        assertNull(registry.creditedJobs("label"))
        assertEquals(0, registry.underEmployedCount)
    }

    @Test
    fun theJobListHasTwelveEntriesAndFourOfThemAreDerived() {
        assertEquals(12, ConveyJob.entries.size)
        assertEquals(
            setOf(ConveyJob.Invite, ConveyJob.Locate, ConveyJob.Identify, ConveyJob.Receive),
            ConveyJob.entries.filter { it.isDerived }.toSet(),
        )
    }

    @Test
    fun snapshotReportsTheThreeCounts() {
        val registry = registry(enforce = false)
        registry.register("a", declared = emptySet(), ambient = false)
        registry.register("b", declared = emptySet(), ambient = true)
        registry.register("c", declared = setOf(ConveyJob.Group), ambient = true)

        assertEquals(
            "ConveyEmployment Snapshot:\n" +
                "  Under-employed:      1  (min 4 jobs)\n" +
                "  Ambient:             2\n" +
                "  Ambient but working: 1\n",
            registry.snapshot(),
        )
    }
}
