package compose.conveyance

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import compose.conveyance.foundation.ConveyActRegistry
import compose.conveyance.foundation.ConveyActStageState
import compose.conveyance.foundation.ConveyConstructRegistry
import compose.conveyance.foundation.ConveyEscortRegistry
import compose.conveyance.foundation.ConveyOriginRegistry
import compose.conveyance.foundation.LocalConveyActRegistry
import compose.conveyance.foundation.LocalConveyActStage
import compose.conveyance.foundation.LocalConveyConstructRegistry
import compose.conveyance.foundation.LocalConveyEscortRegistry
import compose.conveyance.foundation.LocalConveyOriginRegistry
import kotlinx.coroutines.flow.collectLatest

/**
 * The root of a Conveyance surface.
 *
 * [ConveySystem] is not a theme wrapper. It is a contract. By placing it at the root
 * of a composable tree, you are stating: every element inside this boundary will earn
 * its presence, carry a declared motion meaning, and say how much it leans on an Act.
 *
 * Without [ConveySystem], Convey composables still render: they use [ConveyGrammar.Default]
 * and skip enforcement. With it, the contract is active, and each surface gets its own
 * registries ([LocalConveyWeightRegistry], [LocalConveyEmploymentRegistry],
 * [LocalConveyPracticeRegistry], [compose.conveyance.foundation.LocalConveyEscortRegistry],
 * [compose.conveyance.foundation.LocalConveyOriginRegistry]), so two windows or two screens never
 * count against, or escort to, each other.
 *
 * A violation is reported to [onViolation], or to the platform log when that is not supplied.
 * It never throws unless you pass `strict = true`, so a design finding cannot crash a shipped app.
 *
 * The system intentionally does not provide colors or typography. Those belong to your
 * product's design system. [ConveySystem] provides the behavioral contract, not the skin.
 *
 * ```kotlin
 * ConveySystem(
 *     // Start from the default and add your own words. A grammar built from nothing must declare
 *     // every meaning the elements read (`refuse`, `yield`, `tell`, ...): a missing one throws.
 *     grammar = remember {
 *         ConveyGrammar.Default.extend { meaning("reorder") { spring(stiffness = 440f, dampingRatio = 0.7f) } }
 *     },
 *     strict = isDebugBuild, // your own flag: nothing in the library infers one
 * ) {
 *     // Your entire UI
 * }
 * ```
 *
 * @param grammar The motion vocabulary for this surface. Every animation inside must use
 *   a declared meaning. Undeclared meanings always throw (see [ConveyGrammar.get]) on every
 *   platform and every build type, independently of [onViolation] and [strict].
 * @param enforceHierarchy Whether to report emphasis and employment findings. The outline still
 *   resolves and counts are still kept when this is off. Use it only during migration.
 * @param strict Throw a [ConveyViolationException] after reporting a finding, so a debug build
 *   fails loudly. Off by default and never implied by a platform or build type.
 * @param onViolation Called with each finding. Provided as [LocalConveyViolationHandler]. A new
 *   lambda on a later recomposition takes effect immediately.
 * @param motionPolicy The ceiling on unprompted motion for everything inside, or null to leave
 *   the decision to the enclosing provider or the platform's reduced-motion setting. When the
 *   effective policy (this one, else [rememberConveyMotionPolicy]) is [ConveyMotionPolicy.Rest],
 *   [grammar] is also provided reduced to snaps, exactly as `style.reduceMotion` does, so a
 *   person who asked their system for less motion gets it from every meaning, not only from idle
 *   and kinetic motion.
 * @param style The tone, shape, density and motion levers every element inside reads (see
 *   [ConveyStyle]). Its speed and reduce-motion are applied to [grammar] before it is provided,
 *   so [LocalConveyGrammar] inside is already the grammar the user will see. The default
 *   [ConveyStyle] leaves [grammar] untouched unless the motion policy is `Rest`.
 */
