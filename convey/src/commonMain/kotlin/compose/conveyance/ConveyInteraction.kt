package compose.conveyance

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangedIgnoreConsumed
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Composable interaction layer.
 *
 * The Manifesto says: "Physics/Motion: interaction feedback should demonstrate purpose
 * and train muscle memory." This is what that means in code.
 *
 * Every interaction in Convey is designed to teach:
 *   - Ripple teaches WHERE the touch registered
 *   - Press scale teaches THAT the element received the touch
 *   - Long press progress teaches HOW MUCH LONGER to hold
 *   - Swipe resistance teaches THAT there is content beyond the edge
 *
 * None of these are decorative. Each carries semantic cargo. Their motion comes from a meaning in
 * the [ConveyGrammar], and under [ConveyMotionPolicy.Rest] they swap movement for a still state
 * that carries the same information.
 *
 * The modifiers can be stacked on one element. Each one watches the pointer without consuming it,
 * so a ripple, a press scale and a click all see the same touch.
 */

/**
 * Observes presses without consuming them: [onPress] runs at the first down (before any child sees
 * it) and [onEnd] when the pointer lifts or the gesture is cancelled. `completed` is true for a
 * lift and false for a cancellation: a child consumed a move (a scroll took the gesture), the
 * pointer left the element's bounds, or the pointer-input block was restarted. A sibling
 * `clickable` or drag detector is unaffected, and a child's click does not hide the press.
 */
internal suspend fun PointerInputScope.observePresses(
    onPress: (Offset) -> Unit,
    onEnd: (completed: Boolean) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onPress(down.position)
        var completed = false
        try {
            completed = awaitReleaseObserved()
        } finally {
            onEnd(completed)
        }
    }
}

/**
 * Waits for the press that just went down to end, without consuming anything, and says whether it
 * ended in a release (true) or was taken away (false).
 *
 * It reads the final pass, after children have had the chance to consume a move (a scroll), which
 * is what cancels the press for display; a pointer that leaves the element cancels it too. It does
 * not use `waitForUpOrCancellation`, which treats any consumed change as a cancellation: its first
 * event is the down itself, and a `clickable` inside or below this element consumes that down in
 * the main pass, so the press read as cancelled the moment it began (a long press never fired, and
 * a tap never completed).
 */
private suspend fun AwaitPointerEventScope.awaitReleaseObserved(): Boolean {
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Final)
        if (event.changes.all { it.changedToUpIgnoreConsumed() }) return true
        val taken = event.changes.any { change ->
            change.isOutOfBounds(size, extendedTouchPadding) ||
                (change.isConsumed && change.positionChangedIgnoreConsumed() && change.previousPressed && change.pressed)
        }
        if (taken) return false
    }
}

// ── Ripple ────────────────────────────────────────────────────────────────────

/**
 * A ripple that marks the exact point of contact.
 *
 * Unlike generic ripple effects, this one expands from the touch point outward, which teaches the
 * user exactly where their input was registered. This is information, not decoration. Each ripple
 * finishes its expansion after the finger lifts, so a quick tap still shows where it landed.
 *
 * Under [ConveyMotionPolicy.Rest] nothing expands: a still wash at the point of contact is shown
 * for as long as the touch is held.
 *
 * @param color The ripple color. Should be OnSurface at ~30% alpha.
 * @param bounded Whether the ripple is clipped to the element's bounds and sized to reach its
 *   farthest corner. Unbounded radiates from the center past the edges (for icon buttons).
 * @param grammar The vocabulary for [meaning], or null for [LocalConveyGrammar].
 * @param meaning Grammar meaning for the expansion.
 * @param motion The ceiling on motion, or null for [rememberConveyMotionPolicy].
 */
