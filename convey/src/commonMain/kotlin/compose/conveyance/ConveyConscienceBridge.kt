package compose.conveyance

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.AuditElement
import com.hereliesaz.conveyance.AuditFrame
import com.hereliesaz.conveyance.Census
import com.hereliesaz.conveyance.Conscience
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Finding
import com.hereliesaz.conveyance.Job
import com.hereliesaz.conveyance.Severity
import compose.conveyance.foundation.ConveyActRegistry
import compose.conveyance.foundation.ConveyEscortRegistry

/*
 * Bridges convey's live registries (`ConveyActRegistry`, `ConveyEmploymentRegistry`,
 * `ConveyWeightRegistry`, `ConveyEscortRegistry`) directly into conveyance-core's `Conscience`
 * and `Census` (`conscience.relational`, `census.chrome-per-act`, `conscience.tiers`).
 *
 * Nothing here duplicates core's audit rules: this file converts convey's live state into an
 * `AuditFrame` so `Conscience.audit(frame)` and `Conscience.blocks(findings)` run unmodified.
 */

/** Maps a convey [ConveyJob] onto conveyance-core's [Job]. */
fun ConveyJob.toCoreJob(): Job = when (this) {
    ConveyJob.Invite -> Job.Invite
    ConveyJob.Report -> Job.Report
    ConveyJob.Locate -> Job.Locate
    ConveyJob.Identify -> Job.Identify
    ConveyJob.Group -> Job.Group
    ConveyJob.Separate -> Job.Separate
    ConveyJob.Progress -> Job.Progress
    ConveyJob.Confirm -> Job.Confirm
    ConveyJob.Warn -> Job.Warn
    ConveyJob.Navigate -> Job.Navigate
    ConveyJob.Interrupt -> Job.Interrupt
    ConveyJob.Receive -> Job.Receive
}

/**
 * Builds a conveyance-core [AuditFrame] from a list of live [AuditElement]s and optional
 * [gateAddresses], computing the matching [Census] counts automatically.
 */
fun conveyAuditFrame(
    surface: String,
    elements: List<AuditElement>,
    gateAddresses: Set<ElementId> = emptySet(),
): AuditFrame {
    val visible = elements.filter { it.visible }
    val offering = elements.filter { it.act != null }
    val reachable = visible.count { it.act != null }
    val ambient = elements.count { it.ambient }
    val content = elements.count { !it.ambient && it.act == null && (Job.Identify in it.jobs || Job.Report in it.jobs) }
    val census = Census(
        acts = offering.size,
        reachable = reachable,
        elements = elements.size,
        inviting = offering.size,
        content = content,
        ambient = ambient,
    )
    return AuditFrame(
        surface = surface,
        census = census,
        elements = elements,
        gateAddresses = gateAddresses,
    )
}

/**
 * Snapshots a [ConveyActRegistry] into an [AuditFrame] ready for [Conscience.audit].
 *
 * With [escorts], every gate of every act on the surface is audited: one whose location is marked there
 * counts as composed, and one that is marked nowhere is a dead end.
 */
fun ConveyActRegistry.toAuditFrame(
    surface: String,
    gateAddresses: Set<ElementId> = emptySet(),
    escorts: ConveyEscortRegistry? = null,
): AuditFrame {
    val addresses = if (escorts == null) gateAddresses else gateAddresses + entries.flatMap { it.act.requires }.map { it.livesAt }
    val locations = addresses.filter { escorts?.hasLocation(it.value) == true }.map {
        AuditElement(id = it, left = 0f, top = 0f, width = 0f, height = 0f, visible = true, ambient = true)
    }
    val elements = locations + entries.map { entry ->
        val b = entry.bounds
        val act: Act = entry.act
        AuditElement(
            id = ElementId(act.id.value),
            left = b?.left ?: 0f,
            top = b?.top ?: 0f,
            width = b?.width ?: 0f,
            height = b?.height ?: 0f,
            visible = b != null && b.width > 0f && b.height > 0f,
            act = act.id,
            emphasis = act.emphasis,
            jobs = entry.jobs.mapTo(mutableSetOf()) { it.toCoreJob() },
            ambient = false,
        )
    }
    return conveyAuditFrame(surface = surface, elements = elements, gateAddresses = addresses)
}

/**
 * Runs conveyance-core's [Conscience.audit] on [frame] and throws [AssertionError] if any proven
 * [Severity.Error] finding is present (`Conscience.blocks(findings)`). Warnings are returned so
 * tests can inspect or log them without failing on inferences (`conscience.tiers`).
 */
fun assertConveySurfaceClean(frame: AuditFrame): List<Finding> {
    val findings = Conscience.audit(frame)
    if (Conscience.blocks(findings)) {
        val errors = findings.filter { it.severity == Severity.Error }
            .joinToString("\n") { it.toString() }
        throw AssertionError("Conscience found blocking error(s) on '${frame.surface}':\n$errors")
    }
    return findings
}
