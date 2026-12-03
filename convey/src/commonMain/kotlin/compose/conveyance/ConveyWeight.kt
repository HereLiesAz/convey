package compose.conveyance

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf

/**
 * How much a surface leans on an Act: the Conveyance framework's five-level emphasis outline
 * (`emphasis.ladder`). The levels are functional, not visual: emphasis is not colour, size or an
 * animation preset, and a product decides how a resolved level looks.
 *
 * The one structural rule is that a screen presents at most one [Heroic] element, because a title
 * is only a title when it is singular (`emphasis.hero-of-the-hill`). Nothing else is rationed:
 * fifty [Primary] elements are a design smell, not something the library crashes on
 * (`emphasis.no-quota`). When two visible elements declare [Heroic] the outline resolves one rung
 * lower, every level at once, and the conflict is reported once through the surface's violation
 * handler (see [ConveyWeightRegistry.resolvedWeight] and [ConveySystem]). What a developer declared is never
 * rewritten: styling that follows emphasis should read the resolved level
 * ([ConveyWeightClaim.resolved]).
 *
 * "Ghost" no longer names a level. In Conveyance it means only a destroyed item's reversible
 * residue, which is [compose.conveyance.foundation.ConveyReversal]; an element that is decorative
 * or inert is [Supporting], and an element that is not operational at all declares
 * `conveyEmployment(ambient = true)`.
 */
enum class ConveyWeight {
    /** The title-level Act. At most one visible per screen; a second visible one demotes the whole outline. */
    Heroic,

    /** The leading Act. */
    Primary,

    /** The next level down. */
    Secondary,

    /** The next level down again. */
    Tertiary,

    /** The lowest level and the demotion floor. */
    Supporting;

    /** One rung down the ladder. [Supporting] is the floor and stays where it is. */
    fun demoted(): ConveyWeight = ConveyWeight.entries[minOf(ordinal + 1, ConveyWeight.entries.lastIndex)]

    companion object {
        @Deprecated("Renamed to Heroic.", ReplaceWith("ConveyWeight.Heroic"))
        val Hero: ConveyWeight get() = Heroic

        @Deprecated(
            "The Ghost tier is gone: Ghost now means only destruction residue (ConveyReversal). " +
                "A decorative or inert element is Supporting.",
            ReplaceWith("ConveyWeight.Supporting"),
        )
        val Ghost: ConveyWeight get() = Supporting
    }
}

/**
 * Tracks the [ConveyWeight] claims inside one [ConveySystem]. Nothing is shared across systems:
 * [LocalConveyWeightRegistry] is null outside one.
 *
 * Only elements that are composed *and* placed on screen count, so the frame in which an exiting
 * and an entering screen both hold a Heroic element is not yet a contest. The outline resolves
 * (see [resolvedWeight]) the moment two placed elements claim [ConveyWeight.Heroic]; the
 * *report* waits, see [reportHeroContest].
 *
 * @param enforce whether a contest is reported at all. The outline resolves either way. Turn this
 *   off only while migrating a surface.
 * @param onViolation where a report goes. [ConveySystem] points it at its own handler.
 */
@Stable
class ConveyWeightRegistry(
    var enforce: Boolean = true,
    var onViolation: (String) -> Unit = defaultViolationHandler(),
) {
    private class Entry(val declared: ConveyWeight, val placed: Boolean)

    private val entries = mutableStateMapOf<Any, Entry>()

    /** Whether the current contest has been reported; cleared as soon as the contest ends. */
    private var contestReported = false

    internal fun register(id: Any, weight: ConveyWeight, placed: Boolean? = null) {
        entries[id] = Entry(weight, placed ?: entries[id]?.placed ?: false)
        endContestIfResolved()
    }

    internal fun setPlaced(id: Any, placed: Boolean) {
        val entry = entries[id] ?: return
        if (entry.placed == placed) return
        entries[id] = Entry(entry.declared, placed)
        endContestIfResolved()
    }

    internal fun unregister(id: Any) {
        entries.remove(id)
        endContestIfResolved()
    }

    private fun endContestIfResolved() {
        if (!heroConflict) contestReported = false
    }

    /** What the developer declared for [id], unchanged by any contest. Null when [id] is not registered. */
    fun declaredWeight(id: Any): ConveyWeight? = entries[id]?.declared

    /**
     * The level [id] can present now: its declaration, or one rung lower for every placed element
     * while [heroConflict] holds (`emphasis.hero-of-the-hill`). Null when [id] is not registered.
     */
    fun resolvedWeight(id: Any): ConveyWeight? {
        val entry = entries[id] ?: return null
        return if (heroConflict && entry.placed) entry.declared.demoted() else entry.declared
    }

    /** How many placed elements declared [weight], before any demotion. */
    fun countOf(weight: ConveyWeight): Int = entries.values.count { it.placed && it.declared == weight }

    val heroicCount: Int get() = countOf(ConveyWeight.Heroic)
    val primaryCount: Int get() = countOf(ConveyWeight.Primary)
    val secondaryCount: Int get() = countOf(ConveyWeight.Secondary)
    val tertiaryCount: Int get() = countOf(ConveyWeight.Tertiary)
    val supportingCount: Int get() = countOf(ConveyWeight.Supporting)

    /** True while two or more placed elements declare [ConveyWeight.Heroic]. */
    val heroConflict: Boolean get() = heroicCount > 1

    @Deprecated("Renamed to heroicCount.", ReplaceWith("heroicCount"))
    val heroCount: Int get() = heroicCount

    @Deprecated("The Ghost tier is gone; decorative elements are Supporting.", ReplaceWith("supportingCount"))
    val ghostCount: Int get() = supportingCount

    /**
     * Reports the current Heroic contest through [onViolation], once per contest. Returns whether
     * it reported. Reporting again needs the contest to end and a new one to begin, so the third
     * element to register is never blamed for the first two.
     *
     * [ConveySystem] calls this after a contest has outlasted a settling window; call it yourself
     * only for a registry you provide without one. The contest is marked reported *before* the
     * handler runs, so a handler that throws leaves the registry usable and is not called again
     * for the same contest.
     */
    fun reportHeroContest(): Boolean {
        if (!enforce || !heroConflict || contestReported) return false
        contestReported = true
        onViolation(
            "CONVEY HIERARCHY VIOLATION (HeroOfTheHill): $heroicCount Heroic elements are on screen together.\n" +
                "A surface with two titles has no title. The outline now resolves one rung lower " +
                "(Heroic -> Primary -> Secondary -> Tertiary -> Supporting) until one of them stops " +
                "claiming it. Declare the level that actually describes each element.\n" +
                "Heroic answers: 'What is the single most important thing here?'"
        )
        return true
    }

    fun snapshot(): String = buildString {
        appendLine("ConveyWeight Snapshot:")
        appendLine("  Heroic:     $heroicCount  (at most 1)")
        appendLine("  Primary:    $primaryCount")
        appendLine("  Secondary:  $secondaryCount")
        appendLine("  Tertiary:   $tertiaryCount")
        appendLine("  Supporting: $supportingCount")
        if (heroConflict) appendLine("  HeroOfTheHill: outline resolved one rung lower.")
    }

    internal companion object {
        /** How long a contest must last before it is reported; longer than any screen transition. */
        const val SETTLE_MILLIS = 1000L
    }
}
