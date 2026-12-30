package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Consequence
import com.hereliesaz.conveyance.HapticVoice
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyPracticeRegistry
import compose.conveyance.LocalConveyResolvedWeight
import compose.conveyance.LocalConveyStyle
import compose.conveyance.LocalConveyViolationHandler
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyEscortIdentity
import compose.conveyance.conveyJobEvidence
import compose.conveyance.forAct
import compose.conveyance.presentedConveyWeight
import compose.conveyance.rememberConveyHaptics
import compose.conveyance.rememberConveyMotionPolicy
import compose.conveyance.toConveyWeight
import compose.conveyance.tokens.ConveyShape
import kotlinx.coroutines.launch

/**
 * The states an offered act moves through. One element renders all of them, via
 * [ConveyStateHost] — there is no separate spinner spawned for [Progress], no separate toast
 * for [Success].
 */
enum class ConveyOfferPhase {
    /** Waiting to be invoked. */
    Invite,

    /** Engaged; the underlying work is in flight. Pair with [ConveyYield] inside [content] for
     * the deformation itself — [ConveyOffer] only owns which phase is showing, not how it looks. */
    Progress,

    /** The act completed. */
    Success,

    /** The act failed. Re-invocable, same as [Invite]. */
    Failure,

    /** The act was cancelled mid-[Progress] via [ConveyOffer]'s `onInterrupt`. Re-invocable, same as [Invite]. */
    Interrupted,
}

/**
 * The default [ConveyOffer] `phaseDescription`: a short, stable English token per
 * [ConveyOfferPhase], published as the act's `stateDescription` so assistive technology can say
 * where the act is. The tokens are `"ready"`, `"in progress"`, `"succeeded"`, `"failed"` and
 * `"interrupted"`; they are part of this library's contract, not decoration, so a test (or a
 * screen-reader user's muscle memory) may rely on them. Pass your own `phaseDescription` to
 * localise or reword them.
 */
fun defaultConveyOfferPhaseDescription(phase: ConveyOfferPhase): String = when (phase) {
    ConveyOfferPhase.Invite -> "ready"
    ConveyOfferPhase.Progress -> "in progress"
    ConveyOfferPhase.Success -> "succeeded"
    ConveyOfferPhase.Failure -> "failed"
    ConveyOfferPhase.Interrupted -> "interrupted"
}

/** What pressing a [ConveyOffer] does. */
internal enum class OfferPress {
    /** Nothing: the act is settled, or working and not interruptible. */
    Ignore,

    /** Run `onInvoke`. */
    Invoke,

    /** Run `onInterrupt`. */
    Interrupt,

    /** Refuse: shake and, when there is a gate, escort to it; always report through `onRefuse`. */
    Refuse,
}

/**
 * The decision behind a press on a [ConveyOffer]. The phase rules are the ones the offer always
 * had (invoke in Invite/Failure/Interrupted with the gate satisfied, refuse when it is not, interrupt
 * in Progress if interruptible, nothing once it has succeeded); [state] adds that a [ConveyState.Blocked]
 * offer refuses even with a satisfied gate, and that a [ConveyState.Yielding] one is working
 * whatever its phase says.
 */
internal fun offerPress(
    phase: ConveyOfferPhase,
    state: ConveyState,
    canInterrupt: Boolean,
    gateSatisfied: Boolean,
): OfferPress {
    if (phase == ConveyOfferPhase.Progress || state == ConveyState.Yielding) {
        return if (canInterrupt) OfferPress.Interrupt else OfferPress.Ignore
    }
    return when (phase) {
        ConveyOfferPhase.Success, ConveyOfferPhase.Progress -> OfferPress.Ignore
        ConveyOfferPhase.Invite, ConveyOfferPhase.Failure, ConveyOfferPhase.Interrupted -> when (evolvedPress(state)) {
            EvolvedPress.Ignore -> OfferPress.Ignore
            EvolvedPress.Refuse -> OfferPress.Refuse
            EvolvedPress.Act -> if (gateSatisfied) OfferPress.Invoke else OfferPress.Refuse
        }
    }
}

