package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.rememberConveyMotionPolicy

/**
 * The Acts a surface offers, and where each one lives: every [ConveyOffer] given an `act` inside a
 * [compose.conveyance.ConveySystem] registers itself here, with its act, its purpose and its place
 * on screen. [ConveySummons] reads it, so the list of things a person can do on a surface is
 * derived from the surface itself, never typed out a second time as a command list
 * (`foundation.derive`). In memory, one per system, like the other registries.
 */
@Stable
class ConveyActRegistry {
    private val list = mutableStateListOf<ConveyActEntry>()
    private val invokeListeners = mutableListOf<(Act) -> Unit>()

    /** Every registered act, in reading order on screen (top to bottom, then leading to trailing); unplaced ones last. */
    val entries: List<ConveyActEntry>
        get() = list.sortedWith(
            compareBy<ConveyActEntry> { it.bounds == null }
                .thenBy { it.bounds?.top ?: 0f }
                .thenBy { it.bounds?.left ?: 0f },
        )

    val size: Int get() = list.size

    internal fun register(entry: ConveyActEntry) {
        if (entry !in list) list += entry
    }

    internal fun unregister(entry: ConveyActEntry) {
        list -= entry
    }

    /** Calls [listener] with each act a registered offer genuinely invokes. Returns the way to stop. */
    internal fun onInvoke(listener: (Act) -> Unit): () -> Unit {
        invokeListeners += listener
        return { invokeListeners -= listener }
    }

    internal fun reportInvoke(act: Act) {
        for (listener in invokeListeners.toList()) listener(act)
    }
}

/** The [ConveyActRegistry] of the nearest [compose.conveyance.ConveySystem], or null outside one. */
val LocalConveyActRegistry = staticCompositionLocalOf<ConveyActRegistry?> { null }

/** How [ConveySummons] is presenting a registered act. */
internal enum class ConveySummonsPosture { None, Lifted, Receded }

/** One registered act: what it is, what it says it is for, where it is, and how to reach it. */
@Stable
class ConveyActEntry internal constructor(val act: Act, purpose: String) {
    /** The offer's purpose: its accessible name, and words a summons can find it by. */
    var purpose: String by mutableStateOf(purpose)
        internal set

    /** The offer's bounds in the root, or null before it is placed. */
    var bounds: Rect? by mutableStateOf(null)
        internal set

    /** The jobs the offer earns as it stands, the same ones its employment is registered with. */
    var jobs: Set<ConveyJob> by mutableStateOf(emptySet())
        internal set

    internal var posture: ConveySummonsPosture by mutableStateOf(ConveySummonsPosture.None)
    internal var active: Boolean by mutableStateOf(false)
    internal var tells: Int by mutableIntStateOf(0)

    /** Scrolls the offer into view and focuses it. Set by the offer. */
    internal var escort: suspend () -> Unit = {}

    /** Scrolls the offer into view without moving focus. Set by the offer. */
    internal var reveal: suspend () -> Unit = {}

    /** Presses the offer through its own path (gates, escort and phase rules included). Set by the offer. */
    internal var press: () -> Unit = {}
}

/**
 * How a registered offer stands while a [ConveySummons] searches: a match lifts toward the person
 * (4 dp up, 1.04 scale, on `reveal`), the rest recede (0.97 scale, 0.35 alpha, on `dismiss`), and
 * both return on `morph`. Under [ConveyMotionPolicy.Rest] nothing moves: a match gains a 1 dp
 * outline and the rest fade, at once. The active match carries a 2 dp outline under every policy.
 * A chosen offer shows itself with one Tell: a 1.06 scale pulse on `tell`.
 */
internal fun Modifier.conveySummonsPosture(entry: ConveyActEntry, grammar: ConveyGrammar): Modifier = composed {
    val rest = rememberConveyMotionPolicy() == ConveyMotionPolicy.Rest
    val posture = entry.posture
    val meaning = when (posture) {
        ConveySummonsPosture.Lifted -> "reveal"
        ConveySummonsPosture.Receded -> "dismiss"
        ConveySummonsPosture.None -> "morph"
    }
    val scale by animateFloatAsState(
        when {
            rest -> 1f
            posture == ConveySummonsPosture.Lifted -> 1.04f
            posture == ConveySummonsPosture.Receded -> 0.97f
            else -> 1f
        },
        grammar[meaning],
        label = "ConveySummonsScale",
    )
    val lift by animateFloatAsState(
        if (!rest && posture == ConveySummonsPosture.Lifted) -4f else 0f,
        grammar[meaning],
        label = "ConveySummonsLift",
    )
    val alpha by animateFloatAsState(
        if (posture == ConveySummonsPosture.Receded) 0.35f else 1f,
        grammar[meaning],
        label = "ConveySummonsAlpha",
    )
    val tell = remember { Animatable(0f) }
    LaunchedEffect(entry.tells) {
        if (entry.tells > 0) {
            tell.snapTo(0f)
            tell.animateTo(1f, grammar["tell"])
            tell.snapTo(0f)
        }
    }
    val ink = LocalContentColor.current
    val outlineWidth = when {
        entry.active -> 2.dp
        rest && posture == ConveySummonsPosture.Lifted -> 1.dp
        else -> 0.dp
    }
    this
        .graphicsLayer {
            val pulse = 1f + 0.06f * conveyTellBump(tell.value)
            scaleX = scale * pulse
            scaleY = scale * pulse
            translationY = lift.dp.toPx()
            this.alpha = alpha
        }
        .drawWithContent {
            drawContent()
            if (outlineWidth > 0.dp) {
                val gap = 4.dp.toPx()
                val w = outlineWidth.toPx()
                drawRect(
                    color = ink,
                    topLeft = Offset(-gap, -gap),
                    size = Size(size.width + 2 * gap, size.height + 2 * gap),
                    style = Stroke(width = w),
                )
            }
        }
}

/** The Tell pulse's shape at progress [t]: up to 1 at 30 %, back to 0 at the end (convey-web's keyframes). */
internal fun conveyTellBump(t: Float): Float {
    val p = t.coerceIn(0f, 1f)
    return if (p <= 0.3f) p / 0.3f else (1f - p) / 0.7f
}
