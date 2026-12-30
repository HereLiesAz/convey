package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/*
 * The framework's replacement for permission pre-prompts ("We'd like to use your camera" screens
 * before the system's own prompt, and the dead grey box after a refusal). Built first in
 * convey-web (`<convey-aperture>`) and ported here at parity: the same blade geometry, angles,
 * words and jobs. Differences are listed on [ConveyAperture].
 *
 * A closed iris sits exactly where the feed will appear. It asks nothing on load. It is the
 * question, in place: pressing it is the person asking for the camera, and only then is the
 * platform asked.
 */

/** Everything an aperture does (`employment.jobs`): Invite, Locate, Warn, Report and Receive. */
val ConveyApertureJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Locate, ConveyJob.Warn, ConveyJob.Report, ConveyJob.Receive)

// Invite, Locate and Receive are derived, so a component credits them rather than declaring them.
private val ConveyApertureDeclaredJobs: Set<ConveyJob> = setOf(ConveyJob.Warn, ConveyJob.Report)
private val ConveyApertureDerivedJobs: Set<ConveyJob> = setOf(ConveyJob.Invite, ConveyJob.Locate, ConveyJob.Receive)

/** Where an aperture is. */
enum class ConveyAperturePhase { Closed, Asking, Open, Refused }

/** A request failed because the person (or a policy) said no. Throw it from the request to refuse. */
class ConveyPermissionDenied(message: String = "Permission denied") : Exception(message)

/** A request failed because there is nothing to ask for (no camera, no sensor). */
class ConveyPermissionMissing(message: String = "Not found") : Exception(message)

/**
 * How far each blade's pin sits from the centre, in units of half the box's longer side (the
 * iris is drawn over a 2-unit square that covers the box). The same number as convey-web's
 * `APERTURE_PIN`.
 */
const val ConveyAperturePin: Float = 1.5f

/** Blade angles (degrees about each pin) for each pose. 0 has every blade edge through the centre. */
object ConveyApertureAngles {
    const val Closed: Float = 0f
    const val Tell: Float = 4f
    const val Asking: Float = 9f
    const val Open: Float = 92f
}

/**
 * The inradius of the hexagonal opening left when every blade has turned [angleDeg] about its
 * pin, in the same units as [pin]: `pin * sin(angle)`, and 0 for a closed (negative) angle.
 */
fun conveyApertureOpening(angleDeg: Float, pin: Float = ConveyAperturePin): Float =
    max(0f, pin * sin(angleDeg * PI.toFloat() / 180f))

/** What an aperture for [permission] is called when it has no label: "Camera", "Location", else "Access". */
fun conveyApertureLabel(permission: String?): String = when (permission) {
    "camera" -> "Camera"
    "microphone" -> "Microphone"
    "geolocation", "location" -> "Location"
    "notifications" -> "Notifications"
    else -> "Access"
}

/** The refusal's words for [label] and the error the request failed with. */
fun conveyApertureReason(label: String, error: Throwable): String = when (error) {
    is ConveyPermissionDenied -> "$label blocked. Allow it in this device's settings"
    is ConveyPermissionMissing -> "No ${label.lowercase()} found"
    else -> "$label unavailable"
}

/** The pose the blades are being sent to: [angle] degrees on [meaning] (`snap`: at once). */
internal class ConveyAperturePose(val angle: Float, val meaning: String, val serial: Int)

/**
 * An aperture's state: closed, asking, open or refused, and the rules between them. The caller
 * owns what is asked ([request]) and what is done with what comes back ([onOpen]); the aperture
 * owns the order of events and the words.
 *
 * Compose has no portable permission-change signal, so the app reports one: [granted] when the
 * person allowed it where it lives (the aperture asks again and opens by itself), [denied] when it
 * was revoked, [promptable] when the platform will ask again, and [startDenied] when it is known
 * to be blocked before the first press.
 */
