package compose.conveyance

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf

/**
 * The jobs an element can do (`employment.jobs`). Twelve, with [Receive] the most recent.
 *
 * Four of them, [Invite], [Locate], [Identify] and [Receive], are *derived*: the library credits
 * them from evidence it can see (an Act's address, an identity token, the place an Act's
 * consequence lands) and declaring one by hand credits nothing (`employment.derivation`). The rest
 * are declared, and are taken as declared, because the library cannot see them.
 */
enum class ConveyJob {
    /** Offers an act. Derived. */
    Invite,

    /** Tells you where you are. Derived. */
    Locate,

    /** Shows work happening. */
    Progress,

    /** Shows current state. */
    Report,

    /** Distinguishes one subject from another. Derived. */
    Identify,

    /** Binds things together. */
    Group,

    /** Marks a boundary. */
    Separate,

    /** Shows risk. */
    Warn,

    /** Shows work completed. */
    Confirm,

    /** Moves you. */
    Navigate,

    /** Stops what it started. */
    Interrupt,

    /** Is where an act's visible consequence lands. Derived. */
    Receive;

    /** True for the jobs only the library may credit; declaring one credits nothing and is reported. */
    val isDerived: Boolean
        get() = this == Invite || this == Locate || this == Identify || this == Receive
}

/**
 * Tracks the [conveyEmployment] declarations inside one [ConveySystem]; nothing is shared across
 * systems ([LocalConveyEmploymentRegistry] is null outside one).
 *
 * A working element earns at least [minimumJobs] distinct jobs (`employment.four-jobs`): the jobs it
 * declares that are not derived, plus the ones the library derived for it. An element that cannot
 * is reported at the moment it registers, once per declaration, through [onViolation]. Padding the
 * list is not a way out: derived jobs declared by hand are reported and credit nothing.
 *
 * An *ambient* element is declared not operational (`employment.ambient`): ground, texture,
 * ornament. It does no jobs, so it carries no minimum, and it has no budget. One that declares jobs
 * or offers an Act is contradicting itself, and that contradiction is reported (`AmbientThatWorks`)
 * instead of the exemption being accepted.
 *
 * @param enforce whether findings are reported. Counts are kept either way.
 */
@Stable
class ConveyEmploymentRegistry(
    val minimumJobs: Int = 4,
    var enforce: Boolean = true,
    var onViolation: (String) -> Unit = defaultViolationHandler(),
) {
    private class Entry(val declared: Set<ConveyJob>, val derived: Set<ConveyJob>, val ambient: Boolean) {
        /** Distinct jobs the element earns: declared ones the library cannot see, plus derived ones. */
        val credited: Set<ConveyJob> = declared.filterNot { it.isDerived }.toSet() + derived

        /** An ambient element that declares jobs or offers an Act is not ambient. */
        val ambientThatWorks: Boolean get() = ambient && (declared.isNotEmpty() || ConveyJob.Invite in derived)
    }

    private val entries = mutableStateMapOf<Any, Entry>()

    /**
     * @param declared what the element's author said it does.
     * @param derived what the library proved for it; only components that know they carry an Act's
     *   address, an identity token or a landing place pass this.
     */
    internal fun register(
        id: Any,
        declared: Set<ConveyJob>,
        ambient: Boolean,
        derived: Set<ConveyJob> = emptySet(),
    ) {
        val entry = Entry(declared, derived, ambient)
        entries[id] = entry
        if (enforce) findings(entry).forEach { onViolation(it) }
    }

    internal fun unregister(id: Any) {
        entries.remove(id)
    }

    /** Every registered element's credited jobs, for tests that compose a component and read what it earned. */
    internal fun creditedByElement(): Map<Any, Set<ConveyJob>> = entries.mapValues { it.value.credited }

    /** The distinct jobs [id] earns, or null when it is not registered. */
    fun creditedJobs(id: Any): Set<ConveyJob>? = entries[id]?.credited

    /** Working elements that earn fewer than [minimumJobs] jobs. */
    val underEmployedCount: Int
        get() = entries.values.count { !it.ambient && it.credited.size < minimumJobs }

    /** Elements declared ambient, including those that contradict it. */
    val ambientCount: Int get() = entries.values.count { it.ambient }

    /** Ambient elements that declare jobs or offer an Act. */
    val ambientThatWorksCount: Int get() = entries.values.count { it.ambientThatWorks }

    private fun findings(entry: Entry): List<String> {
        val out = mutableListOf<String>()
        val handTyped = entry.declared.filter { it.isDerived }
        if (handTyped.isNotEmpty()) {
            out += "CONVEY EMPLOYMENT VIOLATION: ${handTyped.joinToString()} cannot be declared.\n" +
                "Invite, Locate, Identify and Receive are credited only when the library can prove them " +
                "(an Act's address, an identity token, the place an Act's consequence lands); " +
                "declaring them credits nothing. Declare only the jobs the library cannot see."
        }
        if (entry.ambientThatWorks) {
            out += "CONVEY EMPLOYMENT VIOLATION (AmbientThatWorks): an element declared ambient also " +
                "${if (ConveyJob.Invite in entry.derived) "offers an Act" else "declares jobs"} " +
                "(${(entry.declared + entry.derived).joinToString()}).\n" +
                "Ambient means not operational. Either it works, and it declares its jobs without " +
                "ambient = true, or it is ground and declares none."
        } else if (!entry.ambient && entry.credited.size < minimumJobs) {
            out += "CONVEY EMPLOYMENT VIOLATION: element earns only ${entry.credited.size} job(s) " +
                "(min $minimumJobs): ${entry.credited.joinToString()}.\n" +
                "Below $minimumJobs means merge this with its neighbor; none means delete it. " +
                "Padding the list is not the fix: redesign the element, or declare " +
                "conveyEmployment(ambient = true) if it is honestly not operational."
        }
        return out
    }

    fun snapshot(): String = buildString {
        appendLine("ConveyEmployment Snapshot:")
        appendLine("  Under-employed:      $underEmployedCount  (min $minimumJobs jobs)")
        appendLine("  Ambient:             $ambientCount")
        appendLine("  Ambient but working: $ambientThatWorksCount")
    }
}
