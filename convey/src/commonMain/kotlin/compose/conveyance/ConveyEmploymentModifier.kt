package compose.conveyance

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.debugInspectorInfo
import androidx.compose.ui.semantics.semantics

/**
 * The [ConveyEmploymentRegistry] of the nearest [ConveySystem], or null outside one. Public so a
 * consumer can read [ConveyEmploymentRegistry.snapshot] for its own debug UI or logging. There is
 * no shared fallback: without a [ConveySystem] declarations are not tracked.
 */
val LocalConveyEmploymentRegistry: ProvidableCompositionLocal<ConveyEmploymentRegistry?> =
    staticCompositionLocalOf { null }

/**
 * Employment (`employment.four-jobs`): a working element does at least four distinct jobs
 * ([ConveyJob]), and an element that cannot name four is merged with a neighbour or deleted. This
 * is resourceful minimalism made checkable, the same way [conveyWeight] makes emphasis checkable.
 *
 * Declare the jobs the library cannot see: [ConveyJob.Progress], [ConveyJob.Report],
 * [ConveyJob.Group], [ConveyJob.Separate], [ConveyJob.Warn], [ConveyJob.Confirm],
 * [ConveyJob.Navigate] and [ConveyJob.Interrupt]. [ConveyJob.Invite], [ConveyJob.Locate],
 * [ConveyJob.Identify] and [ConveyJob.Receive] are derived, credited only by a component that can
 * prove them, so declaring one here credits nothing and is reported. Padding the list with jobs
 * the element does not do is the wrong response to a short list; the right one is to redesign it.
 *
 * ```kotlin
 * Icon(
 *     modifier = Modifier.conveyEmployment(
 *         ConveyJob.Progress, ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Interrupt,
 *     ),
 *     ...
 * )
 * ```
 *
 * An element that is honestly not operational, such as ground, texture or ornament, declares
 * itself [ambient] and declares no jobs. Ambient has no budget; the check is that it tells the
 * truth, so an ambient element that also declares jobs is reported as contradicting itself.
 *
 * ```kotlin
 * Spacer(Modifier.conveyEmployment(ambient = true))
 * ```
 *
 * Findings go to the surrounding [ConveySystem]'s violation handler when the declaration is made.
 *
 * @param jobs What this element does, from the declarable jobs above.
 * @param ambient Declares this element not operational.
 */
fun Modifier.conveyEmployment(
    vararg jobs: ConveyJob,
    ambient: Boolean = false,
): Modifier = conveyEmploymentOf(declared = jobs.toSet(), derived = emptySet(), ambient = ambient)

/** The form components use: [derived] are the jobs the component can prove, credited without being typed. */
internal fun Modifier.conveyEmploymentOf(
    declared: Set<ConveyJob>,
    derived: Set<ConveyJob>,
    ambient: Boolean,
): Modifier = composed(
    inspectorInfo = debugInspectorInfo {
        name = "conveyEmployment"
        properties["declared"] = declared
        properties["derived"] = derived
        properties["ambient"] = ambient
    }
) {
    val registry = LocalConveyEmploymentRegistry.current
    val id = remember { Any() }
    // Withdrawal comes first and is keyed on the registry alone, so a declaration that is
    // reported by a throwing handler is still withdrawn when the element leaves.
    DisposableEffect(registry) { onDispose { registry?.unregister(id) } }
    DisposableEffect(registry, declared, derived, ambient) {
        registry?.register(id, declared, ambient, derived)
        onDispose { }
    }
    // Said on the element itself, where ConveyJobWitness can hold it against what the element does.
    val claim = remember(id, declared, derived, ambient) {
        ConveyEmploymentClaim(id, declared.filterNot { it.isDerived }.toSet() + derived, ambient)
    }
    this.semantics { this[ConveyEmploymentKey] = claim }
}

/** Publishes [jobs] as being done right now by the mechanism this is part of. See [ConveyJobEvidenceKey]. */
internal fun Modifier.conveyJobEvidence(jobs: Set<ConveyJob>): Modifier =
    if (jobs.isEmpty()) this else semantics { this[ConveyJobEvidenceKey] = jobs }