@Stable
class ConveyApertureState internal constructor(
    /** What is asked for ("camera"), used for the default [label] and the escort's [identity]. */
    val permission: String?,
    label: String?,
    private val reasonOverride: String?,
    identity: String?,
    private val request: (suspend () -> Any?)?,
    private val onOpen: (Any?) -> Unit,
    private val onRefuse: (String, Throwable) -> Unit,
    private val onClose: () -> Unit,
    private val onEscort: (String) -> Boolean,
    private val onRelease: (Any?) -> Unit,
) {
    /** What the aperture is called in words: [label], else from [permission]. */
    val name: String = label?.takeIf { it.isNotBlank() } ?: conveyApertureLabel(permission)

    /** The identity this aperture is a gate location under: [identity], else [permission], else "aperture". */
    val identity: String = identity?.takeIf { it.isNotBlank() } ?: permission?.takeIf { it.isNotBlank() } ?: "aperture"

    /** Where the aperture is. */
    var phase: ConveyAperturePhase by mutableStateOf(ConveyAperturePhase.Closed)
        private set

    /** What the granted request returned (the stream, the position), while [phase] is Open. */
    var value: Any? by mutableStateOf(null)
        private set

    /** Why it was refused, while [phase] is Refused. */
    var reason: String by mutableStateOf("")
        private set

    /** The latest announcement, published in a polite live region. */
    var announcement: String by mutableStateOf("")
        private set

    internal var pose: ConveyAperturePose by mutableStateOf(ConveyAperturePose(ConveyApertureAngles.Closed, "snap", 0))
        private set

    /** Counts refusal shakes (a refusal's single shake); the composable plays one for each. */
    internal var shakes: Int by mutableIntStateOf(0)
        private set

    /** Counts presses of a refused aperture: say the reason again, shake, escort. */
    internal var escorts: Int by mutableIntStateOf(0)
        private set

    private var asks = 0
    private var poseSerial = 0
    private var cachedGate: ConveyGate? = null

    /** The gate "this aperture is open", living here, for acts that need what it shows. */
    val gate: ConveyGate
        get() = cachedGate ?: ConveyGate(identity) { phase == ConveyAperturePhase.Open }.also { cachedGate = it }

    /** The person asks for what the aperture shows: ask, open, or (refused) escort to the gate. */
    suspend fun engage() {
        when (phase) {
            ConveyAperturePhase.Open, ConveyAperturePhase.Asking -> Unit
            ConveyAperturePhase.Refused -> {
                announcement = reason
                escorts++
            }
            ConveyAperturePhase.Closed -> ask()
        }
    }

    /** Closes an open (or asking) aperture: the blades meet again. The caller stops the feed. */
    fun close() {
        if (phase != ConveyAperturePhase.Open && phase != ConveyAperturePhase.Asking) return
        asks++
        value = null
        phase = ConveyAperturePhase.Closed
        turn(ConveyApertureAngles.Closed, "dismiss")
        announcement = "$name closed"
        onClose()
    }

    /** The app learned the permission was allowed where it lives: a refused aperture asks again and opens. */
    suspend fun granted() {
        if (phase == ConveyAperturePhase.Refused) {
            announcement = "$name allowed"
            ask()
        }
    }

    /** The app learned the permission was revoked: an open or closed aperture shuts and says why. */
    fun denied() {
        if (phase == ConveyAperturePhase.Refused) return
        if (phase == ConveyAperturePhase.Open) onRelease(value)
        asks++
        refuse(ConveyPermissionDenied(), quietly = false)
    }

    /** The app learned the platform will ask again: a refused aperture goes back to closed. */
    fun promptable() {
        if (phase != ConveyAperturePhase.Refused) return
        reason = ""
        phase = ConveyAperturePhase.Closed
    }

    /** The permission is already blocked before the first press: start refused, without a shake or a word. */
    fun startDenied() {
        if (phase == ConveyAperturePhase.Closed) refuse(ConveyPermissionDenied(), quietly = true)
    }

    /** The hover/focus tell: the blades part a hair. A transient pose, so not under reduced motion. */
    internal fun hover(on: Boolean, rest: Boolean) {
        if (phase != ConveyAperturePhase.Closed || rest) return
        if (on) turn(ConveyApertureAngles.Tell, "tell") else turn(ConveyApertureAngles.Closed, "dismiss")
    }

    /** Whether a refused press goes on to the gate's location (the app's `onEscort` may keep it). */
    internal fun mayEscort(): Boolean = onEscort(reason)

    private suspend fun ask() {
        val n = ++asks
        val requester = request
        if (requester == null) {
            open(null)
            return
        }
        phase = ConveyAperturePhase.Asking
        turn(ConveyApertureAngles.Asking, "reveal")
        announcement = "Asking for ${name.lowercase()}"
        val result = try {
            requester()
        } catch (e: CancellationException) {
            // Whoever was asking has gone: nothing is being asked any more, so do not say it is.
            if (n == asks) {
                asks++
                phase = ConveyAperturePhase.Closed
                turn(ConveyApertureAngles.Closed, "dismiss")
                announcement = ""
            }
            throw e
        } catch (e: Throwable) {
            if (n == asks) refuse(e, quietly = false)
            return
        }
        if (n != asks) {
            // Closed or gone while asking: what arrived is not wanted.
            onRelease(result)
            return
        }
        open(result)
    }

    private fun open(result: Any?) {
        value = result
        reason = ""
        phase = ConveyAperturePhase.Open
        turn(ConveyApertureAngles.Open, "reveal")
        announcement = "$name open"
        onOpen(result)
    }

    private fun refuse(error: Throwable, quietly: Boolean) {
        value = null
        reason = reasonOverride?.takeIf { it.isNotBlank() } ?: conveyApertureReason(name, error)
        phase = ConveyAperturePhase.Refused
        turn(ConveyApertureAngles.Closed, if (quietly) "snap" else "dismiss")
        if (!quietly) {
            announcement = reason
            shakes++
        }
        onRefuse(reason, error)
    }

    private fun turn(angle: Float, meaning: String) {
        pose = ConveyAperturePose(angle, meaning, ++poseSerial)
    }

    /** What the aperture is, in words, for the screen reader: its name and what pressing does. */
    internal fun description(): String = when (phase) {
        ConveyAperturePhase.Refused -> "$reason. Press for where to allow it"
        ConveyAperturePhase.Asking -> "$name, asking"
        else -> "$name. Press to open"
    }
}

