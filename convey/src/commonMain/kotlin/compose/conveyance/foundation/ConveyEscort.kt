package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.hereliesaz.conveyance.ElementId
import compose.conveyance.ConveyGrammar
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.defaultViolationHandler
import kotlinx.coroutines.launch

/**
 * The framework's replacement for disabled controls, validation error summaries, and
 * "please complete all required fields."
 *
 * A [ConveyGate] is a condition standing between a person and an act, and — the part a plain
 * `enabled: Boolean` cannot express — it knows where it lives. Pressing a blocked
 * [ConveyEscorted] does not do nothing, and does not show a message. The element resists at
 * the point of contact (a small Refuse shake) and then carries the person to the gate: the
 * element registered at that gate's location is brought into view and focused.
 *
 * Two conventional constructs collapse into this one mechanism: the disabled control and the
 * "jump to first error" affordance. And the emotional register changes with it. A greyed-out
 * button says *you failed to read the rules*. An escort says *come on, it's this way* — same
 * information, opposite treatment of the person's dignity.
 *
 * ```kotlin
 * val emailGate = remember { ConveyGate("email") { email.isNotBlank() } }
 *
 * OutlinedTextField(
 *     value = email,
 *     onValueChange = { email = it },
 *     modifier = Modifier.conveyGateLocation(emailGate),
 * )
 *
 * ConveyEscorted(gate = emailGate, onClick = { submit() }) { satisfied ->
 *     Text(if (satisfied) "Submit" else "Submit")
 * }
 * ```
 */
@Immutable
class ConveyGate(
    val identity: String,
    val isSatisfied: () -> Boolean,
)

/**
 * Tracks where each [ConveyGate] identity physically lives on a surface, so a blocked
 * [ConveyEscorted] can travel there. Elements register their location via
 * [Modifier.conveyGateLocation]; nothing needs to be wired up manually beyond that.
 *
 * Each [compose.conveyance.ConveySystem] provides its own registry through
 * [LocalConveyEscortRegistry], so two windows or two screens can both have an `"email"` gate
 * without finding each other's field.
 */
@Stable
class ConveyEscortRegistry(onViolation: (String) -> Unit = defaultViolationHandler()) {
    /** Where an escort with nowhere to go is reported. [compose.conveyance.ConveySystem] points it at its handler. */
    internal var onViolation: (String) -> Unit = onViolation

    private val reportedMissing = mutableSetOf<String>()

    private class Location(val owner: Any, val travel: suspend () -> Unit)

    private val locations = mutableStateMapOf<String, Location>()

    /** Registers [travel] as the place [identity] lives; a later registration of the same identity replaces it. */
    internal fun register(identity: String, owner: Any = UnownedLocation, travel: suspend () -> Unit) {
        locations[identity] = Location(owner, travel)
    }

    /**
     * Removes [identity] only if [owner] is the one that registered it. A location that has since
     * been replaced by another element's registration is not that element's to remove.
     */
    internal fun unregister(identity: String, owner: Any = UnownedLocation) {
        if (locations[identity]?.owner === owner) locations.remove(identity)
    }

    private object UnownedLocation

    /** Whether an element on the surface is marked as the location of [identity] right now. */
    fun hasLocation(identity: String): Boolean = identity in locations

    /**
     * Brings the element at [identity]'s registered location into view and focuses it, and says
     * whether there was one. An identity no element has registered leaves the person at a refusal
     * with no way through it, so that is reported (once per identity) instead of passing in silence.
     */
    suspend fun escortTo(identity: String): Boolean {
        val location = locations[identity]
        if (location == null) {
            if (reportedMissing.add(identity)) onViolation(conveyMissingGateFinding(identity))
            return false
        }
        location.travel()
        return true
    }
}

/** The finding for escorting to [identity] when nothing on the surface is marked as its location. */
internal fun conveyMissingGateFinding(identity: String): String =
    "CONVEY GATE VIOLATION: an act was refused by the gate \"$identity\", and no element on this surface is " +
        "its location.\nThe person is told no and shown nowhere to go. Mark the element where the condition " +
        "is met with Modifier.conveyGateLocation(...) under that identity, and keep it composed."