/**
 * The framework's `Act`, offered — one declaration carrying what four separate primitives in
 * this library only offer piecemeal:
 * - [purpose]/[weight]/[outcome] are [ConveyConstruct]'s audit trail: what this is for, and
 *   what it produces.
 * - [gate], if set, means this act is blocked until [ConveyGate.isSatisfied]; invoking it while
 *   blocked performs the Refuse-and-escort sequence (see [ConveyEscort]) instead of calling
 *   [onInvoke].
 * - [onInterrupt], if set, gives the act the Interrupt job (one of the twelve in `employment.jobs`,
 *   counted toward `employment.four-jobs`): a way to stop it while it is in [ConveyOfferPhase.Progress].
 * - [ConveyOfferPhase.Invite]/`.Progress`/`.Success`/`.Failure`/`.Interrupted` render from the
 *   same pixels via [ConveyStateHost], which this builds on directly.
 * - [weight] is the act's emphasis, and the offer claims it in the surrounding
 *   [compose.conveyance.ConveySystem] (it counts while the act is on screen). What the offer
 *   presents is the *resolved* level, never the declaration (`emphasis.declared-vs-resolved`):
 *   [content] reads it from [compose.conveyance.LocalConveyResolvedWeight] and the act publishes
 *   it as [compose.conveyance.ConveyResolvedWeightKey]. While a second Heroic element is on
 *   screen it is one rung lower; when that one leaves, it is the declaration again. The offer
 *   draws nothing from it itself (emphasis is not colour or size; a product decides how a level
 *   looks). Do not also put `Modifier.conveyWeight` on it: the act would be counted twice.
 *
 * **Semantics.** The act publishes `Role.Button`; an `onClick` action labelled with [purpose]
 * (or [onClickLabel] when given) that runs exactly the same code as a tap, so TalkBack, switch
 * access and keyboard activation (Enter/Space, via `clickable`'s own focus handling) all take the
 * same path — including the Refuse-and-escort sequence when [gate] is unsatisfied; the current
 * phase as `stateDescription` (via [phaseDescription]); and a polite live region, so a phase
 * change (Progress, then Success/Failure) is announced without moving focus. The act is never
 * marked `disabled` in the semantics tree — a blocked act is *escorted*, not greyed out (see
 * [ConveyEscort]) — and the same goes for a settled one: pressing it in
 * [ConveyOfferPhase.Success], or in [ConveyOfferPhase.Progress] with no [onInterrupt], is a no-op and its `stateDescription` says why.
 *
 * A *destructive* act's required inverse is not a parameter here — it is [ConveyReversal]
 * wrapping this composable, with `onInvoke` calling [ConveyReversalState.destroy]:
 *
 * ```kotlin
 * ConveyReversal(item = message, state = reversalState) {
 *     ConveyOffer(
 *         purpose = "Delete this message",
 *         phase = ConveyOfferPhase.Invite,
 *         onInvoke = { reversalState.destroy(message) },
 *     ) { Text("Delete") }
 * }
 * ```
 *
 * A non-destructive example:
 *
 * ```kotlin
 * val emailGate = remember { ConveyGate("email") { email.isNotBlank() } }
 * var phase by remember { mutableStateOf(ConveyOfferPhase.Invite) }
 *
 * ConveyOffer(
 *     purpose = "Send the invoice to the client",
 *     weight = ConveyWeight.Primary,
 *     outcome = ConveyOutcome.StateChange("invoice sent"),
 *     gate = emailGate,
 *     phase = phase,
 *     onInvoke = {
 *         scope.launch {
 *             phase = ConveyOfferPhase.Progress
 *             phase = if (send()) ConveyOfferPhase.Success else ConveyOfferPhase.Failure
 *         }
 *     },
 * ) { p ->
 *     when (p) {
 *         ConveyOfferPhase.Invite, ConveyOfferPhase.Failure, ConveyOfferPhase.Interrupted -> Text("Send")
 *         ConveyOfferPhase.Progress -> Text("Sending", Modifier.conveyYield(ConveyYield.Indeterminate()))
 *         ConveyOfferPhase.Success -> Text("Sent")
 *     }
 * }
 * ```
 *
 * **States.** [phase] is the act's own five-phase life and is unchanged. [state] adds what a phase
 * cannot say, and defaults to [ConveyState.Rest] (no change at all):
 * - [ConveyState.Blocked]: the act leans toward its gate and wears the quiet surface colours. Pressing
 *   it never calls [onInvoke]: it calls [onRefuse] and, if a [gate] is set, shakes and escorts
 *   exactly as an unsatisfied gate always did.
 * - [ConveyState.Refused]: one shake from the grammar's `refuse` meaning, in the same quiet colours.
 * - [ConveyState.Yielding]: compresses and fills in place; a press interrupts if [onInterrupt] is set.
 * - [ConveyState.Pressed], [ConveyState.Settled]: the engine's squeeze and overshoot.
 * [phase] is not mapped onto [state]: a [ConveyOfferPhase.Progress] offer only compresses and fills
 * if you pass [ConveyState.Yielding] (or draw a [ConveyYield] in [content], as before). The
 * focus ring is drawn on keyboard or switch focus. [labels] is published to assistive technology
 * as the reason for a blocked/refused/yielding/settled state; it is not drawn, since [content] is
 * yours (read `labels.forState(state)` if you want it visible).
 *
 * @param purpose See [ConveyConstruct]. Required — every offered act declares what it is for.
 * @param phase The act's current [ConveyOfferPhase], owned by the caller: [ConveyOffer] renders
 *   it, it does not drive it, since only the caller's own work knows when it settles.
 * @param onInvoke Called when the act is pressed during [ConveyOfferPhase.Invite],
 *   [ConveyOfferPhase.Failure] or [ConveyOfferPhase.Interrupted], with [gate] (if any) satisfied.
 * @param weight The act's declared emphasis. Claimed in the surrounding system and presented
 *   resolved; see above and [compose.conveyance.ConveyWeight]. Also recorded, as declared, in
 *   [ConveyConstruct]'s audit.
 * @param outcome See [ConveyConstruct]/[compose.conveyance.foundation.ConveyOutcome].
 * @param gate If set, blocks [onInvoke] until satisfied — see [ConveyEscort].
 * @param onInterrupt If set, pressing during [ConveyOfferPhase.Progress] calls this instead of
 *   doing nothing. If null, the act cannot be interrupted once in progress.
 * @param onClickLabel The label of the semantic `onClick` action (what a screen reader offers as
 *   "double tap to ..."). Defaults to [purpose].
 * @param contentDescription If set, the act's accessible name, for an act whose [content] carries
 *   no text of its own (an icon-only act). Null (the default) adds nothing, so existing call
 *   sites keep reading whatever their [content] already says.
 * @param phaseDescription Maps the current [ConveyOfferPhase] to the `stateDescription` text.
 *   Defaults to [defaultConveyOfferPhaseDescription].
 * @param state The extra state to render on top of [phase]. See States above.
 * @param labels Words per state. A blocked, refused, yielding or settled label is appended to the
 *   `stateDescription` (`"ready, Add a recipient first"`).
 * @param style The style levers. [targetShape], [targetColor], [targetContentColor] and
 *   [targetHeight], left at their defaults, follow the style's corner family, tone and density
 *   (the default style changes nothing; a density other than comfortable draws the control at
 *   least 48 dp tall). Motion speed and reduced motion arrive through [grammar].
 * @param onRefuse Called when the act is pressed while [ConveyState.Blocked], or while a [gate] is
 *   unsatisfied. Use it to show [ConveyState.Refused].
 */