/**
 * Remembers a [ConveyApertureState].
 *
 * @param permission What is asked for ("camera", "microphone", "location", "notifications"): the
 *   default label and escort identity. Asking itself is [request]; Compose has no built-in requester.
 * @param request How to ask. Return what the grant gave (a stream, a position) or throw
 *   [ConveyPermissionDenied] / [ConveyPermissionMissing] to refuse. Null opens on press with nothing asked.
 * @param label What the aperture is called; default from [permission].
 * @param reason Overrides the refusal's words.
 * @param identity The gate-location identity; default [permission].
 * @param onOpen Called with what the request returned.
 * @param onRefuse Called with the refusal's words and the error.
 * @param onClose Called when [ConveyApertureState.close] closes it.
 * @param onEscort Called with the reason when a refused aperture is pressed; return false to keep it from escorting.
 * @param onRelease Called with a grant nobody wants (closed or revoked while open or asking): stop its tracks here.
 */
@Composable
fun rememberConveyApertureState(
    permission: String? = null,
    request: (suspend () -> Any?)? = null,
    label: String? = null,
    reason: String? = null,
    identity: String? = null,
    onOpen: (Any?) -> Unit = {},
    onRefuse: (reason: String, error: Throwable) -> Unit = { _, _ -> },
    onClose: () -> Unit = {},
    onEscort: (reason: String) -> Boolean = { true },
    onRelease: (Any?) -> Unit = {},
): ConveyApertureState {
    val ask by rememberUpdatedState(request)
    val opened by rememberUpdatedState(onOpen)
    val refused by rememberUpdatedState(onRefuse)
    val closed by rememberUpdatedState(onClose)
    val escorted by rememberUpdatedState(onEscort)
    val released by rememberUpdatedState(onRelease)
    val hasRequest = request != null
    return remember(permission, label, reason, identity, hasRequest) {
        val asker: (suspend () -> Any?)? = if (hasRequest) suspend { ask!!.invoke() } else null
        ConveyApertureState(
            permission,
            label,
            reason,
            identity,
            asker,
            { opened(it) },
            { why, error -> refused(why, error) },
            { closed() },
            { escorted(it) },
            { released(it) },
        )
    }
}

