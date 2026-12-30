package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Verb
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.forAct
import compose.conveyance.rememberConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.timingOf

/**
 * `continuity.antecedent`: "Nothing appears from nowhere and nothing goes nowhere."
 *
 * If tapping a row opens a detail view, the row *becomes* the detail view. Cross-fades and
 * teleports destroy the mental map a person builds of a system they have never seen; a
 * destination cannot be declared without naming the element it grows out of.
 *
 * [ConveyEnter] is that declaration for navigation between composables/destinations, the way
 * [ConveyMorphControl] is it for one control becoming another and [ConveyMigration] is it for
 * an empty state's control becoming its permanent corner position. The element marked with
 * [Modifier.conveyOrigin] records where it was on screen; the [ConveyEnter] that follows it
 * grows from that recorded position to fill its own space, instead of appearing from nowhere.
 *
 * ```kotlin
 * // In the list:
 * MessageRow(
 *     message,
 *     modifier = Modifier
 *         .conveyOrigin(message.id)
 *         .clickable { selected = message },
 * )
 *
 * // In the destination:
 * selected?.let { message ->
 *     ConveyEnter(key = message.id) {
 *         MessageDetail(message)
 *     }
 * }
 * ```
 *
 * This is a scale/translate approximation of a shared-element transition — the destination's
 * whole box grows from the origin element's last recorded bounds to its own, rather than a true
 * per-element content morph. It has not been visually verified against a real display in the
 * environment this was built in; try it on a real target before trusting the feel of it.
 *
 * @param key Identifies which origin to grow from. Must match the key passed to
 *   [Modifier.conveyOrigin] on the element that led here.
 * @param registry Where origins are recorded. Defaults to the nearest [compose.conveyance.ConveySystem]'s;
 *   only override this if [Modifier.conveyOrigin] elsewhere is also using a non-default registry.
 * @param grammar Motion vocabulary. Uses the "navigate" meaning — this literally is one.
 * @param content The destination's content. Composed once and grown into; it does not receive
 *   the animation progress, since [ConveyEnter] applies it to the whole box, not per-element.
 */
@Composable
fun ConveyEnter(
    key: Any,
    registry: ConveyOriginRegistry = LocalConveyOriginRegistry.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    ConveyEnterHost(key, registry, grammar["navigate"], modifier, content)
}

/** Whether what an act of [verb] opens grows out of the element that offered it. */
internal fun conveyOpens(verb: Verb): Boolean = verb == Verb.Enter || verb == Verb.Reveal

/**
 * [ConveyEnter] for what [act] opened: its content grows out of the `ConveyOffer(act = ...)` that was
 * pressed, which marks itself as the origin, on the act's own timing ([timingOf] its verb: `navigate`
 * for an `Act.enter`, `reveal` for an `Act.reveal`) at its own weight. Any other act opens nothing and
 * is refused with an [IllegalArgumentException].
 */
@Composable
fun ConveyEnter(
    act: Act,
    registry: ConveyOriginRegistry = LocalConveyOriginRegistry.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    require(conveyOpens(act.verb)) { "ConveyEnter(act = ${act.id}): a ${act.verb} opens nothing to enter." }
    val spec = remember(grammar, act.verb, act.weight) { grammar.forAct(act).timingOf(act.verb) }
    ConveyEnterHost(act.id, registry, spec, modifier, content)
}