@Composable
fun ConveyOffer(
    purpose: String,
    phase: ConveyOfferPhase,
    onInvoke: () -> Unit,
    weight: ConveyWeight = ConveyWeight.Secondary,
    outcome: ConveyOutcome = ConveyOutcome.Unspecified,
    gate: ConveyGate? = null,
    onInterrupt: (() -> Unit)? = null,
    escortRegistry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
    targetShape: Shape = ConveyShape.Medium,
    targetColor: Color = Color.Unspecified,
    targetContentColor: Color = Color.Unspecified,
    targetWidth: Dp? = null,
    targetHeight: Dp? = null,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    contentDescription: String? = null,
    phaseDescription: (ConveyOfferPhase) -> String = ::defaultConveyOfferPhaseDescription,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    onRefuse: (() -> Unit)? = null,
    content: @Composable ConveyStateScope.(phase: ConveyOfferPhase) -> Unit,
) {
    ConveyOfferHost(
        act = null,
        purpose = purpose,
        phase = phase,
        onInvoke = onInvoke,
        weight = weight,
        outcome = outcome,
        gating = { OfferGating(satisfied = gate?.isSatisfied?.invoke() ?: true, escortTo = gate?.identity) },
        onInterrupt = onInterrupt,
        escortRegistry = escortRegistry,
        targetShape = targetShape,
        targetColor = targetColor,
        targetContentColor = targetContentColor,
        targetWidth = targetWidth,
        targetHeight = targetHeight,
        grammar = grammar,
        modifier = modifier,
        onClickLabel = onClickLabel,
        contentDescription = contentDescription,
        phaseDescription = phaseDescription,
        state = state,
        labels = labels,
        style = style,
        onRefuse = onRefuse,
        content = content,
    )
}

