package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Act
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.conveyJobEvidence
import compose.conveyance.forAct
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.delay

/*
 * The framework's implementation of `one-element.durable-process`:
 *
 *   "Sometimes an action creates a process that genuinely outlives the originating control: a
 *    build, deployment, render, sync, import or job. That does not justify an unrelated global
 *    spinner. The process has become a Subject of its own and receives a stable identity, and the
 *    handoff from action to process is made visible."
 *
 * Replaces background-job drawers, download trays, and "Export running in background" toasts.
 *
 * Work starts in place on the originating control. If it finishes before [ConveyBatonState.handoffAfterMillis]
 * without an explicit [ConveyBatonState.handoff], it settles in place and no second object is ever
 * created. Once it outlives the control, a baton pinches off from the origin (`conveyOrigin`) and
 * flies on `morph` into the surface's [conveyBatonDock], becoming a living Subject with its own
 * trailing-edge Yield progress, completion action, or inline refusal and retry.
 */

/** Everything a baton does (`employment.jobs`). */
val ConveyBatonJobs: Set<ConveyJob> = setOf(
    ConveyJob.Progress,
    ConveyJob.Report,
    ConveyJob.Interrupt,
    ConveyJob.Confirm,
    ConveyJob.Invite,
    ConveyJob.Identify,
    ConveyJob.Receive,
)

private val ConveyBatonDeclaredJobs: Set<ConveyJob> =
    setOf(ConveyJob.Progress, ConveyJob.Report, ConveyJob.Interrupt, ConveyJob.Confirm)
private val ConveyBatonDerivedJobs: Set<ConveyJob> =
    setOf(ConveyJob.Invite, ConveyJob.Identify, ConveyJob.Receive)

/** Where a durable process is in its handoff lifecycle. */
enum class ConveyBatonPhase {
    /** Still running inside the originating control; no baton has been docked yet. */
    InPlace,

    /** Pinched off from the originating control and travelling toward [conveyBatonDock]. */
    HandingOff,

    /** Docked as its own Subject and still working. */
    Running,

    /** Finished and waiting in the dock to be opened or dismissed. */
    Done,

    /** Failed in the dock; holds the reason and inline retry in place. */
    Failed,
}

/** Snapshot of one durable process tracked by [ConveyBatonState]. */
@Immutable
data class ConveyBatonItem(
    val id: String,
    val label: String,
    val originKey: String,
    val phase: ConveyBatonPhase,
    val progress: Float? = null,
    val detail: String? = null,
    /** The act this process carries out, when it is one: the flight to the dock moves at its weight. */
    val act: Act? = null,
) {
    /** True once the process has left its originating control and lives in the dock. */
    val isDocked: Boolean
        get() = phase == ConveyBatonPhase.Running ||
            phase == ConveyBatonPhase.Done ||
            phase == ConveyBatonPhase.Failed
}

/**
 * Pure FLIP geometry for a baton flying from [origin] to [dock] at progress [t] (`0f..1f`).
 */
fun conveyBatonInterpolatedRect(origin: Rect, dock: Rect, t: Float): Rect {
    val p = t.coerceIn(0f, 1f)
    return Rect(
        left = origin.left + (dock.left - origin.left) * p,
        top = origin.top + (dock.top - origin.top) * p,
        right = origin.right + (dock.right - origin.right) * p,
        bottom = origin.bottom + (dock.bottom - origin.bottom) * p,
    )
}

/** Deterministic screen-reader announcement for a baton's current phase (`access.semantic-layer`). */
fun conveyBatonAnnouncement(item: ConveyBatonItem): String = when (item.phase) {
    ConveyBatonPhase.InPlace -> "${item.label} working"
    ConveyBatonPhase.HandingOff -> "${item.label} moved to active work"
    ConveyBatonPhase.Running -> {
        val pct = item.progress?.let { " ${(it.coerceIn(0f, 1f) * 100f).toInt()} percent" }.orEmpty()
        "${item.label} running$pct"
    }
    ConveyBatonPhase.Done -> {
        val detail = item.detail?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
        "${item.label} finished$detail. Press to open"
    }
    ConveyBatonPhase.Failed -> {
        val reason = item.detail?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
        "${item.label} failed$reason. Press to retry"
    }
}

