package compose.conveyance.foundation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.observePresses
import compose.conveyance.rememberConveyMotionPolicy
import kotlin.math.hypot

/*
 * The framework's replacement for cascade-warning modals ("Deleting this project will also remove
 * 14 builds and 3 webhooks. Type the name to confirm").
 *
 * Implements `test.necessary-detail` and `reversibility.irreversible-opt-out`: when you pull one
 * thread in woven cloth, everything attached to it moves before anything tears. Hovering, focusing,
 * or pressing a source Act pulls every visible dependent elastically toward it on `morph` and draws
 * a tension filament (dashed when reversible, solid when irreversible). Off-screen dependents
 * aggregate into a compact edge count rather than being hidden or placed in a modal.
 */

/** Everything a tug relationship does (`employment.jobs`). */
val ConveyTugJobs: Set<ConveyJob> = setOf(
    ConveyJob.Warn,
    ConveyJob.Report,
    ConveyJob.Group,
    ConveyJob.Locate,
    ConveyJob.Identify,
    ConveyJob.Receive,
)

private val ConveyTugDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Warn, ConveyJob.Report, ConveyJob.Group, ConveyJob.Locate)
private val ConveyTugDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Identify, ConveyJob.Receive)

/** One declared structural dependency between [dependentId] and [parentId]. */
@Immutable
data class ConveyTugLink(
    val dependentId: String,
    val parentId: String,
    val label: String,
)

/**
 * Pure elastic displacement vector for a dependent at [fromCenter] pulled toward a source at
 * [toCenter] under [tension] (`0f..1f`), capped at [maxDisplacementPx].
 */
fun conveyTugOffset(
    fromCenter: Offset,
    toCenter: Offset,
    tension: Float,
    maxDisplacementPx: Float,
): Offset {
    val t = tension.coerceIn(0f, 1f)
    if (t <= 0f || maxDisplacementPx <= 0f) return Offset.Zero
    val dx = toCenter.x - fromCenter.x
    val dy = toCenter.y - fromCenter.y
    val dist = hypot(dx, dy)
    if (dist <= 0.001f) return Offset.Zero
    val mag = (maxDisplacementPx * t).coerceAtMost(dist * 0.25f)
    return Offset(dx / dist * mag, dy / dist * mag)
}

/** Deterministic screen-reader announcement of the blast radius (`access.semantic-layer`). */
fun conveyTugAnnouncement(
    visibleDependents: List<ConveyTugLink>,
    offscreenDependents: List<ConveyTugLink>,
): String {
    val total = visibleDependents.size + offscreenDependents.size
    if (total == 0) return ""
    val preview = (visibleDependents + offscreenDependents).take(3).joinToString(", ") { it.label }
    val extra = if (offscreenDependents.isNotEmpty()) {
        " (${offscreenDependents.size} off screen)"
    } else {
        ""
    }
    val noun = if (total == 1) "item" else "items"
    return "Affects $total $noun$extra: $preview"
}

/** State holder for [ConveyTugHost]. */
@Stable
class ConveyTugState {
    var activeSourceId by mutableStateOf<String?>(null)
        private set

    var tension by mutableFloatStateOf(0f)
        private set

    var activeReversible by mutableStateOf(true)
        private set

    internal val links = mutableStateMapOf<String, ConveyTugLink>()
    internal val sourceCenters = mutableStateMapOf<String, Offset>()
    internal val dependentBounds = mutableStateMapOf<String, Rect>()

    fun engage(sourceId: String, tension: Float, reversible: Boolean = true) {
        require(sourceId.isNotBlank()) { "sourceId must not be blank" }
        activeSourceId = sourceId
        this.tension = tension.coerceIn(0f, 1f)
        activeReversible = reversible
    }

    fun release(sourceId: String? = null) {
        if (sourceId == null || activeSourceId == sourceId) {
            activeSourceId = null
            tension = 0f
        }
    }

    fun registerDependent(link: ConveyTugLink) {
        require(link.dependentId.isNotBlank()) { "dependentId must not be blank" }
        require(link.parentId.isNotBlank()) { "parentId must not be blank" }
        links[link.dependentId] = link
    }

    fun unregisterDependent(dependentId: String) {
        links.remove(dependentId)
        dependentBounds.remove(dependentId)
    }

    fun dependentsOf(parentId: String): List<ConveyTugLink> =
        links.values.filter { it.parentId == parentId }

    /**
     * Imports relational links from a [ConveyThreadState] graph so gathering ([ConveyThread]) and
     * cascade impact preview ([ConveyTug]) share one single source of truth.
     */
    fun importThreadLinks(
        threadLinks: List<ConveyThreadLink>,
        labelOf: (String) -> String = { it },
    ) {
        threadLinks.forEach { link ->
            registerDependent(
                ConveyTugLink(
                    dependentId = link.toId,
                    parentId = link.fromId,
                    label = labelOf(link.toId),
                ),
            )
        }
    }
}

/** Remembers a [ConveyTugState] across recompositions. */
@Composable
fun rememberConveyTugState(): ConveyTugState = remember { ConveyTugState() }

/**
 * Marks a consequential trigger as a tug source. Hovering or focusing applies light tension
 * (`0.35f`); pressing applies full tension (`1f`), so on touch the warning is there while the finger
 * is down, before the act it warns about runs on release. The press is observed, never consumed: put
 * this on the control itself or on a box around it.
 */
