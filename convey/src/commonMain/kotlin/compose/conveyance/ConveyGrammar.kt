package compose.conveyance

import androidx.compose.animation.core.*
import androidx.compose.runtime.*

/**
 * A motion vocabulary for a Compose surface.
 *
 * The Conveyance Manifesto says: "Motion is grammar. One meaning per animation signature,
 * used consistently." This class makes that contract structural: not a guideline but a type.
 *
 * You do not pass AnimationSpec to Convey composables. You pass a meaning. The grammar
 * maps meanings to specs and enforces that:
 *
 *   - No two meanings share an animation signature (the same spring parameters, the same tween,
 *     a second snap): [Builder.meaning] rejects the second one, so two meanings are always two
 *     different motions.
 *   - Unknown meanings fail loudly at the point of use, not at the point of render.
 *
 * Every motion the library's own modifiers make is looked up here, so a meaning plays the same
 * everywhere the library uses it. Code that bypasses the grammar with a raw spec is outside this
 * guarantee; the grammar cannot see it.
 *
 * That unknown-meaning rule is not build-type-dependent and not routed through
 * [LocalConveyViolationHandler]: [get] and [entry] call Kotlin's own `error(...)`, so an
 * undeclared meaning throws on every platform and in every build, release included. An
 * animation with no declared meaning has no defined behaviour to fall back to.
 *
 * This is not about aesthetics. It is about legibility. A user who has seen "navigate" once
 * knows what "navigate" means everywhere. That is only possible if "navigate" always moves
 * the same way.
 *
 * Usage (these are [Default]'s own values; a product changes the numbers, not the idea):
 * ```kotlin
 * val grammar = rememberConveyGrammar {
 *     meaning("navigate") { spring(stiffness = 380f, dampingRatio = 0.8f) }
 *     meaning("reveal")   { spring(stiffness = 200f, dampingRatio = 0.88f) }
 *     meaning("confirm")  { spring(stiffness = 600f, dampingRatio = 0.72f) }
 *     meaning("dismiss")  { tween(durationMillis = 180, easing = FastOutLinearInEasing) }
 *     meaning("error")    { snap() } // error states never animate: they demand attention
 * }
 *
 * ConveySystem(grammar = grammar) { ... }
 * ```
 *
 * The library's own modifiers and elements look up `navigate`, `reveal`, `confirm`, `dismiss`,
 * `morph`, `delight`, `refuse`, `yield` and `tell`, so a custom grammar that omits one of them fails
 * the first time something needs it. [Default] also declares `load` and `error`, which nothing in
 * the library requests. To change only a few motions, start from [Default] with `extend` (which
 * adds meanings; it refuses to redeclare one) or declare all nine yourself.
 */
