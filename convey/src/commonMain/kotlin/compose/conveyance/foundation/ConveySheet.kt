package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.LiveRegionMode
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
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveySize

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
 *   ([ConveyLabels.blocked]) under the title, and a dismissal (Escape, the semantic dismiss
 *   action) calls [onBlockedDismiss] instead of [onDismiss].
 * - [ConveyState.Yielding] means the sheet is working (saving, say): a bar fills along its top
 *   edge (`yield`) and dismissal is refused the same way.
 * - [ConveyState.Refused] shakes once (`refuse`) and prints [ConveyLabels.refused].
 *
 * The spec for this element shows no Residue (no undo trace left behind by a dismissal), so none
 * is implemented here. Wrap whatever the sheet edits in [ConveyReversal] if its discard should
 * be recoverable.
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
 * and publishes a semantic dismiss action and Escape as the keyboard dismissal. Its
 * `stateDescription` is "open", or the label for Blocked, Refused and Yielding (so a Blocked
 * sheet says why it cannot close). It does not hide the content beneath it from assistive
 * technology, and it does not handle the platform back gesture, because neither can be done
 * from common code here without a new dependency. Callers that need either should wire them.
 *
 * **Verification.** Compiled for desktop and the pure rules (reveal radius, origin, dismissal
 * decision, state description) are unit tested. The circle reveal has not been looked at on a
 * display.
 *
 * @param open Whether the sheet is open. Owned by the caller.
 * @param title The sheet's heading, and the title of its accessibility pane.
 * @param onDismiss Called when the sheet asks to be closed (Escape, or the semantic dismiss
 *   action) in a state that allows it. The caller flips [open]; the sheet does not close itself.
 * @param modifier Applied to the outermost chain. The sheet fills the space it is given.
 * @param state The state to render. Owned by the caller, see [ConveyStateController].
 * @param labels Words for the states. [ConveyLabels.blocked], [ConveyLabels.refused],
 *   [ConveyLabels.yielding] and [ConveyLabels.settled] are printed under the title.
 * @param style Shape (`shape.surface` corners) and tone (nothing here: the sheet is the inverse
 *   of the surface so it reads against any tone). Density does not change this element.
 * @param grammar Motion vocabulary. Uses `navigate`, `dismiss`, `reveal`, `yield`, `refuse`, `morph`.
 * @param origin Where the circle grows from, as fractions (0..1) of the sheet's own size.
 *   Ignored when [originKey] resolves.
 * @param originKey The key of a [Modifier.conveyOrigin] element the sheet grows out of, or null.
 * @param originRegistry Where [originKey] is looked up.
 * @param onBlockedDismiss Called when a dismissal is attempted while Blocked or Yielding. This is
 *   where the caller answers with [ConveyStateController.refuse].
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

    if (!visible) return

    val handleDismiss = {
        when (conveySheetDismissAction(state)) {
            ConveySheetDismissAction.Dismiss -> onDismiss()
            ConveySheetDismissAction.Refuse -> onBlockedDismiss()
        }
    }
    val itemCount = if (actions != null) 3 else 2
    val caption = conveyDisclosureCaption(state, labels)
    val description = conveySheetStateDescription(state, labels)
    val barColor = ConveyColor.InverseOnSurface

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
            .background(ConveyColor.InverseSurface)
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
        CompositionLocalProvider(LocalContentColor provides ConveyColor.InverseOnSurface) {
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
    var bounds: Rect? = null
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

/** The sheet's `stateDescription`: "open", or the reason for Blocked, Refused and Yielding. */
internal fun conveySheetStateDescription(state: ConveyState, labels: ConveyLabels): String = when (state) {
    ConveyState.Blocked -> labels.blocked ?: "cannot close yet"
    ConveyState.Refused -> labels.refused ?: labels.blocked ?: "cannot close yet"
    ConveyState.Yielding -> labels.yielding ?: "working"
    else -> "open"
}