/**
 * State holder for [ConveyBatonHost]. Tracks durable processes from in-place start through
 * pinch-off handoff to completion, failure, or dismissal.
 *
 * @param handoffAfterMillis how long an [ConveyBatonPhase.InPlace] item stays in its originating
 *   control before automatically handing off to the dock. Pass `Long.MAX_VALUE` to hand off only
 *   when [handoff] is called explicitly.
 */
@Stable
class ConveyBatonState(
    val handoffAfterMillis: Long = 1200L,
) {
    init {
        require(handoffAfterMillis >= 0L) { "handoffAfterMillis must be non-negative, was $handoffAfterMillis" }
    }

    private val _items = mutableStateListOf<ConveyBatonItem>()

    /** All active processes in start order. */
    val items: List<ConveyBatonItem> get() = _items

    /** Processes currently living in the dock (`Running`, `Done`, `Failed`). */
    val dockedItems: List<ConveyBatonItem> get() = _items.filter { it.isDocked }

    /** Looks up a process by [id], or null if not present. */
    fun item(id: String): ConveyBatonItem? = _items.firstOrNull { it.id == id }

    /**
     * Starts tracking a process in its originating control ([originKey]).
     * If [id] is already tracked, it is replaced.
     */
    fun start(
        id: String,
        label: String,
        originKey: String,
        act: Act? = null,
    ) {
        require(id.isNotBlank()) { "ConveyBaton id must not be blank" }
        require(label.isNotBlank()) { "ConveyBaton label must not be blank" }
        require(originKey.isNotBlank()) { "ConveyBaton originKey must not be blank" }
        val resolvedLabel = label.trim()
        val next = ConveyBatonItem(
            id = id,
            label = resolvedLabel,
            originKey = originKey,
            phase = ConveyBatonPhase.InPlace,
            detail = act?.id?.value,
            act = act,
        )
        val idx = _items.indexOfFirst { it.id == id }
        if (idx >= 0) _items[idx] = next else _items.add(next)
    }

    /** Hands an [ConveyBatonPhase.InPlace] process off to the dock. No-op if already handed off. */
    fun handoff(id: String) {
        update(id) { current ->
            if (current.phase == ConveyBatonPhase.InPlace) {
                current.copy(phase = ConveyBatonPhase.HandingOff)
            } else {
                current
            }
        }
    }

    /** Marks the flight animation complete so the baton settles into [ConveyBatonPhase.Running]. */
    fun finishHandoff(id: String) {
        update(id) { current ->
            if (current.phase == ConveyBatonPhase.HandingOff) {
                current.copy(phase = ConveyBatonPhase.Running)
            } else {
                current
            }
        }
    }

    /** Updates determinate progress (`0f..1f`) or `null` for indeterminate work. */
    fun progress(id: String, fraction: Float?) {
        val clamped = fraction?.coerceIn(0f, 1f)
        update(id) { it.copy(progress = clamped) }
    }

    /**
     * Completes a process. If it never left its originating control ([ConveyBatonPhase.InPlace]),
     * it is removed so no unnecessary docked baton is created; otherwise it settles in the dock as
     * [ConveyBatonPhase.Done].
     */
    fun complete(id: String, detail: String? = null) {
        val idx = _items.indexOfFirst { it.id == id }
        if (idx < 0) return
        val current = _items[idx]
        if (current.phase == ConveyBatonPhase.InPlace) {
            _items.removeAt(idx)
        } else {
            _items[idx] = current.copy(
                phase = ConveyBatonPhase.Done,
                progress = 1f,
                detail = detail,
            )
        }
    }

    /** Marks a process as [ConveyBatonPhase.Failed] with [reason], holding retry in place. */
    fun fail(id: String, reason: String) {
        require(reason.isNotBlank()) { "Failure reason must not be blank" }
        update(id) { current ->
            current.copy(
                phase = ConveyBatonPhase.Failed,
                detail = reason.trim(),
            )
        }
    }

    /** Removes a process from the host. */
    fun dismiss(id: String) {
        _items.removeAll { it.id == id }
    }

    private inline fun update(id: String, transform: (ConveyBatonItem) -> ConveyBatonItem) {
        val idx = _items.indexOfFirst { it.id == id }
        if (idx >= 0) _items[idx] = transform(_items[idx])
    }
}