fun Modifier.conveyRipple(
    color: Color = Color.White.copy(alpha = 0.28f),
    bounded: Boolean = true,
    grammar: ConveyGrammar? = null,
    meaning: String = "confirm",
    motion: ConveyMotionPolicy? = null,
): Modifier = composed {
    val spec = (grammar ?: LocalConveyGrammar.current)[meaning]
    val policy = motion ?: rememberConveyMotionPolicy()
    val ripples = remember { mutableStateListOf<RippleState>() }
    val scope = rememberCoroutineScope()

    Modifier
        .drawWithContent {
            drawContent()
            if (bounded) clipRect { drawRipples(ripples, color, bounded) } else drawRipples(ripples, color, bounded)
        }
        .pointerInput(policy, spec) {
            var held: RippleState? = null
            observePresses(
                onPress = { offset ->
                    val ripple = RippleState(center = offset, expand = Animatable(if (policy.allowsMotion) 0f else STILL_WASH))
                    ripples.add(ripple)
                    held = ripple
                    if (policy.allowsMotion) {
                        scope.launch {
                            ripple.expand.animateTo(1f, animationSpec = spec)
                            ripples.remove(ripple)
                        }
                    }
                },
                onEnd = {
                    if (!policy.allowsMotion) held?.let { ripples.remove(it) }
                    held = null
                },
            )
        }
}

private const val STILL_WASH = 0.5f

private class RippleState(
    val center: Offset,
    val expand: Animatable<Float, AnimationVector1D>,
)

private fun DrawScope.drawRipples(ripples: List<RippleState>, color: Color, bounded: Boolean) {
    ripples.forEach { ripple ->
        // A spring can overshoot 1f; fade and radius are defined on 0..1 only.
        val progress = ripple.expand.value.coerceIn(0f, 1f)
        val reach = if (bounded) {
            val dx = maxOf(ripple.center.x, size.width - ripple.center.x)
            val dy = maxOf(ripple.center.y, size.height - ripple.center.y)
            hypot(dx, dy)
        } else {
            size.minDimension * 1.4f
        }
        drawCircle(
            color = color.copy(alpha = color.alpha * (1f - progress)),
            radius = progress * reach,
            center = if (bounded) ripple.center else center,
        )
    }
}

// ── Press scale ───────────────────────────────────────────────────────────────

/**
 * Physical press feedback via scale.
 *
 * The element shrinks when pressed and recovers when released, both moves through the grammar's
 * [meaning] spring so the product's personality is in the press as well as the recovery. The
 * overshoot on release teaches that the press was accepted: the spring says "got it."
 *
 * With an [onClick] this is also the element's click handling, and it is exposed to accessibility
 * services as a [role], focusable and activated by keyboard. Without one it only draws the press
 * feedback and leaves clicking to whatever else is on the element. Under
 * [ConveyMotionPolicy.Rest] the scale changes instantly instead of animating.
 *
 * The element is drawn at its own size. Compose already extends pointer hit-testing for clickable
 * and pointer-input elements to the platform's minimum touch target (48dp), so a small visual does
 * not mean a small target.
 *
 * @param scale How small the element becomes at peak press. 0.94f is Convey standard.
 * @param grammar The vocabulary for [meaning], or null for [LocalConveyGrammar].
 * @param meaning Grammar entry for both press and release. "confirm" by default.
 * @param motion The ceiling on motion, or null for [rememberConveyMotionPolicy].
 * @param role The accessibility role announced when [onClick] is set.
 * @param onClick Called on a completed click. Null leaves clicking to the caller.
 */
fun Modifier.conveyPress(
    scale: Float = 0.94f,
    grammar: ConveyGrammar? = null,
    meaning: String = "confirm",
    motion: ConveyMotionPolicy? = null,
    role: Role? = Role.Button,
    onClick: (() -> Unit)? = null,
): Modifier = composed {
    val spec = (grammar ?: LocalConveyGrammar.current)[meaning]
    val palette = LocalConveyStyle.current.palette
    val policy = motion ?: rememberConveyMotionPolicy()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val scaleAnim = remember { Animatable(1f) }

    LaunchedEffect(pressed, policy, scale, spec) {
        val target = if (pressed) scale else 1f
        if (policy.allowsMotion) scaleAnim.animateTo(target, spec) else scaleAnim.snapTo(target)
    }

    val input = if (onClick != null) {
        Modifier.clickable(interactionSource = source, indication = null, role = role, onClick = onClick)
    } else {
        Modifier.pointerInput(source) {
            var press: PressInteraction.Press? = null
            observePresses(
                onPress = { offset ->
                    val started = PressInteraction.Press(offset)
                    press = started
                    source.tryEmit(started)
                },
                onEnd = { completed ->
                    press?.let { source.tryEmit(if (completed) PressInteraction.Release(it) else PressInteraction.Cancel(it)) }
                    press = null
                },
            )
        }
    }

    Modifier
        .graphicsLayer {
            scaleX = scaleAnim.value
            scaleY = scaleAnim.value
        }
        .then(input)
        .drawWithContent {
            drawContent()
            // Keyboard focus is otherwise invisible once the default indication is switched off.
            if (focused) drawRect(palette.primary, style = Stroke(width = 2.dp.toPx()))
        }
}