/**
 * The jobs an offer does that the library cannot derive (`employment.four-jobs`): it shows its
 * work in place (Progress), says which phase it is in (Report), lands its success (Confirm) and
 * its failure (Warn), and, given an interrupt, can be stopped mid-flight (Interrupt). Invite is
 * derived from its being pressable. Every [ConveyOffer] is therefore employed without its caller
 * typing a job.
 */
internal fun conveyOfferJobs(canInterrupt: Boolean): Set<ConveyJob> = buildSet {
    add(ConveyJob.Progress)
    add(ConveyJob.Report)
    add(ConveyJob.Confirm)
    add(ConveyJob.Warn)
    if (canInterrupt) add(ConveyJob.Interrupt)
}

/** The jobs an offer is doing in [phase], by presenting it. */
internal fun conveyOfferEvidence(phase: ConveyOfferPhase, canInterrupt: Boolean): Set<ConveyJob> = when (phase) {
    ConveyOfferPhase.Invite -> emptySet()
    ConveyOfferPhase.Progress -> if (canInterrupt) setOf(ConveyJob.Progress, ConveyJob.Interrupt) else setOf(ConveyJob.Progress)
    ConveyOfferPhase.Success -> setOf(ConveyJob.Confirm)
    ConveyOfferPhase.Failure, ConveyOfferPhase.Interrupted -> setOf(ConveyJob.Warn)
}

/**
 * Whether an offer's gate lets a press through, and where a refused press escorts: a
 * [ConveyEscortRegistry] identity, or null for no escort (and no shake).
 */
internal class OfferGating(val satisfied: Boolean, val escortTo: String?)

/**
 * The one implementation behind both [ConveyOffer] overloads. [gating] is read at press time.
 * [weightColors], when given, supplies the fill and content colours for the *resolved* weight
 * wherever [targetColor]/[targetContentColor] are unspecified, so a hero-of-the-hill demotion
 * repaints the offer ([ConveyExpressiveOffer] uses it).
 */
