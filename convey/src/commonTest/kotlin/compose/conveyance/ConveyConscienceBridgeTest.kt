package compose.conveyance

import com.hereliesaz.conveyance.ActEmphasis
import com.hereliesaz.conveyance.ActId
import com.hereliesaz.conveyance.Audit
import com.hereliesaz.conveyance.AuditElement
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Job
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConveyConscienceBridgeTest {

    @Test
    fun cleanSurfacePassesAssertConveySurfaceClean() {
        val frame = conveyAuditFrame(
            surface = "invoices",
            elements = listOf(
                AuditElement(
                    id = ElementId("invoice.send"),
                    left = 0f,
                    top = 0f,
                    width = 120f,
                    height = 48f,
                    visible = true,
                    act = ActId("invoice.send"),
                    emphasis = ActEmphasis.Heroic,
                    jobs = setOf(Job.Invite, Job.Report, Job.Progress, Job.Confirm),
                ),
            ),
        )
        val findings = assertConveySurfaceClean(frame)
        assertTrue(findings.isEmpty())
    }

    @Test
    fun ambientElementOfferingActFailsAssertConveySurfaceClean() {
        val frame = conveyAuditFrame(
            surface = "broken",
            elements = listOf(
                AuditElement(
                    id = ElementId("bg.action"),
                    left = 0f,
                    top = 0f,
                    width = 120f,
                    height = 48f,
                    visible = true,
                    act = ActId("bg.action"),
                    emphasis = ActEmphasis.Supporting,
                    jobs = setOf(Job.Invite),
                    ambient = true,
                ),
            ),
        )
        assertFailsWith<AssertionError> {
            assertConveySurfaceClean(frame)
        }
    }

    @Test
    fun twoHeroicsEmitWarningWithoutBlocking() {
        val frame = conveyAuditFrame(
            surface = "contested",
            elements = listOf(
                AuditElement(
                    id = ElementId("a"),
                    left = 0f, top = 0f, width = 100f, height = 40f,
                    visible = true,
                    act = ActId("a"),
                    emphasis = ActEmphasis.Heroic,
                    jobs = setOf(Job.Invite, Job.Report, Job.Progress, Job.Confirm),
                ),
                AuditElement(
                    id = ElementId("b"),
                    left = 0f, top = 50f, width = 100f, height = 40f,
                    visible = true,
                    act = ActId("b"),
                    emphasis = ActEmphasis.Heroic,
                    jobs = setOf(Job.Invite, Job.Report, Job.Progress, Job.Confirm),
                ),
            ),
        )
        val findings = assertConveySurfaceClean(frame)
        assertTrue(findings.any { it.audit == Audit.HeroOfTheHill })
    }

    @Test
    fun allTwelveConveyJobsMapToCoreJobs() {
        assertEquals(12, ConveyJob.entries.map { it.toCoreJob() }.toSet().size)
    }
}
