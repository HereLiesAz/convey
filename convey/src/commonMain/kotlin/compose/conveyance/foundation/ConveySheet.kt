package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveySize
import kotlin.math.roundToInt

/**
 * A surface that grows out of the control that asked for it, and goes back into it. It replaces
 * the modal dialog that fades in from nowhere over a scrim, and the "are you sure you want to
 * leave?" dialog on top of it.
 *
 * The sheet covers the box it is placed in (give it the last slot of a `Box`, or a size of its
 * own). Opening is the grammar's `navigate`: the surface is revealed through a circle that grows
 * from [origin], then its title, content and [actions] arrive one after another (`reveal`
 * steps along the same progress, so there are no timers). Closing is `dismiss`, back down the
 * same path. When [originKey] names an element marked with [Modifier.conveyOrigin], the circle
 * grows from that element's centre, which is how a sheet "comes out of the button" without the
 * caller measuring anything.
 *
 * - [ConveyState.Blocked] means the sheet cannot be left yet. It leans, prints the reason
 *   ([ConveyLabels.blocked]) under the title, and a dismissal (Escape, back, the semantic
 *   dismiss action) calls [onBlockedDismiss] instead of [onDismiss].
 * - [ConveyState.Yielding] means the sheet is working (saving, say): a bar fills along its top
 *   edge (`yield`) and dismissal is refused the same way.
 * - [ConveyState.Refused] shakes once (`refuse`) and prints [ConveyLabels.refused].
 *
 * - [ConveyState.Residue] while closed, with [onUndo] given, means leaving it threw something away:
 *   once the sheet has gone back into its origin, an Undo ([ConveyLabels.residue]) unfolds there
 *   (`reveal`), beside the control named by [originKey] rather than over it. The sheet does not know what
 *   was in it, so the caller keeps that, brings it back in [onUndo] (usually by opening the sheet
 *   again), and decides how long the offer stands by leaving Residue. Without [onUndo] nothing is left.
 *
 * ```kotlin
 * var open by remember { mutableStateOf(false) }
 * Box(Modifier.fillMaxSize()) {
 *     Inbox(modifier = Modifier.conveyOrigin("write"))
 *     Button(onClick = { open = true }) { Text("WRITE NOTE") }
 *     ConveySheet(
 *         open = open,
 *         title = "Write note",
 *         onDismiss = { open = false },
 *         originKey = "write",
 *         actions = { Button(onClick = { open = false }) { Text("SAVE AND CLOSE") } },
 *     ) {
 *         TextField(value = note, onValueChange = { note = it })
 *     }
 * }
 * ```
 *
 * **Accessibility.** The sheet is a focusable pane titled [title], takes focus when it opens,
 * and publishes a semantic dismiss action. Escape and the platform back gesture dismiss it too,
 * by the same rules (back is heard only where the host provides a navigation-event dispatcher).
 * `stateDescription` is "open", or the label for Blocked, Refused and Yielding (so a Blocked
 * sheet says why it cannot close). While open, keyboard focus does not leave it. A sheet is a
 * sibling of the content it covers and cannot silence it from here: put
 * [Modifier.conveyBeneathSheet] on that content to hide it from assistive technology and the
 * keyboard.
 *
 * **Verification.** Compiled for desktop and the pure rules (reveal radius, origin, dismissal
 * decision, state description) are unit tested. The circle reveal has not been looked at on a
 * display. Opening, dismissal, refusal and the Undo are driven headlessly on desktop
 * (`ConveySheetDesktopTest`), back and what is beneath in `ConveySheetBackDesktopTest`. The back
 * gesture has not been tried on a device.
 *
 * @param open Whether the sheet is open. Owned by the caller.
 * @param title The sheet's heading, and the title of its accessibility pane.
 * @param onDismiss Called when the sheet asks to be closed (Escape, back, or the semantic dismiss
 *   action) in a state that allows it. The caller flips [open]; the sheet does not close itself.
 * @param modifier Applied to the outermost chain. The sheet fills the space it is given.
 * @param state The state to render. Owned by the caller, see [ConveyStateController].
 * @param labels Words for the states. [ConveyLabels.blocked], [ConveyLabels.refused],
 *   [ConveyLabels.yielding] and [ConveyLabels.settled] are printed under the title;
 *   [ConveyLabels.residue] is the Undo's text ("Closed. Undo" if null).
 * @param style Shape (`shape.surface` corners) and tone (nothing here: the sheet is the inverse
 *   of the surface so it reads against any tone). Density does not change this element.
 * @param grammar Motion vocabulary. Uses `navigate`, `dismiss`, `reveal`, `yield`, `refuse`, `morph`.
 * @param origin Where the circle grows from, as fractions (0..1) of the sheet's own size.
 *   Ignored when [originKey] resolves.
 * @param originKey The key of a [Modifier.conveyOrigin] element the sheet grows out of, or null.
 * @param originRegistry Where [originKey] is looked up.
 * @param onBlockedDismiss Called when a dismissal is attempted while Blocked or Yielding. This is
 *   where the caller answers with [ConveyStateController.refuse].
 * @param onUndo If set, an Undo is offered where the sheet went while it is closed and [state] is
 *   [ConveyState.Residue], and this is called when it is pressed.
 * @param actions The row of actions at the bottom, end-aligned. The third thing to arrive.
 * @param content The body. The second thing to arrive.
 */
