package compose.conveyance

import androidx.compose.runtime.Stable
import androidx.compose.ui.semantics.AccessibilityAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.getOrNull

/*
 * What an element does, read off the element.
 *
 * ConveyEmploymentRegistry counts what an element says it does. A list is cheap to type, so this
 * file checks it against the one description of the element that a person can actually be given: its
 * semantics tree. What an element offers, says, groups and lets you stop is all in there, and an
 * element that claims a job nobody can find it doing is not employed, it is well-spoken.
 */

/**
 * What an element says it does, as [conveyEmployment] publishes it on the element's own semantics node.
 *
 * @property id The declaration's identity, stable for as long as the element is composed.
 */
class ConveyEmploymentClaim internal constructor(val id: Any, val jobs: Set<ConveyJob>, val ambient: Boolean)

/** The [ConveyEmploymentClaim] of an element that called [conveyEmployment]. Never merged into its parent's. */
val ConveyEmploymentKey: SemanticsPropertyKey<ConveyEmploymentClaim> =
    SemanticsPropertyKey("ConveyEmployment", mergePolicy = { own, _ -> own })

/**
 * Jobs this library's own machinery is doing at this moment, for the ones the platform's semantics have no
 * word for. Published by the machinery (the state engine while it yields, refuses or settles), never by
 * a caller, so it is evidence and not another claim.
 */
internal val ConveyJobEvidenceKey: SemanticsPropertyKey<Set<ConveyJob>> =
    SemanticsPropertyKey("ConveyJobEvidence", mergePolicy = { own, child -> own.orEmpty() + child })

/** The jobs an element is seen doing whenever it is on screen, so their absence is already a contradiction. */
val ConveyStandingJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Report, ConveyJob.Identify)

/** The jobs an element does only at times (an empty collection groups nothing yet): proven once seen, unproven until then. */
val ConveyOccasionalJobs: Set<ConveyJob> =
    setOf(ConveyJob.Group, ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Warn, ConveyJob.Interrupt)

/**
 * The jobs [node] is doing now, read from its subtree. Pass a node of the *unmerged* tree. An element
 * inside it that has declared its own employment keeps its own evidence, and counts here only as
 * something grouped.
 *
 * `Separate`, `Locate`, `Navigate` and `Receive` are about where things are and where a person ends
 * up; one tree cannot show them, so they are never returned and never held against an element.
 */
fun conveyObservedJobs(node: SemanticsNode): Set<ConveyJob> {
    val out = mutableSetOf<ConveyJob>()
    var parts = 0
    fun visit(at: SemanticsNode, root: Boolean) {
        val config = at.config
        if (!root) {
            if (config.any { (key, _) -> key != ConveyEmploymentKey && key != ConveyJobEvidenceKey }) parts++
            if (ConveyEmploymentKey in config) return
        }
        out += config.observedJobs()
        at.children.forEach { visit(it, root = false) }
    }
    visit(node, root = true)
    if (parts >= 2) out += ConveyJob.Group
    return out
}

private val InvitingActions: List<SemanticsPropertyKey<out AccessibilityAction<*>>> = listOf(
    SemanticsActions.OnClick, SemanticsActions.OnLongClick, SemanticsActions.SetText, SemanticsActions.SetProgress,
    SemanticsActions.Expand, SemanticsActions.Collapse,
)

private fun SemanticsConfiguration.observedJobs(): Set<ConveyJob> = buildSet {
    val invites = InvitingActions.any { it in this@observedJobs } ||
        getOrNull(SemanticsActions.CustomActions).orEmpty().isNotEmpty()
    if (invites) add(ConveyJob.Invite)

    val text = getOrNull(SemanticsProperties.Text).orEmpty().any { it.isNotBlank() }
    val named = text || getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it.isNotBlank() }
    if (named) add(ConveyJob.Identify)

    val progress = getOrNull(SemanticsProperties.ProgressBarRangeInfo)
    val states = SemanticsProperties.StateDescription in this@observedJobs ||
        SemanticsProperties.ToggleableState in this@observedJobs ||
        SemanticsProperties.Selected in this@observedJobs ||
        SemanticsProperties.EditableText in this@observedJobs ||
        SemanticsProperties.LiveRegion in this@observedJobs ||
        SemanticsProperties.Error in this@observedJobs ||
        progress != null
    // Words on something you press say what pressing it does. Words anywhere else say how things are.
    if (states || (text && !invites)) add(ConveyJob.Report)

    if (SemanticsProperties.SelectableGroup in this@observedJobs || SemanticsProperties.CollectionInfo in this@observedJobs) {
        add(ConveyJob.Group)
    }
    // A slider publishes a range too, but a range a person sets is a value and not work under way.
    if (progress != null && SemanticsActions.SetProgress !in this@observedJobs) add(ConveyJob.Progress)
    if (SemanticsProperties.Error in this@observedJobs) add(ConveyJob.Warn)
    if (SemanticsActions.Dismiss in this@observedJobs) add(ConveyJob.Interrupt)
    getOrNull(ConveyJobEvidenceKey)?.let { addAll(it) }
}