fun Modifier.conveyTugSource(
    state: ConveyTugState,
    id: String,
    reversible: Boolean = true,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    // The control this wraps owns its own press and focus, so both are observed from here rather than
    // read from an interaction source nothing feeds.
    var focused by remember { mutableStateOf(false) }
    var pressed by remember { mutableStateOf(false) }

    LaunchedEffect(id, hovered, focused, pressed, reversible) {
        when {
            pressed -> state.engage(id, 1f, reversible)
            hovered || focused -> state.engage(id, 0.35f, reversible)
            else -> state.release(id)
        }
    }

    DisposableEffect(id) {
        onDispose {
            state.sourceCenters.remove(id)
            state.release(id)
        }
    }

    this
        .hoverable(interactionSource)
        .onFocusChanged { focused = it.hasFocus }
        .pointerInput(Unit) {
            observePresses(onPress = { pressed = true }, onEnd = { pressed = false })
        }
        .onGloballyPositioned { coords ->
            state.sourceCenters[id] = coords.boundsInRoot().center
        }
}

/**
 * Marks an element as structurally dependent on [of]. While [of] is engaged in [state], this
 * element leans elastically toward it on `morph` (or takes a static tension outline under `Rest`).
 */
fun Modifier.conveyDependent(
    state: ConveyTugState,
    id: String,
    of: String,
    label: String,
): Modifier = composed {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val density = LocalDensity.current
    val maxDispPx = with(density) { 8.dp.toPx() }

    DisposableEffect(id, of, label) {
        state.registerDependent(ConveyTugLink(dependentId = id, parentId = of, label = label))
        onDispose { state.unregisterDependent(id) }
    }

    val isPulled = state.activeSourceId == of && state.tension > 0f
    val targetTension = if (isPulled) state.tension else 0f
    val animatedTension by animateFloatAsState(
        targetValue = targetTension,
        animationSpec = if (isPulled) grammar["morph"] else grammar["dismiss"],
        label = "conveyTugTension",
    )

    val sourceCenter = state.sourceCenters[of]
    val myCenter = state.dependentBounds[id]?.center
    val offset = if (policy == ConveyMotionPolicy.Rest || sourceCenter == null || myCenter == null) {
        Offset.Zero
    } else {
        conveyTugOffset(myCenter, sourceCenter, animatedTension, maxDispPx)
    }

    val outlineColor = LocalConveyStyle.current.palette.error.copy(alpha = if (isPulled) 0.7f else 0f)

    this
        .conveyEmploymentOf(
            declared = ConveyTugDeclaredJobs,
            derived = ConveyTugDerivedJobs,
            ambient = false,
        )
        .conveyJobEvidence(if (isPulled) setOf(ConveyJob.Warn, ConveyJob.Group) else emptySet())
        .onGloballyPositioned { coords ->
            state.dependentBounds[id] = coords.boundsInRoot()
        }
        .graphicsLayer {
            translationX = offset.x
            translationY = offset.y
        }
        .then(
            if (isPulled && policy == ConveyMotionPolicy.Rest) {
                Modifier.border(1.dp, outlineColor, RoundedCornerShape(8.dp))
            } else {
                Modifier
            },
        )
}

/**
 * Surface host for [ConveyTugState]. Draws tension filaments between the engaged source and its
 * visible dependents, aggregates off-screen dependents into a clickable edge pill, and announces
 * the blast radius in a polite live region.
 */
@Composable
fun ConveyTugHost(
    state: ConveyTugState,
    modifier: Modifier = Modifier,
    onJumpToOffscreen: ((ConveyTugLink) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    var hostBounds by remember { mutableStateOf<Rect?>(null) }
    val filamentColor = LocalConveyStyle.current.palette.error.copy(alpha = 0.55f)
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    val activeSource = state.activeSourceId
    val allDependents = if (activeSource != null) state.dependentsOf(activeSource) else emptyList()
    val visibleDependents = allDependents.filter { link ->
        val b = state.dependentBounds[link.dependentId]
        val hb = hostBounds
        b != null && hb != null && hb.overlaps(b)
    }
    val offscreenDependents = allDependents.filter { it !in visibleDependents }
    val announcement = if (activeSource != null && state.tension > 0f) {
        conveyTugAnnouncement(visibleDependents, offscreenDependents)
    } else {
        ""
    }

    Box(
        modifier = modifier.onGloballyPositioned { coords ->
            hostBounds = coords.boundsInRoot()
        },
    ) {
        content()

        if (announcement.isNotEmpty()) {
            Box(
                Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                },
            )
        }

        val sourceCenter = activeSource?.let { state.sourceCenters[it] }
        val hb = hostBounds
        if (sourceCenter != null && hb != null && state.tension > 0f && visibleDependents.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) {
                val origin = Offset(sourceCenter.x - hb.left, sourceCenter.y - hb.top)
                val effect = if (state.activeReversible) dashEffect else null
                visibleDependents.forEach { link ->
                    val depCenter = state.dependentBounds[link.dependentId]?.center ?: return@forEach
                    val target = Offset(depCenter.x - hb.left, depCenter.y - hb.top)
                    drawLine(
                        color = filamentColor,
                        start = origin,
                        end = target,
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = effect,
                    )
                }
            }
        }

        if (offscreenDependents.isNotEmpty() && state.tension > 0f) {
            val firstOffscreen = offscreenDependents.first()
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(LocalConveyStyle.current.palette.errorContainer)
                    .clickable(enabled = onJumpToOffscreen != null) {
                        onJumpToOffscreen?.invoke(firstOffscreen)
                    }
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = "${offscreenDependents.size} more affected off screen"
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "+${offscreenDependents.size}",
                    fontSize = 12.sp,
                    color = LocalConveyStyle.current.palette.onErrorContainer,
                )
            }
        }
    }
}