@Composable
fun ConveySheet(
    open: Boolean,
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    origin: Offset = Offset(0.5f, 0.84f),
    originKey: Any? = null,
    originRegistry: ConveyOriginRegistry = LocalConveyOriginRegistry.current,
    onBlockedDismiss: () -> Unit = {},
    actions: (@Composable RowScope.() -> Unit)? = null,
    onUndo: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(open, grammar) {
        if (open) progress.animateTo(1f, grammar["navigate"]) else progress.animateTo(0f, grammar["dismiss"])
    }
    val visible = open || progress.value > 0f
    val focusRequester = remember { FocusRequester() }
    val geometry = remember { ConveySheetGeometry() }

    LaunchedEffect(open) {
        // A sheet that has just opened takes focus, so keyboard and switch users land inside it.
        if (open) runCatching { focusRequester.requestFocus() }
    }

    val left by animateFloatAsState(
        if (!visible && state == ConveyState.Residue && onUndo != null) 1f else 0f,
        grammar["reveal"],
        label = "ConveySheet.residue",
    )

    if (!visible) {
        if (onUndo != null && (state == ConveyState.Residue || left > 0f)) {
            Box(
                modifier
                    .fillMaxSize()
                    .onGloballyPositioned { geometry.bounds = it.boundsInRoot() }
                    .conveySheetResidue(origin) {
                        val sheet = geometry.bounds ?: return@conveySheetResidue null
                        originKey?.let { originRegistry.boundsFor(it) }?.translate(-sheet.topLeft)
                    },
            ) {
                Box(Modifier.clip(style.shape.control).background(style.palette.inverseSurface)) {
                    HoldUndo(
                        text = labels.residue ?: DEFAULT_SHEET_UNDO,
                        reveal = left,
                        shape = style.shape.control,
                        onUndo = onUndo,
                        grammar = grammar,
                        ink = style.palette.inverseOnSurface,
                    )
                }
            }
        }
        return
    }

    val handleDismiss = {
        when (conveySheetDismissAction(state)) {
            ConveySheetDismissAction.Dismiss -> onDismiss()
            ConveySheetDismissAction.Refuse -> onBlockedDismiss()
        }
    }
    val itemCount = if (actions != null) 3 else 2
    // A host with no dispatcher (some bare windows and previews) has no back to hear.
    if (LocalNavigationEventDispatcherOwner.current != null) {
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = open,
            onBackCompleted = handleDismiss,
        )
    }
    val caption = conveyDisclosureCaption(state, labels)
    val description = conveySheetStateDescription(state, labels)
    val barColor = style.palette.inverseOnSurface

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { geometry.bounds = it.boundsInRoot() }
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Navigate, ConveyJob.Group, ConveyJob.Separate, ConveyJob.Interrupt),
                derived = setOf(ConveyJob.Locate),
                ambient = false,
            )
            .conveyStateMotion(state, lean = 8.dp, yieldFill = Color.Transparent, grammar = grammar)
            .clip(style.shape.surface)
            .graphicsLayer {
                val centre = conveySheetOriginPx(
                    size = size,
                    fraction = origin,
                    anchorCentre = originKey?.let { originRegistry.boundsFor(it)?.center },
                    sheetTopLeft = geometry.bounds?.topLeft,
                )
                shape = ConveyCircleReveal(centre, conveySheetRevealRadius(size, centre, progress.value))
                clip = true
            }
            .background(style.palette.inverseSurface)
            // Keyboard focus stays in an open sheet: what is beneath it cannot be seen.
            .focusProperties { onExit = { if (open) cancelFocusChange() } }
            .focusRequester(focusRequester)
            .onKeyEvent { event ->
                if (event.key == Key.Escape) {
                    if (event.type == KeyEventType.KeyUp) handleDismiss()
                    true
                } else {
                    false
                }
            }
            .focusable()
            .semantics {
                paneTitle = title
                stateDescription = description
                liveRegion = LiveRegionMode.Polite
                dismiss {
                    handleDismiss()
                    true
                }
            },
    ) {
        CompositionLocalProvider(LocalContentColor provides style.palette.inverseOnSurface) {
            Column(
                modifier = Modifier.fillMaxSize().padding(ConveySize.Medium + ConveySize.XSmall),
                verticalArrangement = Arrangement.spacedBy(ConveySize.Medium - ConveySize.XSmall),
            ) {
                Column(modifier = Modifier.conveySheetArrival(progress.value, 0, itemCount)) {
                    Text(
                        text = title,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = (-0.01).em,
                    )
                    if (caption != null) {
                        Text(text = caption, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().conveySheetArrival(progress.value, 1, itemCount),
                    content = content,
                )
                if (actions != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().conveySheetArrival(progress.value, 2, itemCount),
                        horizontalArrangement = Arrangement.End,
                        content = actions,
                    )
                }
            }
            if (state == ConveyState.Yielding) {
                ConveySheetLoadBar(grammar, barColor)
            }
        }
    }
}