/** One element whose claims and conduct differ. */
class ConveyJobFinding internal constructor(
    /** The element's own words, or null when it has none. */
    val element: String?,
    val claimed: Set<ConveyJob>,
    /** Every job it was seen doing, over every observation. */
    val observed: Set<ConveyJob>,
    /** Claimed, of the kind that shows whenever the element does, and never seen. */
    val contradicted: Set<ConveyJob>,
    /** Claimed, and not seen yet: either it never does this, or it was not observed at the right moment. */
    val unproven: Set<ConveyJob>,
    /** It declared itself ambient and offers something to press. */
    val ambientThatWorks: Boolean,
) {
    override fun toString(): String = buildString {
        append("\"").append(element ?: "an element with no words").append("\"")
        if (ambientThatWorks) append(" says it is ambient and can be pressed;")
        if (contradicted.isNotEmpty()) append(" claims ").append(contradicted.joinToString()).append(" and does not do it;")
        if (unproven.isNotEmpty()) append(" claims ").append(unproven.joinToString()).append(" and has not been seen doing it;")
        append(" seen: ").append(observed.joinToString().ifEmpty { "nothing" })
    }
}

/**
 * Watches elements at work. Show it the surface once, or again in each state worth checking
 * ([observe]), then read what did not hold up. In a UI test:
 *
 * ```kotlin
 * val witness = ConveyJobWitness()
 * witness.observe(onRoot(useUnmergedTree = true).fetchSemanticsNode())
 * onNodeWithText("Save").performClick()
 * witness.observe(onRoot(useUnmergedTree = true).fetchSemanticsNode())
 * witness.assertEmployed()
 * ```
 */
@Stable
class ConveyJobWitness {
    private class Record(var claim: ConveyEmploymentClaim, var name: String?) {
        val observed = mutableSetOf<ConveyJob>()
    }

    private val records = LinkedHashMap<Any, Record>()

    /** Reads every element that declares its employment under [root], a node of the unmerged semantics tree. */
    fun observe(root: SemanticsNode) {
        root.config.getOrNull(ConveyEmploymentKey)?.let { claim ->
            val seen = conveyObservedJobs(root)
            val record = records.getOrPut(claim.id) { Record(claim, null) }
            record.claim = claim
            record.name = wordsOf(root) ?: record.name
            record.observed += seen
        }
        root.children.forEach(::observe)
    }

    /** How many elements have been observed. */
    val size: Int get() = records.size

    /** Every element that claims something it was not seen doing, or that works while declared ambient. */
    val findings: List<ConveyJobFinding>
        get() = records.values.map { record ->
            ConveyJobFinding(
                element = record.name,
                claimed = record.claim.jobs,
                observed = record.observed.toSet(),
                contradicted = (record.claim.jobs intersect ConveyStandingJobs) - record.observed,
                unproven = (record.claim.jobs intersect ConveyOccasionalJobs) - record.observed,
                ambientThatWorks = record.claim.ambient && ConveyJob.Invite in record.observed,
            )
        }.filter { it.contradicted.isNotEmpty() || it.unproven.isNotEmpty() || it.ambientThatWorks }

    /**
     * Throws [AssertionError] when an element was contradicted by what it did: a standing job
     * ([ConveyStandingJobs]) it was not doing, or an ambient element that can be pressed. With [strict],
     * an occasional job ([ConveyOccasionalJobs]) never seen fails too; use it once every state has been observed.
     */
    fun assertEmployed(strict: Boolean = false) {
        val failed = findings.filter { it.contradicted.isNotEmpty() || it.ambientThatWorks || strict }
        if (failed.isNotEmpty()) {
            throw AssertionError("CONVEY EMPLOYMENT VIOLATION: claimed, and not done:\n" + failed.joinToString("\n") { "  $it" })
        }
    }

    private fun wordsOf(node: SemanticsNode): String? {
        val config = node.config
        val own = config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull { it.isNotBlank() }
            ?: config.getOrNull(SemanticsProperties.Text)?.firstOrNull { it.isNotBlank() }?.text
            ?: config.getOrNull(SemanticsProperties.TestTag)
        return own ?: node.children.firstNotNullOfOrNull(::wordsOf)
    }
}