private inline fun Color.takeOrElse(default: () -> Color): Color = if (this == Color.Unspecified) default() else this

/**
 * The framework's replacement for permission pre-prompts. What needs the permission sits shut
 * behind a six-blade iris exactly where it will appear; pressing it (tap, Enter or Space) is the
 * ask, and nothing is asked on load.
 *
 * - **Closed:** six blades meet at the centre. Pointing at it or focusing it parts them a hair
 *   (`tell`), which is how it says it opens.
 * - **Asking:** the blades part to a small opening (`reveal`) while the platform's own prompt is up.
 * - **Open:** granted, the blades swing clear (`reveal`) and [content] (the camera preview, the
 *   map) is what is left. [ConveyApertureState.close] closes it (`dismiss`).
 * - **Refused:** denied, the blades close again and shake once (`refuse`), and the label becomes
 *   the reason ("Camera blocked. Allow it in this device's settings"). The aperture is now an
 *   Escort whose gate lives outside the app: pressing it says the reason again, shakes, and, when
 *   [escortTo] names an identity, travels to the element marked
 *   `Modifier.conveyGateLocation(...)` with it (the place that explains where the setting is).
 *
 * It is itself a gate other acts can require ([ConveyApertureState.gate], satisfied while open),
 * and it registers itself as that gate's location, so an offer that needs the camera escorts here.
 *
 * Drawing: a canvas over the box, blades in [bladeColor] and hairline edges in [color] at half
 * strength. Each blade is a half-plane hinged on a pin outside the box; turning every blade by
 * the same angle about its pin leaves a regular hexagonal opening whose inradius is
 * [conveyApertureOpening].
 *
 * **Reduced motion** ([ConveyMotionPolicy.Rest]): the blades are set where they end, the hover
 * part is skipped and so is the shake; the words carry the rest. A polite live region says "Asking
 * for camera", "Camera open", "Camera closed" and the reason.
 *
 * Differences from convey-web: [content] is composed only while open (Compose has no `inert`, and
 * a preview should not start before the grant); asking is the [request] lambda (there are no
 * built-in requesters); the permission's changes are reported by the app ([ConveyApertureState.granted],
 * [ConveyApertureState.denied]) rather than read from a Permissions API.
 *
 * Jobs ([ConveyApertureJobs]): Warn (refused, it says why) and Report (its state), and the derived
 * Invite (it is the request), Locate (it is where the feed will be) and Receive (the feed lands
 * where it was asked for).
 *
 * @param bladeColor The blades; the neutral `#262626` by default (no hue).
 * @param color The blade edges and the label; defaults to the content colour.
 * @param escortTo The identity of the gate location a refused press travels to.
 */