/**
 * For the content a [ConveySheet] covers: while [hidden] it is not read by assistive technology and
 * keyboard focus cannot enter it. Pass the sheet's `open`.
 *
 * ```
 * Box {
 *     Page(Modifier.conveyBeneathSheet(open))
 *     ConveySheet(open, "Note", onDismiss = { open = false }) { ... }
 * }
 * ```
 */
fun Modifier.conveyBeneathSheet(hidden: Boolean): Modifier =
    if (!hidden) this else clearAndSetSemantics {}.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()

@Composable
private fun ConveySheetLoadBar(grammar: ConveyGrammar, color: Color) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .conveyYield(ConveyYield.Indeterminate(grammar.yieldPeriodMillis()), fillColor = color, announce = false, maxMotion = grammar.yieldMaxMotion()),
    )
}

private fun Modifier.conveySheetArrival(overall: Float, index: Int, count: Int): Modifier = graphicsLayer {
    val a = conveyStaggerProgress(overall, index, count, share = 0.5f)
    alpha = a.coerceIn(0f, 1f)
    translationY = (1f - a) * 12.dp.toPx()
}

private class ConveySheetGeometry {
    // Snapshot state, so what is left behind is placed again once the sheet's own place is known.
    var bounds: Rect? by mutableStateOf(null)
}