@Composable
fun ConveySystem(
    grammar: ConveyGrammar = ConveyGrammar.Default,
    enforceHierarchy: Boolean = true,
    strict: Boolean = false,
    onViolation: ((String) -> Unit)? = null,
    motionPolicy: ConveyMotionPolicy? = null,
    style: ConveyStyle = ConveyStyle(),
    content: @Composable () -> Unit,
) {
    val effectiveMotion = motionPolicy ?: rememberConveyMotionPolicy()
    val resolvedGrammar = remember(grammar, style, effectiveMotion) { style.resolve(grammar, effectiveMotion) }
    val latestSink = rememberUpdatedState(onViolation)
    val handler = remember(strict) { conveyViolationHandler({ latestSink.value }, strict) }

    val weights = remember { ConveyWeightRegistry() }
    val employment = remember { ConveyEmploymentRegistry() }
    val practice = remember { ConveyPracticeRegistry() }
    val escorts = remember { ConveyEscortRegistry() }
    val origins = remember { ConveyOriginRegistry() }
    val acts = remember { ConveyActRegistry() }
    // Assigned during composition, not in a SideEffect: a child's DisposableEffect runs before the
    // parent's SideEffect on the first pass, and its first finding must already use these.
    weights.enforce = enforceHierarchy
    weights.onViolation = handler
    employment.enforce = enforceHierarchy
    employment.onViolation = handler
    escorts.onViolation = handler

    LaunchedEffect(weights) {
        snapshotFlow { weights.heroConflict }.collectLatest { contested ->
            if (contested) {
                // Two screens each holding a Heroic element overlap for the length of a transition.
                // Only a contest that outlasts it is a finding; a shorter one cancels this wait.
                awaitFrameTime(ConveyWeightRegistry.SETTLE_MILLIS)
                weights.reportHeroContest()
            }
        }
    }

    val stage = remember { ConveyActStageState() }
    // An app that already provides its own, to read the audit from, keeps it.
    val constructs = LocalConveyConstructRegistry.current ?: remember { ConveyConstructRegistry() }

    CompositionLocalProvider(
        LocalConveyGrammar provides resolvedGrammar,
        LocalConveyStyle provides style,
        LocalConveyWeightRegistry provides weights,
        LocalConveyEmploymentRegistry provides employment,
        LocalConveyPracticeRegistry provides practice,
        LocalConveyEscortRegistry provides escorts,
        LocalConveyOriginRegistry provides origins,
        LocalConveyActRegistry provides acts,
        LocalConveyConstructRegistry provides constructs,
        LocalConveyActStage provides stage,
        LocalConveyViolationHandler provides handler,
    ) {
        val inner: @Composable () -> Unit = {
            if (motionPolicy != null) {
                ConveyMotionPolicyProvider(motionPolicy, content)
            } else {
                content()
            }
        }
        val family = style.fontFamily
        if (family != null) {
            ProvideTextStyle(TextStyle(fontFamily = family), inner)
        } else {
            inner()
        }
    }
}

@Deprecated(
    "The Primary quota is gone (emphasis.no-quota); only Heroic is limited, to one visible element.",
    ReplaceWith("ConveySystem(grammar, enforceHierarchy, strict = false, onViolation, motionPolicy = null, content)"),
)
@Composable
fun ConveySystem(
    grammar: ConveyGrammar = ConveyGrammar.Default,
    maxPrimaryWeight: Int,
    enforceHierarchy: Boolean = true,
    onViolation: ((String) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    ConveySystem(
        grammar = grammar,
        enforceHierarchy = enforceHierarchy,
        onViolation = onViolation,
        content = content,
    )
}

/** Waits [millis] of frame-clock time, so a test that renders frames with chosen timestamps controls it. */
private suspend fun awaitFrameTime(millis: Long) {
    val start = withFrameMillis { it }
    while (withFrameMillis { it } - start < millis) {
        // Each iteration suspends until the next frame.
    }
}

// ── CompositionLocals ─────────────────────────────────────────────────────────

/** The grammar of the nearest [ConveySystem], or [ConveyGrammar.Default] outside one. */
val LocalConveyGrammar: ProvidableCompositionLocal<ConveyGrammar> =
    staticCompositionLocalOf { ConveyGrammar.Default }

/**
 * Where findings go: the nearest [ConveySystem]'s handler, or the platform log outside one. The
 * handler of a `strict` system throws after reporting.
 */
val LocalConveyViolationHandler: ProvidableCompositionLocal<(String) -> Unit> =
    staticCompositionLocalOf { defaultViolationHandler() }

/**
 * A [ConveyGrammar] extended with product-specific meanings.
 * Merges this grammar with the additions defined in [block].
 * Throws if any meaning in [block] repeats a name already in the grammar, or shares an animation
 * signature with a meaning that is. The existing meanings are taken as they are, so a derived
 * grammar such as [ConveyGrammar.reduced] (every meaning a snap) can be extended too.
 */
fun ConveyGrammar.extend(block: ConveyGrammar.Builder.() -> Unit): ConveyGrammar {
    val builder = ConveyGrammar.Builder()
    this.entries.values.forEach { entry -> builder.adopt(entry) }
    builder.block()
    return builder.build()
}