@Composable
internal fun ConveyOfferHost(
    act: Act?,
    purpose: String,
    phase: ConveyOfferPhase,
    onInvoke: () -> Unit,
    weight: ConveyWeight,
    outcome: ConveyOutcome,
    gating: () -> OfferGating,
    onInterrupt: (() -> Unit)?,
    escortRegistry: ConveyEscortRegistry,
    targetShape: Shape,
    targetColor: Color,
    targetContentColor: Color,
    targetWidth: Dp?,
    targetHeight: Dp?,
    grammar: ConveyGrammar,
    modifier: Modifier,
    onClickLabel: String?,
    contentDescription: String?,
    phaseDescription: (ConveyOfferPhase) -> String,
    state: ConveyState,
    labels: ConveyLabels,
    style: ConveyStyle,
    onRefuse: (() -> Unit)?,
    weightColors: ((ConveyWeight) -> Pair<Color, Color>)? = null,
    content: @Composable ConveyStateScope.(phase: ConveyOfferPhase) -> Unit,
) {
    val palette = style.palette
    // The act's own stakes and practice speak through every meaning below. Practice is read as the
    // phase changes, so counting a press never changes a motion already under way.
    val practice = LocalConveyPracticeRegistry.current
    val operations = remember(practice, act?.id, phase) { act?.let { practice.operationCount(it.id) } ?: 0 }
    val spoken = act?.let { remember(grammar, it.weight, it.reversible, operations) { grammar.forAct(it, operations) } } ?: grammar
    ConveyConstruct(purpose = purpose, weight = weight, produces = outcome) {
        // Emphasis belongs to the Act: claim it here and present only the resolved level.
        val emphasis = presentedConveyWeight(weight)
        val scope = rememberCoroutineScope()
        val shake = remember { Animatable(0f) }
        val shakePx = with(LocalDensity.current) { RefuseShakeAmplitude.toPx() }

        // An act offered inside a system registers where it lives, for ConveySummons.
        val registry = if (act != null) LocalConveyActRegistry.current else null
        val entry = if (act != null && registry != null) remember(registry, act) { ConveyActEntry(act, purpose) } else null

        val jobs = remember(onInterrupt != null) { conveyOfferJobs(canInterrupt = onInterrupt != null) }
        SideEffect { entry?.jobs = jobs + ConveyJob.Invite }

        val onClick: () -> Unit = click@{
            val gate = gating()
            when (offerPress(phase, state, canInterrupt = onInterrupt != null, gateSatisfied = gate.satisfied)) {
                OfferPress.Ignore -> return@click
                OfferPress.Interrupt -> onInterrupt?.invoke()
                OfferPress.Invoke -> {
                    onInvoke()
                    if (act != null) {
                        practice.recordOperation(act.id)
                        registry?.reportInvoke(act)
                    }
                }
                OfferPress.Refuse -> {
                    onRefuse?.invoke()
                    val escortTo = gate.escortTo
                    if (escortTo != null) {
                        scope.launch {
                            shake.playRefuseShake(spoken, shakePx)
                            escortRegistry.escortTo(escortTo)
                        }
                    }
                }
            }
        }

        val summons = if (entry != null && registry != null) {
            val bringIntoView = remember { BringIntoViewRequester() }
            val focus = remember { FocusRequester() }
            SideEffect {
                entry.purpose = purpose
                entry.press = onClick
                entry.reveal = { bringIntoView.bringIntoView() }
                entry.escort = {
                    bringIntoView.bringIntoView()
                    focus.requestFocus()
                }
            }
            DisposableEffect(registry, entry) {
                registry.register(entry)
                onDispose { registry.unregister(entry) }
            }
            Modifier
                .onGloballyPositioned { entry.bounds = it.boundsInRoot() }
                .bringIntoViewRequester(bringIntoView)
                .conveySummonsPosture(entry, spoken)
                .focusRequester(focus)
        } else {
            Modifier
        }

        val shape = resolveShape(targetShape, ConveyShape.Medium, style) { it.control }
        val quiet = state == ConveyState.Blocked || state == ConveyState.Refused
        val weighted = weightColors?.invoke(emphasis.resolved)
        val fill = when {
            quiet -> palette.surfaceContainerHigh
            weighted != null && !targetColor.isSpecified -> weighted.first
            else -> resolveToneColor(targetColor, Color.Unspecified, style) { it.accent }
        }
        val onFill = when {
            quiet -> palette.onSurface
            weighted != null && !targetContentColor.isSpecified -> weighted.second
            else -> resolveToneColor(targetContentColor, Color.Unspecified, style) { it.onAccent }
        }

        // Success is where what the act did becomes true, so it is where it is shown and felt.
        val stage = if (act != null) LocalConveyActStage.current else null
        var bounds by remember { mutableStateOf<Rect?>(null) }
        if (act != null) {
            val haptics = rememberConveyHaptics()
            val policy = rememberConveyMotionPolicy()
            val still = spoken["navigate"] is SnapSpec
            val flightColor = if (fill.isSpecified) fill else palette.primary
            var before by remember { mutableStateOf(phase) }
            LaunchedEffect(phase) {
                val landed = phase == ConveyOfferPhase.Success && before != ConveyOfferPhase.Success
                before = phase
                if (landed) {
                    haptics.speak(HapticVoice.Commit, act)
                    stage?.play(act, bounds, shape, flightColor, if (still) ConveyMotionPolicy.Rest else policy)
                }
            }
        }

        ConveyStateHost(
            state = phase,
            targetShape = shape,
            targetColor = fill,
            targetContentColor = onFill,
            targetWidth = targetWidth,
            targetHeight = evolvedControlHeight(style, targetHeight),
            grammar = spoken,
            modifier = modifier
                .then(summons)
                .then(if (act != null) Modifier.onGloballyPositioned { bounds = it.boundsInRoot() } else Modifier)
                // What this act opens grows from here: see ConveyEnter(act = ...).
                .then(if (act != null && conveyOpens(act.verb)) Modifier.conveyOrigin(act.id) else Modifier)
                .then(emphasis.modifier)
                .conveyEmploymentOf(declared = jobs, derived = setOf(ConveyJob.Invite), ambient = false)
                .conveyJobEvidence(conveyOfferEvidence(phase, canInterrupt = onInterrupt != null))
                // The engine moves the act through the caller-owned [state]. Its own yield fill is
                // not shape-aware, so the fill is drawn inside the host, where the clip applies.
                .conveyStateMotion(state = state, lean = 14.dp, yieldFill = Color.Transparent, grammar = spoken)
                .graphicsLayer { translationX = shake.value }
                .conveyFocusRing(shape = shape, color = palette.onSurface, grammar = spoken)
                // Always enabled in the semantics tree (the project forbids disabled controls);
                // an act that is not actionable simply does nothing when invoked.
                // `clickable` supplies the semantic onClick, focusability and Enter/Space
                // activation; the semantics block below adds the state and the announcement.
                .clickable(onClickLabel = onClickLabel ?: purpose, role = Role.Button, onClick = onClick)
                .semantics {
                    stateDescription = describeEvolvedState(phaseDescription(phase), state, labels)
                    liveRegion = LiveRegionMode.Polite
                    if (contentDescription != null) this.contentDescription = contentDescription
                },
        ) { p ->
            CompositionLocalProvider(LocalConveyResolvedWeight provides emphasis.resolved) {
                if (state == ConveyState.Yielding) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .evolvedYieldFill(active = true, color = (if (onFill == Color.Unspecified) Color.White else onFill).copy(alpha = 0.24f), grammar = spoken),
                        )
                        content(p)
                    }
                } else {
                    content(p)
                }
            }
        }
    }
}