@Composable
private fun ConveyEnterHost(
    key: Any,
    registry: ConveyOriginRegistry,
    navigateSpec: AnimationSpec<Float>,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val policy = rememberConveyMotionPolicy()
    val progress = remember { Animatable(0f) }
    // Keyed on [key] like the origin: one ConveyEnter reused for another destination (the same
    // slot, a new key) measures itself again and grows from the new origin.
    var ownBounds by remember(key) { mutableStateOf<Rect?>(null) }
    val originBounds = remember(key) { registry.boundsFor(key) }

    // Remembers the key whose entrance has started, so a policy change alone (the effect restarts
    // on it) finishes or keeps the entrance rather than replaying it from the origin.
    val entered = remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(key, ownBounds, policy) {
        val fresh = entered.value != key
        if (ownBounds != null) entered.value = key
        if (ownBounds != null && originBounds != null && policy != ConveyMotionPolicy.Rest) {
            if (fresh) progress.snapTo(0f)
            if (progress.value < 1f) progress.animateTo(1f, navigateSpec)
        } else {
            // Under Rest the destination is simply there (a grammar a ConveySystem reduced is a
            // snap already; this covers a Rest policy provided without one).
            // No recorded origin (e.g. a deep link straight to this destination) -- nothing to
            // grow from, so there is nothing dishonest about just appearing.
            progress.snapTo(1f)
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                if (ownBounds == null) ownBounds = coordinates.boundsInRoot()
            }
            .graphicsLayer {
                val own = ownBounds
                val origin = originBounds
                if (own != null && origin != null && own.width > 0f && own.height > 0f) {
                    val p = progress.value
                    scaleX = lerp(origin.width / own.width, 1f, p)
                    scaleY = lerp(origin.height / own.height, 1f, p)
                    translationX = lerp(origin.center.x - own.center.x, 0f, p)
                    translationY = lerp(origin.center.y - own.center.y, 0f, p)
                }
            },
    ) {
        content()
    }
}

/**
 * Marks this element as the place [ConveyEnter] with a matching [key] grows out of. Records
 * this element's root-relative bounds on every layout pass, so a later [ConveyEnter] can start
 * its transition from wherever this element currently is.
 */
fun Modifier.conveyOrigin(
    key: Any,
    registry: ConveyOriginRegistry? = null,
): Modifier = this.composed {
    val resolvedRegistry = registry ?: LocalConveyOriginRegistry.current
    this.onGloballyPositioned { coordinates ->
        resolvedRegistry.register(key, coordinates.boundsInRoot())
    }
}

/**
 * Tracks the last recorded on-screen bounds of every [Modifier.conveyOrigin]-marked element.
 *
 * An origin is kept after its element leaves the screen (that is the point: the row a detail
 * view grows from is usually gone by the time the detail enters), so the registry does not
 * forget an origin on dispose. It keeps the [capacity] most recently laid-out origins instead and
 * forgets the oldest, so a long scrolling list does not grow it without bound.
 */
@Stable
class ConveyOriginRegistry(val capacity: Int = DEFAULT_CAPACITY) {
    init {
        require(capacity > 0) { "ConveyOriginRegistry needs a capacity of at least 1, got $capacity" }
    }

    private val bounds = LinkedHashMap<Any, Rect>()

    internal fun register(key: Any, rect: Rect) {
        // Re-inserting moves the key to the newest end, so eviction drops the least recently laid out.
        bounds.remove(key)
        bounds[key] = rect
        while (bounds.size > capacity) bounds.remove(bounds.keys.first())
    }

    /** The last recorded bounds for [key], or null if nothing marked with it has laid out yet (or it was evicted). */
    fun boundsFor(key: Any): Rect? = bounds[key]

    /** How many origins are remembered. */
    val size: Int get() = bounds.size

    companion object {
        /** The default [capacity]: far more origins than one screen holds. */
        const val DEFAULT_CAPACITY: Int = 256
    }
}

/**
 * The [ConveyOriginRegistry] of the nearest [compose.conveyance.ConveySystem], so two windows or
 * screens can each have an origin keyed `"message-1"` without growing from each other's rows.
 *
 * Outside any system this is one registry shared by everything in the process; wrap a surface in
 * [compose.conveyance.ConveySystem] (or provide your own registry here) before keys could collide.
 */
val LocalConveyOriginRegistry = staticCompositionLocalOf { ConveyOriginRegistry() }

private fun lerp(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction
