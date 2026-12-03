package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The no-handler paths against the real desktop [defaultViolationHandler], which writes to stderr.
 * They live here because Android's actual calls `android.util.Log`, which is not mocked when
 * `commonTest` runs as a host test.
 *
 * The old default threw on desktop, wasmJs and iOS (and on a debuggable Android build), so a
 * design finding could crash a shipped app; these pin that it no longer does.
 */
class ConveyWeightRegistryDesktopTest {

    @Test
    fun theDefaultHandlerReportsAHeroContestWithoutThrowing() {
        val registry = ConveyWeightRegistry()
        registry.register(id = "checkout", weight = ConveyWeight.Heroic, placed = true)
        registry.register(id = "banner", weight = ConveyWeight.Heroic, placed = true)

        assertTrue(registry.reportHeroContest())
    }

    @Test
    fun theDefaultEmploymentHandlerReportsWithoutThrowing() {
        val registry = ConveyEmploymentRegistry()

        registry.register("label", declared = setOf(ConveyJob.Report), ambient = false)

        assertEquals(1, registry.underEmployedCount)
    }

    @Test
    fun theDefaultHandlerLogsAndReturns() {
        defaultViolationHandler()("a finding")
    }

    @Test
    fun strictWithNoSinkLogsThenThrows() {
        val handler = conveyViolationHandler({ null }, strict = true)

        val failure = assertFailsWith<ConveyViolationException> { handler("two titles") }

        assertContains(failure.message ?: "", "two titles")
    }

    @Test
    fun nonStrictWithNoSinkNeverThrows() {
        conveyViolationHandler({ null }, strict = false)("one")
    }
}