/**
 * [ConveyOffer] for an act declared in conveyance-core's model: the [Act] supplies what the
 * other overload takes as separate parameters, and nothing about the act is restated here.
 *
 * - **Emphasis.** [Act.emphasis] is the declared weight ([toConveyWeight]), claimed and presented
 *   resolved exactly as the other overload's `weight` is: [content] reads the resolved level from
 *   [compose.conveyance.LocalConveyResolvedWeight].
 * - **Gates.** [Act.requires] gate the press. While [Act.blockingGate] names an unmet gate, a press
 *   never calls [onInvoke]: it calls [onRefuse], shakes, and escorts to that gate's `livesAt`
 *   element, which a composable marks with `Modifier.conveyGateLocation(gate.livesAt)` (the same
 *   [ConveyEscortRegistry] mechanism as [ConveyEscort]). A gate whose condition throws is unmet, as
 *   core defines it. A [ConveyState.Blocked] offer whose gates are all met still refuses, and
 *   escorts to its first gate, as the other overload does with its one gate.
 * - **Invocation.** [onInvoke] receives the act. The offer does not run the act's work
 *   (`Act.engage`) and does not move [phase]: both stay the caller's, as in the other overload.
 * - **Reversal.** A reversible destruction (`Act.destroy`, which always has an inverse) must be
 *   offered from inside a [ConveyReversal], whose residue is where the inverse is rendered; pass
 *   the same act to `ConveyReversal(act = ...)` and its window defaults to core's window for the
 *   act's scope (`Reversal.windowMillis`). Offered outside any reversal, or inside the reversal of
 *   a different act, the offer reports the finding through the surrounding
 *   [compose.conveyance.ConveySystem]'s handler (which throws only when the system is `strict`).
 *   `Act.destroyIrreversibly` has nothing to restore and needs no reversal. A destruction with no
 *   inverse cannot be built through `Act.destroy` at all: core refuses it.
 *
 * - **Motion.** Nothing about it is chosen here. The offer speaks the grammar at the act's own weight
 *   and practice ([compose.conveyance.forAct]): a heavy act starts slower and does not overshoot, and an
 *   irreversible one never gets quicker with use. When [phase] becomes [ConveyOfferPhase.Success] what
 *   the act did is played from its signature: what it sent or created travels to the element marked
 *   `Modifier.conveyActTarget` (see [ConveyActStage]), and `ConveyEnter(act = ...)` grows what it opened
 *   out of this offer. The commit is felt once, by weight.
 *
 * The act's grammar meaning, where this library has one, is [compose.conveyance.conveyMeaning].
 *
 * @param act The act being offered. Its id is stable; give a new [Act] only when the act changed.
 * @param purpose What the act does, in words: the act's accessible name and its audit entry (see
 *   [ConveyConstruct]). Core's `Act` carries no prose, so this is still yours to say.
 * @param onInvoke Called with [act] when it is pressed during [ConveyOfferPhase.Invite],
 *   [ConveyOfferPhase.Failure] or [ConveyOfferPhase.Interrupted] with every gate met.
 *
 * Every other parameter is the same as the other overload's.
 */
