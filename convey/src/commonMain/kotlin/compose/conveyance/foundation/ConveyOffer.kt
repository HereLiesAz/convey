package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyResolvedWeight
import compose.conveyance.LocalConveyStyle
import compose.conveyance.presentedConveyWeight
import compose.conveyance.tokens.ConveyColor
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

    /** The act was cancelled mid-[Progress] via [ConveyOffer]'s `onInterrupt`. */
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
 * had (invoke in Invite/Failure with the gate satisfied, refuse when it is not, interrupt in
 * Progress if interruptible, nothing once settled); [state] adds that a [ConveyState.Blocked]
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
        ConveyOfferPhase.Success, ConveyOfferPhase.Interrupted, ConveyOfferPhase.Progress -> OfferPress.Ignore
        ConveyOfferPhase.Invite, ConveyOfferPhase.Failure -> when (evolvedPress(state)) {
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
 * [ConveyOfferPhase.Success]/[ConveyOfferPhase.Interrupted], or in [ConveyOfferPhase.Progress]
 * with no [onInterrupt], is a no-op and its `stateDescription` says why.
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
 *         ConveyOfferPhase.Invite, ConveyOfferPhase.Failure -> Text("Send")
 *         ConveyOfferPhase.Progress -> CircularProgressIndicator(Modifier.conveyYield(ConveyYield.Indeterminate()))
 *         ConveyOfferPhase.Success -> Icon(Icons.Default.Check, null)
 *         ConveyOfferPhase.Interrupted -> Text("Cancelled")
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
 * @param onInvoke Called when the act is pressed during [ConveyOfferPhase.Invite] or
 *   [ConveyOfferPhase.Failure], with [gate] (if any) satisfied.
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
    ConveyConstruct(purpose = purpose, weight = weight, produces = outcome) {
        // Emphasis belongs to the Act: claim it here and present only the resolved level.
        val emphasis = presentedConveyWeight(weight)
        val scope = rememberCoroutineScope()
        val shake = remember { Animatable(0f) }

        val onClick: () -> Unit = click@{
            val satisfied = gate?.isSatisfied?.invoke() ?: true
            when (offerPress(phase, state, canInterrupt = onInterrupt != null, gateSatisfied = satisfied)) {
                OfferPress.Ignore -> return@click
                OfferPress.Interrupt -> onInterrupt?.invoke()
                OfferPress.Invoke -> onInvoke()
                OfferPress.Refuse -> {
                    onRefuse?.invoke()
                    if (gate != null) {
                        scope.launch {
                            shake.animateTo(-6f, tween(40))
                            shake.animateTo(6f, tween(60))
                            shake.animateTo(0f, tween(60))
                            escortRegistry.escortTo(gate.identity)
                        }
                    }
                }
            }
        }

        val shape = resolveShape(targetShape, ConveyShape.Medium, style) { it.control }
        val quiet = state == ConveyState.Blocked || state == ConveyState.Refused
        val fill = if (quiet) {
            ConveyColor.SurfaceContainerHigh
        } else {
            resolveToneColor(targetColor, Color.Unspecified, style) { it.accent }
        }
        val onFill = if (quiet) {
            ConveyColor.OnSurface
        } else {
            resolveToneColor(targetContentColor, Color.Unspecified, style) { it.onAccent }
        }

        ConveyStateHost(
            state = phase,
            targetShape = shape,
            targetColor = fill,
            targetContentColor = onFill,
            targetWidth = targetWidth,
            targetHeight = evolvedControlHeight(style, targetHeight),
            grammar = grammar,
            modifier = modifier
                .then(emphasis.modifier)
                // The engine moves the act through the caller-owned [state]. Its own yield fill is
                // not shape-aware, so the fill is drawn inside the host, where the clip applies.
                .conveyStateMotion(state = state, lean = 14.dp, yieldFill = Color.Transparent, grammar = grammar)
                .graphicsLayer { translationX = shake.value }
                .conveyFocusRing(shape = shape, color = ConveyColor.OnSurface, grammar = grammar)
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
                                .evolvedYieldFill(active = true, color = (if (onFill == Color.Unspecified) Color.White else onFill).copy(alpha = 0.24f), grammar = grammar),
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