@Composable
fun ConveyAperture(
    state: ConveyApertureState,
    modifier: Modifier = Modifier,
    bladeColor: Color = Color(0xFF262626),
    color: Color = Color.Unspecified,
    escortTo: String? = null,
    registry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    content: @Composable () -> Unit = {},
) {
    val rest = rememberConveyMotionPolicy() == ConveyMotionPolicy.Rest
    val scope = rememberCoroutineScope()
    val ink = color.takeOrElse { LocalContentColor.current }
    val open = state.phase == ConveyAperturePhase.Open

    val angle = remember { Animatable(ConveyApertureAngles.Closed) }
    val shake = remember { Animatable(0f) }
    val focusRequester = remember { FocusRequester() }
    val bringIntoView = remember { BringIntoViewRequester() }
    val owner = remember { Any() }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val shakePx = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.toPx() }

    // The blades go where the state sends them, on the meaning it names.
    LaunchedEffect(state.pose) {
        val pose = state.pose
        if (pose.serial == 0) return@LaunchedEffect
        if (rest || pose.meaning == "snap") angle.snapTo(pose.angle) else angle.animateTo(pose.angle, grammar[pose.meaning])
    }
    // The hover/focus tell.
    LaunchedEffect(hovered || focused) { state.hover(hovered || focused, rest) }
    // A refusal shakes once.
    LaunchedEffect(state.shakes) {
        if (state.shakes > 0 && !rest) shake.playRefuseShake(grammar)
    }
    // A press on a refused aperture shakes, then goes on to where the setting is explained.
    LaunchedEffect(state.escorts) {
        if (state.escorts == 0) return@LaunchedEffect
        if (!rest) shake.playRefuseShake(grammar)
        if (state.mayEscort() && escortTo != null) registry.escortTo(escortTo)
    }
    // It is where its identity lives, so an act that needs it can escort here.
    DisposableEffect(state.identity, registry) {
        registry.register(state.identity, owner) {
            bringIntoView.bringIntoView()
            focusRequester.requestFocus()
        }
        onDispose { registry.unregister(state.identity, owner) }
    }

    Box(modifier.conveyEmploymentOf(declared = ConveyApertureDeclaredJobs, derived = ConveyApertureDerivedJobs, ambient = false)) {
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer { translationX = conveyRefuseShakeOffset(shake.value, shakePx) }
            .bringIntoViewRequester(bringIntoView)
            .focusRequester(focusRequester)
            .hoverable(interaction)
            .then(
                if (open) {
                    Modifier
                } else {
                    Modifier
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClickLabel = if (state.phase == ConveyAperturePhase.Refused) "Show where to allow it" else "Open",
                            role = Role.Button,
                        ) { scope.launch { state.engage() } }
                        .semantics(mergeDescendants = true) {
                            contentDescription = state.description()
                            stateDescription = when (state.phase) {
                                ConveyAperturePhase.Asking -> "Asking"
                                ConveyAperturePhase.Refused -> "Refused"
                                else -> "Closed"
                            }
                        }
                },
            ),
    ) {
        if (open) Box(Modifier.fillMaxSize()) { content() }
        Canvas(Modifier.fillMaxSize()) {
            // The iris is drawn over a 2-unit square that covers the box, centred on it.
            val unit = max(size.width, size.height) / 2f
            val cx = size.width / 2f
            val cy = size.height / 2f
            val hairline = 1.dp.toPx() / unit
            val edge = ink.copy(alpha = ink.alpha * 0.5f)
            // Two passes over the same six pins: the blades, then every blade's leading edge on
            // top of them all, so the edges read as a pinwheel (a plain stacking order would hide
            // all but the top blade's).
            for (pass in 0..1) {
                for (k in 0 until 6) {
                    val theta = k * 60f
                    val rad = theta * PI.toFloat() / 180f
                    withTransform({
                        translate(cx + ConveyAperturePin * cos(rad) * unit, cy + ConveyAperturePin * sin(rad) * unit)
                        rotate(theta + 180f + angle.value, pivot = Offset.Zero)
                        scale(unit, unit, pivot = Offset.Zero)
                    }) {
                        if (pass == 0) {
                            drawRect(bladeColor, topLeft = Offset(-4f, 0f), size = Size(8f, 4f))
                        } else {
                            drawLine(edge, Offset(ConveyAperturePin, 0f), Offset(4f, 0f), strokeWidth = hairline)
                        }
                    }
                }
            }
        }
        if (!open) {
            Text(
                if (state.phase == ConveyAperturePhase.Refused) state.reason else state.name,
                fontSize = 12.sp,
                color = ink,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, end = 10.dp, bottom = 8.dp)
                    .alpha(0.62f),
            )
        }
    }
    // Outside the pressable's merged node, so the words are their own node.
    Box(
        Modifier
            .size(1.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = state.announcement
            },
    )
    }
}