@Composable
fun ConveyOffer(
    act: Act,
    purpose: String,
    phase: ConveyOfferPhase,
    onInvoke: (Act) -> Unit,
    outcome: ConveyOutcome = ConveyOutcome.Unspecified,
    onInterrupt: (() -> Unit)? = null,
    escortRegistry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
    targetShape: Shape = ConveyShape.Medium,
    targetColor: Color = Color.Unspecified,
    targetContentColor: Color = Color.Unspecified,
    targetWidth: Dp? = null,
    targetHeight: Dp? = null,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    contentDescription: String? = null,
    phaseDescription: (ConveyOfferPhase) -> String = ::defaultConveyOfferPhaseDescription,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    onRefuse: (() -> Unit)? = null,
    content: @Composable ConveyStateScope.(phase: ConveyOfferPhase) -> Unit,
) {
    val reversal = LocalConveyReversalContext.current
    val report = LocalConveyViolationHandler.current
    val finding = actOfferReversalFinding(act, reversal)
    LaunchedEffect(act, finding) {
        if (finding != null) report(finding)
    }

    ConveyOfferHost(
        act = act,
        purpose = purpose,
        phase = phase,
        onInvoke = { onInvoke(act) },
        weight = act.emphasis.toConveyWeight(),
        outcome = outcome,
        gating = { actOfferGating(act) },
        onInterrupt = onInterrupt,
        escortRegistry = escortRegistry,
        targetShape = targetShape,
        targetColor = targetColor,
        targetContentColor = targetContentColor,
        targetWidth = targetWidth,
        targetHeight = targetHeight,
        grammar = grammar,
        modifier = modifier,
        onClickLabel = onClickLabel,
        contentDescription = contentDescription,
        phaseDescription = phaseDescription,
        state = state,
        labels = labels,
        style = style,
        onRefuse = onRefuse,
        content = content,
    )
}

/**
 * How [act]'s gates decide a press: met when [Act.blockingGate] is null; a refused press escorts
 * to the blocking gate's `livesAt`, or, when none blocks (a [ConveyState.Blocked] offer), to the
 * first gate's, and nowhere when the act has no gates.
 */
internal fun actOfferGating(act: Act): OfferGating {
    val blocking = act.blockingGate()
    return OfferGating(
        satisfied = blocking == null,
        escortTo = (blocking ?: act.requires.firstOrNull())?.conveyEscortIdentity,
    )
}

/**
 * The finding for offering [act] where it stands, or null when there is none: a reversible
 * destruction belongs inside a [ConveyReversal], and not inside the reversal of another act.
 */
internal fun actOfferReversalFinding(act: Act, reversal: ConveyReversalContext?): String? {
    if (act.consequence !is Consequence.Destroy || act.inverse == null) return null
    if (reversal == null) {
        return "CONVEY REVERSAL VIOLATION: ConveyOffer offers \"${act.id}\", a reversible destruction, " +
            "outside any ConveyReversal.\n" +
            "Its inverse is rendered by a residue in place, not by a confirmation or a snackbar. Offer it " +
            "from inside ConveyReversal(item, state, act = ...) for the item it destroys."
    }
    val other = reversal.act
    if (other != null && other.id != act.id) {
        return "CONVEY REVERSAL VIOLATION: ConveyOffer offers \"${act.id}\" inside the ConveyReversal of " +
            "\"${other.id}\".\nA residue restores what its own act destroyed; give the reversal the act " +
            "this offer offers."
    }
    return null
}