private const val DEFAULT_SHEET_UNDO = "Closed. Undo"

/** Fills the sheet's place with nothing but its one child, put where the sheet went. */
private fun Modifier.conveySheetResidue(origin: Offset, anchor: () -> Rect?): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val size = Size(
        (if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width).toFloat(),
        (if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height).toFloat(),
    )
    layout(size.width.toInt(), size.height.toInt()) {
        val at = conveySheetResiduePx(
            size, Size(placeable.width.toFloat(), placeable.height.toFloat()), origin, anchor(), ConveySize.Small.toPx(),
        )
        placeable.place(at.x.roundToInt(), at.y.roundToInt())
    }
}

/** A circle as a clip: the sheet's reveal, regenerated on every frame the progress changes. */
private class ConveyCircleReveal(private val centre: Offset, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply { addOval(Rect(center = centre, radius = radius.coerceAtLeast(0f))) })
}

// ── Pure rules ───────────────────────────────────────────────────────────────

internal enum class ConveySheetDismissAction { Dismiss, Refuse }

/** A sheet can be left in every state except Blocked (not yet) and Yielding (still working). */
internal fun conveySheetDismissAction(state: ConveyState): ConveySheetDismissAction = when (state) {
    ConveyState.Blocked, ConveyState.Yielding -> ConveySheetDismissAction.Refuse
    else -> ConveySheetDismissAction.Dismiss
}

/**
 * The radius of the reveal circle: [progress] of the way to the farthest corner from [origin],
 * so at 1 the circle just covers the whole sheet wherever it starts. Never negative.
 */
internal fun conveySheetRevealRadius(size: Size, origin: Offset, progress: Float): Float {
    val corners = listOf(
        Offset(0f, 0f), Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height),
    )
    val farthest = corners.maxOf { (it - origin).getDistance() }
    return farthest * progress.coerceAtLeast(0f)
}

/**
 * Where the reveal circle is centred, in the sheet's own pixels: on the anchor element's centre
 * when one is known and the sheet's own position is too, otherwise at [fraction] of [size].
 */
internal fun conveySheetOriginPx(size: Size, fraction: Offset, anchorCentre: Offset?, sheetTopLeft: Offset?): Offset =
    if (anchorCentre != null && sheetTopLeft != null) {
        anchorCentre - sheetTopLeft
    } else {
        Offset(size.width * fraction.x, size.height * fraction.y)
    }

/**
 * The top-left of what a closed sheet leaves behind, [residue] big, in a sheet of [size]: centred on
 * [fraction] of it, or, when the control it came from is known ([anchor], in the sheet's own pixels),
 * [gap] above that control so the control can still be pressed, below it if there is no room above.
 * Kept inside the sheet's place either way.
 */
internal fun conveySheetResiduePx(size: Size, residue: Size, fraction: Offset, anchor: Rect?, gap: Float): Offset {
    val centreX = anchor?.center?.x ?: (size.width * fraction.x)
    val top = when {
        anchor == null -> size.height * fraction.y - residue.height / 2f
        anchor.top - gap - residue.height >= 0f -> anchor.top - gap - residue.height
        else -> anchor.bottom + gap
    }
    return Offset(
        (centreX - residue.width / 2f).coerceIn(0f, (size.width - residue.width).coerceAtLeast(0f)),
        top.coerceIn(0f, (size.height - residue.height).coerceAtLeast(0f)),
    )
}

/** The sheet's `stateDescription`: "open", or the reason for Blocked, Refused and Yielding. */
internal fun conveySheetStateDescription(state: ConveyState, labels: ConveyLabels): String = when (state) {
    ConveyState.Blocked -> labels.blocked ?: "cannot close yet"
    ConveyState.Refused -> labels.refused ?: labels.blocked ?: "cannot close yet"
    ConveyState.Yielding -> labels.yielding ?: "working"
    else -> "open"
}