/**
 * The [ConveyEscortRegistry] of the nearest [compose.conveyance.ConveySystem].
 *
 * Outside any system this is one registry shared by everything in the process, so wrap a surface
 * in [compose.conveyance.ConveySystem] (or provide your own registry here) before two screens or
 * windows could declare the same gate identity.
 */
val LocalConveyEscortRegistry = staticCompositionLocalOf { ConveyEscortRegistry() }

/**
 * Marks this composable as the physical location of [gate]. A blocked [ConveyEscorted]
 * elsewhere on the surface that requires this gate will bring this element into view and
 * focus it when pressed.
 */
fun Modifier.conveyGateLocation(
    gate: ConveyGate,
    registry: ConveyEscortRegistry? = null,
): Modifier = this.composed {
    val resolvedRegistry = registry ?: LocalConveyEscortRegistry.current
    val focusRequester = remember { FocusRequester() }
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val owner = remember { Any() }
    val focusManager = LocalFocusManager.current

    DisposableEffect(gate.identity, resolvedRegistry) {
        resolvedRegistry.register(gate.identity, owner) {
            bringIntoViewRequester.bringIntoView()
            focusRequester.requestFocus()
            // Into what the person can use there, when there is something: a field, not the box around it.
            focusManager.moveFocus(FocusDirection.Enter)
        }
        onDispose { resolvedRegistry.unregister(gate.identity, owner) }
    }

    Modifier
        .bringIntoViewRequester(bringIntoViewRequester)
        .focusRequester(focusRequester)
        .focusable()
}

/**
 * Marks this composable as the element conveyance-core names [element]: the place a core `Gate`
 * whose `livesAt` is [element] can be satisfied. An act offered through `ConveyOffer(act = ...)`
 * that is refused by such a gate escorts here (the escort identity is [ElementId.value]; see
 * [compose.conveyance.conveyEscortIdentity]). Several gates may live at one element.
 */
fun Modifier.conveyGateLocation(
    element: ElementId,
    registry: ConveyEscortRegistry? = null,
): Modifier = conveyGateLocation(ConveyGate(identity = element.value, isSatisfied = { true }), registry)

/**
 * Wraps an act's control with [gate]. While [ConveyGate.isSatisfied] is false, pressing
 * performs the Refuse signature — a brief resistant shake, timed by [grammar]'s `refuse` and
 * skipped when that is a snap (reduced motion) — and escorts the surface to the
 * gate's registered location, rather than doing nothing or rendering a disabled appearance.
 * While satisfied, pressing invokes [onClick] normally.
 *
 * [content] receives whether the gate is currently satisfied; most content should look
 * identical either way — an escorted control stays visually alive, never greyed out, because
 * a genuinely dead control and a gated one are different things: an element that is not
 * operational at all declares `conveyEmployment(ambient = true)` and has no click handler.
 *
 * The control is a [Role.Button] with a click action, so assistive technology activates it the
 * way a tap does; while the gate is unsatisfied its state description is [blockedDescription],
 * so the block is spoken, not only shaken. It is never marked disabled.
 */
@Composable
fun ConveyEscorted(
    gate: ConveyGate,
    onClick: () -> Unit,
    registry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    blockedDescription: String = "needs ${gate.identity}",
    content: @Composable (satisfied: Boolean) -> Unit,
) {
    val satisfied = gate.isSatisfied()
    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }
    val shakePx = with(LocalDensity.current) { RefuseShakeAmplitude.toPx() }

    Box(
        modifier = modifier
            .graphicsLayer { translationX = shake.value }
            .semantics { if (!satisfied) stateDescription = blockedDescription }
            .clickable(role = Role.Button) {
                if (satisfied) {
                    onClick()
                } else {
                    scope.launch {
                        shake.playRefuseShake(grammar, shakePx)
                        registry.escortTo(gate.identity)
                    }
                }
            },
    ) {
        content(satisfied)
    }
}