/** Remembers a [ConveyBatonState] across recompositions. */
@Composable
fun rememberConveyBatonState(handoffAfterMillis: Long = 1200L): ConveyBatonState =
    remember(handoffAfterMillis) { ConveyBatonState(handoffAfterMillis) }

@Stable
internal class ConveyBatonDockCoords {
    var dockBoundsInRoot by mutableStateOf<Rect?>(null)
    var hostOriginInRoot by mutableStateOf(Offset.Zero)
}

internal val LocalConveyBatonDock: ProvidableCompositionLocal<ConveyBatonDockCoords?> =
    compositionLocalOf { null }

/**
 * Marks where handed-off batons land inside a [ConveyBatonHost]: they fly to this element. For a dock
 * you draw yourself; [ConveyBatonDock] marks itself. Outside a host it does nothing.
 */
fun Modifier.conveyBatonDock(): Modifier = composed {
    val dock = LocalConveyBatonDock.current
    if (dock == null) {
        Modifier
    } else {
        Modifier.onGloballyPositioned { coords -> dock.dockBoundsInRoot = coords.boundsInRoot() }
    }
}

/**
 * Composable dock slot that registers its bounds with the enclosing [ConveyBatonHost] and renders
 * all docked batons in one continuous place.
 */
@Composable
fun ConveyBatonDock(
    state: ConveyBatonState,
    modifier: Modifier = Modifier,
    onOpen: (ConveyBatonItem) -> Unit = {},
    onRetry: (ConveyBatonItem) -> Unit = {},
    onCancel: ((ConveyBatonItem) -> Unit)? = null,
) {
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()

    Row(
        modifier = modifier.conveyBatonDock(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        state.dockedItems.forEach { item ->
            ConveyBatonPill(
                item = item,
                grammar = grammar,
                policy = policy,
                canCancel = onCancel != null,
                onPress = {
                    when (item.phase) {
                        ConveyBatonPhase.Running -> onCancel?.invoke(item)
                        ConveyBatonPhase.Done -> {
                            onOpen(item)
                            state.dismiss(item.id)
                        }
                        ConveyBatonPhase.Failed -> onRetry(item)
                        else -> Unit
                    }
                },
            )
        }
    }
}

/**
 * Surface host for [ConveyBatonState]. Coordinates timed handoffs, draws the pinch-off flight
 * capsule from each item's `conveyOrigin(originKey)` to [ConveyBatonDock], and announces state
 * transitions in a polite live region.
 */
@Composable
fun ConveyBatonHost(
    state: ConveyBatonState,
    modifier: Modifier = Modifier,
    onOpen: (ConveyBatonItem) -> Unit = {},
    onRetry: (ConveyBatonItem) -> Unit = {},
    onCancel: ((ConveyBatonItem) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val dockCoords = remember { ConveyBatonDockCoords() }
    val originRegistry = LocalConveyOriginRegistry.current
    val grammar = LocalConveyGrammar.current
    val policy = rememberConveyMotionPolicy()
    val accent = LocalConveyStyle.current.palette.primary

    // Auto-handoff InPlace items once they outlive handoffAfterMillis.
    state.items.filter { it.phase == ConveyBatonPhase.InPlace }.forEach { item ->
        LaunchedEffect(item.id, state.handoffAfterMillis) {
            if (state.handoffAfterMillis < Long.MAX_VALUE) {
                delay(state.handoffAfterMillis)
                state.handoff(item.id)
            }
        }
    }

    // Track latest announcement for assistive tech.
    val announcement = state.items.lastOrNull()?.let(::conveyBatonAnnouncement).orEmpty()

    CompositionLocalProvider(LocalConveyBatonDock provides dockCoords) {
        Box(
            modifier = modifier
                .onGloballyPositioned { coords ->
                    dockCoords.hostOriginInRoot = coords.boundsInRoot().topLeft
                },
        ) {
            content()

            // Polite live region for baton lifecycle announcements.
            if (announcement.isNotEmpty()) {
                Box(
                    Modifier.semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = announcement
                    },
                )
            }

            // Flight overlay for HandingOff items.
            state.items.filter { it.phase == ConveyBatonPhase.HandingOff }.forEach { item ->
                val flightProgress = remember(item.id) { Animatable(0f) }
                LaunchedEffect(item.id, policy) {
                    if (policy == ConveyMotionPolicy.Rest) {
                        flightProgress.snapTo(1f)
                    } else {
                        flightProgress.snapTo(0f)
                        flightProgress.animateTo(1f, (item.act?.let(grammar::forAct) ?: grammar)["morph"])
                    }
                    state.finishHandoff(item.id)
                }

                val originRect = originRegistry.boundsFor(item.originKey)
                val dockRect = dockCoords.dockBoundsInRoot
                if (originRect != null && dockRect != null) {
                    val hostOffset = dockCoords.hostOriginInRoot
                    val rect = conveyBatonInterpolatedRect(originRect, dockRect, flightProgress.value)
                    Canvas(Modifier.fillMaxSize()) {
                        val localTopLeft = Offset(rect.left - hostOffset.x, rect.top - hostOffset.y)
                        val sz = Size(rect.width.coerceAtLeast(12f), rect.height.coerceAtLeast(12f))
                        val radius = minOf(sz.width, sz.height) / 2f
                        drawRoundRect(
                            color = accent.copy(alpha = 0.85f),
                            topLeft = localTopLeft,
                            size = sz,
                            cornerRadius = CornerRadius(radius, radius),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConveyBatonPill(
    item: ConveyBatonItem,
    grammar: ConveyGrammar,
    policy: ConveyMotionPolicy,
    canCancel: Boolean,
    onPress: () -> Unit,
) {
    val shake = remember(item.id) { Animatable(0f) }
    val density = LocalDensity.current
    val shakeAmpPx = with(density) { 6.dp.toPx() }

    LaunchedEffect(item.phase) {
        if (item.phase == ConveyBatonPhase.Failed && policy != ConveyMotionPolicy.Rest) {
            shake.playRefuseShake(grammar)
        }
    }

    val shape = RoundedCornerShape(16.dp)
    val yieldState = when (item.phase) {
        ConveyBatonPhase.Running -> {
            val p = item.progress
            if (p == null) ConveyYield.Indeterminate() else ConveyYield.Determinate(p)
        }
        else -> ConveyYield.Idle
    }

    val borderColor = when (item.phase) {
        ConveyBatonPhase.Failed -> LocalConveyStyle.current.palette.error
        ConveyBatonPhase.Done -> LocalConveyStyle.current.palette.primary
        else -> LocalContentColor.current.copy(alpha = 0.28f)
    }

    val announcement = conveyBatonAnnouncement(item)
    val stateLabel = when (item.phase) {
        ConveyBatonPhase.Running -> "in progress"
        ConveyBatonPhase.Done -> "finished"
        ConveyBatonPhase.Failed -> "failed"
        else -> "active"
    }

    Column(
        modifier = Modifier
            .conveyEmploymentOf(
                declared = ConveyBatonDeclaredJobs,
                derived = ConveyBatonDerivedJobs,
                ambient = false,
            )
            .conveyJobEvidence(
                when (item.phase) {
                    ConveyBatonPhase.Running -> if (canCancel) setOf(ConveyJob.Progress, ConveyJob.Interrupt) else setOf(ConveyJob.Progress)
                    ConveyBatonPhase.Done -> setOf(ConveyJob.Confirm)
                    ConveyBatonPhase.Failed -> setOf(ConveyJob.Warn)
                    else -> emptySet()
                },
            )
            .graphicsLayer {
                translationX = conveyRefuseShakeOffset(shake.value, shakeAmpPx)
            }
            .clip(shape)
            .background(LocalConveyStyle.current.palette.surfaceContainerHigh)
            .border(1.dp, borderColor, shape)
            .conveyYield(yieldState, shape = shape)
            .clickable(onClick = onPress)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = announcement
                stateDescription = stateLabel
            }
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = when (item.phase) {
                ConveyBatonPhase.Done -> item.detail?.takeIf { it.isNotBlank() } ?: item.label
                else -> item.label
            },
            fontSize = 13.sp,
        )
        if (item.phase == ConveyBatonPhase.Failed && !item.detail.isNullOrBlank()) {
            Text(
                text = item.detail,
                fontSize = 11.sp,
                color = LocalConveyStyle.current.palette.error,
            )
        }
    }
}