// ── Long press ────────────────────────────────────────────────────────────────

/**
 * Long press with progressive disclosure.
 *
 * The Manifesto's construction zone analogy: a well-placed indicator does more than miles of text
 * labels. The progress arc on a long-press button tells the user exactly how much longer to hold,
 * with no tooltip, label or text.
 *
 * Time is measured from the moment of the press on the frame clock, so [onLongPress] fires after
 * [durationMs] and the arc completes its circle at that instant. The arc appears only once
 * [initiationDelay] has passed, so the first moments read as an ordinary tap. The element is also
 * exposed to accessibility services as having a long-click action that calls [onLongPress].
 *
 * The press is observed, not consumed, until [onLongPress] fires. The release after it is then
 * consumed, so a `clickable` on the same element (or around it) does not also click: a hold is one
 * act, not two. A release before [durationMs] is left alone and clicks as usual.
 *
 * @param durationMs How long the user must hold before [onLongPress] fires. Must be positive.
 * @param initiationDelay How long before the progress arc appears. Prevents flicker on taps.
 * @param progressColor Color of the progress arc.
 * @param onLongPress Called when the user holds for [durationMs] milliseconds.
 */
fun Modifier.conveyLongPress(
    durationMs: Long = 600L,
    initiationDelay: Long = 120L,
    progressColor: Color = Color.White.copy(alpha = 0.7f),
    onLongPress: () -> Unit,
): Modifier {
    require(durationMs > 0L) { "durationMs must be positive, was $durationMs" }
    require(initiationDelay >= 0L) { "initiationDelay must not be negative, was $initiationDelay" }
    return composed {
        val latest = rememberUpdatedState(onLongPress)
        // Milliseconds since the press began, or -1 while nothing is held.
        var elapsed by remember { mutableLongStateOf(-1L) }
        val release = remember { LongPressRelease() }

        Modifier
            .drawWithContent {
                drawContent()
                val now = elapsed
                if (now >= 0L && ConveyLongPressMath.showsArc(now, initiationDelay, durationMs)) {
                    drawArc(
                        color = progressColor,
                        startAngle = -90f,
                        sweepAngle = 360f * ConveyLongPressMath.progress(now, durationMs),
                        useCenter = false,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            .semantics { onLongClick(label = null) { latest.value(); true } }
            .pointerInput(Unit) {
                // Initial pass, so the release is consumed before a click on this element or a
                // parent sees it in the main pass.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (release.fired) {
                            event.changes.forEach { if (it.changedToUpIgnoreConsumed()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .pointerInput(durationMs, initiationDelay) {
                coroutineScope {
                    var timer: Job? = null
                    observePresses(
                        onPress = {
                            timer?.cancel()
                            release.fired = false
                            timer = launch {
                                val start = androidx.compose.runtime.withFrameMillis { it }
                                while (true) {
                                    val now = androidx.compose.runtime.withFrameMillis { it } - start
                                    if (ConveyLongPressMath.fires(now, durationMs)) {
                                        elapsed = -1L
                                        release.fired = true
                                        latest.value()
                                        break
                                    }
                                    elapsed = now
                                }
                            }
                        },
                        onEnd = {
                            timer?.cancel()
                            timer = null
                            elapsed = -1L
                        },
                    )
                }
            }
    }
}

/** Whether the current press already fired its long press, so its release must not also click. */
private class LongPressRelease {
    var fired: Boolean = false
}

// ── Swipe resistance ──────────────────────────────────────────────────────────

/**
 * Drag with resistance: the element follows the pointer but pushes back.
 *
 * Resistance teaches the user that the element CAN be dragged but does not want to be moved
 * freely. It communicates that drag here is meaningful, not free-form. This is used for
 * dismissible items, reorderable lists and swipe-to-action rows.
 *
 * The displayed offset is a function of how far the finger has travelled since the drag began
 * (see [ConveySwipeMath.offsetFor]): it starts at [resistance] times the finger's speed and
 * stiffens until it approaches [maxDrag] without passing it. Moving the finger back moves the
 * element back, and a drag picked up while the element is still springing home continues from
 * where it is drawn.
 *
 * When the finger lifts, the element springs home along [swipeMeaning] if the swipe fired and
 * along [returnMeaning] if it did not; a cancelled drag never fires. Under
 * [ConveyMotionPolicy.Rest] it returns instantly.
 *
 * @param direction Which axis of drag is permitted, or which single direction for `Left`, `Right`,
 *   `Up` and `Down`. A vertical direction moves the element vertically.
 * @param resistance In `(0, 1]`: the initial fraction of finger travel shown. 1f is least
 *   resistant; smaller values push back harder. Because the offset stiffens, the finger travels
 *   further than [maxDrag] to get near it.
 * @param threshold In `(0, 1]`: fraction of [maxDrag] the offset must reach for [onSwipe] to fire.
 * @param maxDrag The offset the element approaches but never passes. Must be positive.
 * @param swipeMeaning Grammar meaning for the return after a swipe that fired.
 * @param returnMeaning Grammar meaning for the return after a drag that did not.
 * @param onSwipe Called once per drag, with the concrete direction, when it ends past the threshold.
 */
fun Modifier.conveySwipe(
    direction: SwipeDirection = SwipeDirection.Horizontal,
    resistance: Float = 0.4f,
    threshold: Float = 0.5f,
    maxDrag: Dp = 120.dp,
    grammar: ConveyGrammar? = null,
    swipeMeaning: String = "dismiss",
    returnMeaning: String = "confirm",
    motion: ConveyMotionPolicy? = null,
    onSwipe: (SwipeDirection) -> Unit,
): Modifier {
    require(resistance > 0f && resistance <= 1f) { "resistance must be in (0, 1], was $resistance" }
    require(threshold > 0f && threshold <= 1f) { "threshold must be in (0, 1], was $threshold" }
    require(maxDrag.value > 0f) { "maxDrag must be positive, was $maxDrag" }
    return composed {
        val resolved = grammar ?: LocalConveyGrammar.current
        val swipeSpec = resolved[swipeMeaning]
        val returnSpec = resolved[returnMeaning]
        val policy = motion ?: rememberConveyMotionPolicy()
        val latest = rememberUpdatedState(onSwipe)
        val offset = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val horizontal = ConveySwipeMath.isHorizontal(direction)

        Modifier
            .graphicsLayer {
                if (horizontal) translationX = offset.value else translationY = offset.value
            }
            .pointerInput(direction, resistance, threshold, maxDrag, swipeSpec, returnSpec, policy) {
                val maxPx = maxDrag.toPx()
                var travel = 0f

                fun springHome(spec: androidx.compose.animation.core.AnimationSpec<Float>) {
                    scope.launch {
                        if (policy.allowsMotion) offset.animateTo(0f, spec) else offset.snapTo(0f)
                    }
                }

                val onStart: (Offset) -> Unit = {
                    travel = ConveySwipeMath.travelFor(offset.value, resistance, maxPx)
                }
                val onEnd: () -> Unit = {
                    val shown = ConveySwipeMath.offsetFor(travel, resistance, maxPx)
                    val fired = ConveySwipeMath.fires(shown, threshold, maxPx)
                    travel = 0f
                    if (fired) latest.value(ConveySwipeMath.directionOf(direction, shown))
                    springHome(if (fired) swipeSpec else returnSpec)
                }
                val onCancel: () -> Unit = {
                    travel = 0f
                    springHome(returnSpec)
                }
                val onDelta: (androidx.compose.ui.input.pointer.PointerInputChange, Float) -> Unit = { _, delta ->
                    travel = ConveySwipeMath.permit(direction, travel + delta)
                    val shown = ConveySwipeMath.offsetFor(travel, resistance, maxPx)
                    scope.launch { offset.snapTo(shown) }
                }

                if (horizontal) {
                    detectHorizontalDragGestures(
                        onDragStart = onStart,
                        onDragEnd = onEnd,
                        onDragCancel = onCancel,
                        onHorizontalDrag = onDelta,
                    )
                } else {
                    detectVerticalDragGestures(
                        onDragStart = onStart,
                        onDragEnd = onEnd,
                        onDragCancel = onCancel,
                        onVerticalDrag = onDelta,
                    )
                }
            }
    }
}