@Stable
class ConveyGrammar private constructor(
    internal val entries: LinkedHashMap<String, GrammarEntry>,
) {
    data class GrammarEntry(
        val meaning: String,
        val spec: AnimationSpec<Float>,
        val description: String,
    )

    /**
     * Retrieve the animation spec for a declared meaning. Fails fast on unknown meanings:
     * throws unconditionally, on every platform and in every build type (not debug-only).
     */
    operator fun get(meaning: String): AnimationSpec<Float> =
        entries[meaning]?.spec ?: error(
            "ConveyGrammar: \"$meaning\" is not in this grammar's vocabulary.\n" +
            "Registered: ${entries.keys.joinToString { "\"$it\"" }}\n" +
            "Every animation in a Convey surface must carry a declared meaning. " +
            "If you need a new motion, add it to your grammar — do not bypass it."
        )

    fun entry(meaning: String): GrammarEntry =
        entries[meaning] ?: error("ConveyGrammar: \"$meaning\" not found.")

    /** All declared meanings. Useful for tooling and audits. */
    val vocabulary: Set<String> get() = entries.keys

    /**
     * Runtime audit: returns a human-readable report of the grammar.
     * Call this and log it. Let the team read it.
     * It should be short. If it isn't, the grammar is too complex.
     */
    fun audit(): String = buildString {
        appendLine("╔══════════════════════════════════")
        appendLine("║ ConveyGrammar — Motion Vocabulary")
        appendLine("╠══════════════════════════════════")
        entries.values.forEach { entry ->
            appendLine("║  ${entry.meaning.padEnd(16)} → ${entry.description}")
        }
        appendLine("╚══════════════════════════════════")
        if (entries.size > MAX_RECOMMENDED_MEANINGS) {
            appendLine("⚠ ${entries.size} motion meanings is a lot. Conveyance favors fewer, more deliberate ones.")
        }
    }

    /**
     * This grammar with every motion's speed multiplied by [speed]: a tween's duration is divided
     * by it, a spring's stiffness is multiplied by its square (stiffness scales with 1/time²), a
     * snap stays a snap. [speed] must be positive; `1f` returns this grammar unchanged.
     *
     * This is the "Motion" lever of `ConveyStyle`: one multiplier over the whole vocabulary, so a
     * product can run its surface faster or slower without touching a single meaning.
     */
    fun scaled(speed: Float): ConveyGrammar {
        require(speed > 0f) { "ConveyGrammar.scaled: speed must be positive, was $speed." }
        if (speed == 1f) return this
        return remap { _, spec -> spec.scaledBy(speed) }
    }

    /**
     * This grammar with every motion collapsed to a [snap] — what a surface should use when the
     * user has asked the system to reduce motion. Meanings (and so the contract) are unchanged;
     * only their duration is. The result deliberately has many meanings sharing one signature,
     * which [Builder.meaning] would refuse; it is derived, never declared.
     */
    fun reduced(): ConveyGrammar = remap { _, _ -> snap() }

    // Builds the entries directly rather than through [Builder.meaning]: reducing motion makes every
    // meaning a snap on purpose, which the builder's one-signature-per-meaning rule would refuse.
    internal fun remap(transform: (meaning: String, AnimationSpec<Float>) -> AnimationSpec<Float>): ConveyGrammar {
        val remapped = LinkedHashMap<String, GrammarEntry>()
        entries.values.forEach { entry -> remapped[entry.meaning] = entry.copy(spec = transform(entry.meaning, entry.spec)) }
        return ConveyGrammar(remapped)
    }

    class Builder {
        private val entries = LinkedHashMap<String, GrammarEntry>()

        /**
         * Declare what a motion means. The [meaning] is a verb in plain language —
         * what is HAPPENING when this animation plays? "navigate", "confirm", "dismiss",
         * "reveal", "error", "reorder".
         *
         * Not "fast-spring" or "smooth". Not parameters. What it MEANS.
         *
         * @throws IllegalStateException if [meaning] is blank or already declared, or if the spec
         *   this declares is equal to the one an earlier meaning already uses.
         */
        fun meaning(
            meaning: String,
            description: String = meaning,
            block: () -> AnimationSpec<Float>,
        ) {
            check(meaning.isNotBlank()) { "ConveyGrammar: meaning cannot be blank." }
            check(!entries.containsKey(meaning)) {
                "ConveyGrammar: \"$meaning\" is already declared. Each meaning is declared once."
            }
            val spec = block()
            entries.values.firstOrNull { it.spec == spec }?.let { twin ->
                error(
                    "ConveyGrammar: \"$meaning\" has the same animation signature as \"${twin.meaning}\". " +
                        "Two meanings are two different motions; change one of them, or use " +
                        "\"${twin.meaning}\" where you meant it."
                )
            }
            entries[meaning] = GrammarEntry(
                meaning = meaning,
                spec = spec,
                description = description,
            )
        }

        /**
         * Takes an entry an existing grammar already holds, without the checks [meaning] makes.
         * [extend] uses it: a derived grammar (for example [reduced], where every meaning is a snap)
         * is valid as it stands, and re-declaring its entries would refuse the shared signature.
         */
        internal fun adopt(entry: GrammarEntry) {
            entries[entry.meaning] = entry
        }

        internal fun build(): ConveyGrammar = ConveyGrammar(entries)
    }

    companion object {
        /**
         * The Conveyance default grammar. Start here, override what your product needs.
         * These are not arbitrary — each is named for what it communicates to the user.
         */
        val Default: ConveyGrammar = Builder().apply {
            meaning(
                "navigate",
                "Spatial transition: user moved to a different place in the hierarchy.",
            ) { spring(stiffness = 380f, dampingRatio = 0.8f) }

            meaning(
                "reveal",
                "New content entered the surface — user did not navigate, content came to them.",
            ) { spring(stiffness = 200f, dampingRatio = 0.88f) }

            meaning(
                "confirm",
                "System acknowledged a user action. Snappy — confirms receipt, never lingers.",
            ) { spring(stiffness = 600f, dampingRatio = 0.72f) }

            meaning(
                "dismiss",
                "Content left. Not dramatic — it earned its exit by completing its job.",
            ) { tween(durationMillis = 180, easing = FastOutLinearInEasing) }

            meaning(
                "morph",
                "One element became another. The continuity is the message.",
            ) { spring(stiffness = 280f, dampingRatio = 0.78f) }

            meaning(
                "load",
                "System is working. Not anxious — just honest about latency.",
            ) { tween(durationMillis = 300, easing = LinearEasing) }

            meaning(
                "error",
                "Something is wrong and needs attention. Does not animate — it interrupts.",
            ) { snap() }

            meaning(
                "delight",
                "Hero moment. Peak expressiveness. Use once per key user achievement.",
            ) { spring(stiffness = 260f, dampingRatio = 0.38f) }

            meaning(
                "refuse",
                "Not now, and here is where to fix it. A short shake in place, then the escort.",
            ) { tween(durationMillis = 260, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)) }

            meaning(
                "yield",
                "Busy, in place, for as long as it takes. One rhythmic period of the engaged element.",
            ) { tween(durationMillis = 1100, easing = FastOutSlowInEasing) }

            meaning(
                "tell",
                "You can do this. A single pulse that teaches a gesture, then decays with practice.",
            ) { tween(durationMillis = 1400, easing = FastOutSlowInEasing) }
        }.build()

        /**
         * Past this many meanings [audit] warns. It was 8 when the Default had 8; the Default now
         * carries 11 (the original 8 plus `refuse`, `yield`, `tell`), so 11 is where "a lot" starts.
         */
        const val MAX_RECOMMENDED_MEANINGS: Int = 11
    }
}

fun buildConveyGrammar(block: ConveyGrammar.Builder.() -> Unit): ConveyGrammar =
    ConveyGrammar.Builder().apply(block).build()

@Composable
fun rememberConveyGrammar(block: ConveyGrammar.Builder.() -> Unit): ConveyGrammar =
    remember { ConveyGrammar.Builder().apply(block).build() }

// ── Private utilities ────────────────────────────────────────────────────────

private fun AnimationSpec<Float>.scaledBy(speed: Float): AnimationSpec<Float> = when (this) {
    is SpringSpec -> spring(dampingRatio = dampingRatio, stiffness = stiffness * speed * speed, visibilityThreshold = visibilityThreshold)
    is TweenSpec -> tween(
        durationMillis = (durationMillis / speed).toInt().coerceAtLeast(1),
        delayMillis = (delay / speed).toInt(),
        easing = easing,
    )
    else -> this
}

private fun AnimationSpec<Float>.toIntSpec(): AnimationSpec<Int> = when (this) {
    is SpringSpec -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec -> snap()
    else -> spring()
}
