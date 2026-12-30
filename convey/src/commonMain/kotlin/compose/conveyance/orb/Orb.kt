package compose.conveyance.orb

import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import compose.conveyance.LocalConveyStyle
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyWeight
import compose.conveyance.LocalConveyGrammar
import kotlin.math.roundToInt

/**
 * The orb: a draggable circle over a running app that stays above a sheet and the keyboard.
 * Tapping it opens a panel of [actions]; with none, it is not drawn.
 *
 * Floats in a layer that fills its parent and does not handle taps, so only the orb and its panel
 * catch touches. [sheetClearance] already includes the keyboard: a host's sheet rides it, so the
 * orb clears the sheet and the keyboard together. Positions are start-relative (`placeRelative`),
 * so a right-to-left layout mirrors them, and drags are flipped to match ([toLayoutDelta]).
 *
 * The orb knows nothing about what its buttons do. A host decides which buttons are pertinent now
 * (the library offers no table) and maps a tapped [OrbButton.id] back to its own action.
 *
 * @param state where the user dropped the orb, and whether its panel is open.
 * @param sheetClearance how far up from the bottom edge a host's sheet reaches, keyboard included.
 * @param atFullHeight whether that sheet is at its tallest (the orb is then not drawn).
 * @param actions the buttons to offer, hero first.
 * @param onAction a button was tapped (or its [OrbButton.longPress] was long-pressed: that button is passed).
 * @param onSubmitPrompt the prompt input was submitted with this non-blank text.
 * @param onDrop optional notification after a completed user drag, never on cancellation or layout changes.
 * @param promptText optional host-controlled input (null retains the local draft).
 * @param onPromptTextChange updates a host-controlled draft.
 * @param prompt the button that opens the prompt input. While it is in [actions], a tap on the orb
 * goes straight to typing: the orb is the input. `null` for an orb with no input.
 * @param promptLongPress what a long press on the orb does while [prompt] is on offer, or `null`.
 * @param promptHint the input's placeholder.
 * @param dialog the host's dialog, shown above or below the orb while [OrbState.dialogOpen] (see [OrbDialog]); `null` for none.
 * @param face what the closed orb (and the anchored end of the open prompt while empty) shows instead of the two dots, drawn in
 *   the rim colour: a host's app icon, say. `null` keeps the dots. [icon] and [orbBackdrop] come before it.
 * @param icon the icon in the middle of the orb; change it and the old one flows into the new (see [OrbMorphIcon]).
 *   While the orb is over an element marked with [orbBackdrop], that element's icon is worn instead.
 * @param fillOpacity how solid the orb's own fill is, `0..1`: the circle and the open prompt. Its rim, its icon and the
 *   buttons are not touched.
 */
@Composable
fun OrbShell(
    state: OrbState,
    sheetClearance: Dp,
    atFullHeight: Boolean,
    actions: List<OrbButton>,
    onAction: (OrbButton) -> Unit,
    onSubmitPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
    prompt: OrbButton? = null,
    promptLongPress: OrbButton? = null,
    promptHint: String = "Prompt",
    colors: OrbColors = orbColors(),
    face: (@Composable (ink: Color) -> Unit)? = null,
    dialog: OrbDialog? = null,
    onDrop: (() -> Unit)? = null,
    promptText: String? = null,
    onPromptTextChange: ((String) -> Unit)? = null,
    icon: OrbIcon? = null,
    fillOpacity: Float = 1f,
) {
    val density = LocalDensity.current
    val rtl = rememberUpdatedState(LocalLayoutDirection.current == LayoutDirection.Rtl)

    var origin by remember { mutableStateOf(Offset.Zero) }
    val faceIcon = face?.let { rememberUpdatedState(it) }
    // The host's face lambda may be new every recomposition; it is one icon all the same.
    val fromFace = remember(face != null) {
        faceIcon?.let { latest -> OrbIcon.Draw.keyed("face") { ink -> latest.value(ink) } }
    }

    BoxWithConstraints(modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInWindow() }) {
        val bounds = with(density) {
            OrbBounds(
                widthPx = constraints.maxWidth.toFloat(),
                heightPx = constraints.maxHeight.toFloat(),
                orbPx = OrbDefaults.Size.roundToPx().toFloat(),
                marginPx = OrbDefaults.Margin.roundToPx().toFloat(),
                bottomClearancePx = sheetClearance.toPx(),
            )
        }
        if (actions.isEmpty() || !bounds.shown(atFullHeight)) return@BoxWithConstraints
        // The drag handler outlives a recomposition; it must see the bounds of the moment.
        val currentBounds = rememberUpdatedState(bounds)
        val position = state.position(bounds)
        val half = bounds.orbPx / 2f
        val centre = origin + Offset(
            (if (rtl.value) bounds.widthPx - position.x - bounds.orbPx else position.x) + half,
            position.y + half,
        )
        val worn = backdropIconAt(centre, state.backdrops.values) ?: icon ?: fromFace ?: OrbIcons.Dots
        val faceColors = colors.copy(face = colors.face.copy(alpha = colors.face.alpha * fillOpacity.coerceIn(0f, 1f)))
        // The platform's back gesture closes what the orb opened, where the host dispatches one.
        if (LocalNavigationEventDispatcherOwner.current != null) {
            NavigationBackHandler(
                state = rememberNavigationEventState(NavigationEventInfo.None),
                isBackEnabled = state.expanded,
                onBackCompleted = state::collapse,
            )
        }
        val gapPx = with(density) { OrbDefaults.PanelGap.toPx() }
        val panelMaxWidthPx = with(density) { OrbDefaults.PanelMaxWidth.roundToPx() }
        val orbPx = bounds.orbPx.toInt()
        val towardEnd = bounds.growsTowardEnd(position, panelMaxWidthPx.toFloat())
        val sideWidth = bounds.anchoredWidth(position, towardEnd).toInt()
        val room = bounds.panelRoomAt(position, gapPx).toInt()
        val requestedDialogW = with(density) { dialog?.width?.roundToPx() ?: 0 }.coerceAtLeast(0)
        val dialogTowardEnd = bounds.growsTowardEnd(position, requestedDialogW.toFloat())

        Layout(
            content = {
                // Always emits a node, empty when closed: the measure block below counts on three children.
                OrbPanel(state, actions, onAction, colors, beside = state.dialogOpen && dialog != null, towardEnd = towardEnd)
                OrbDialogBox(state, dialog, colors)
                OrbFace(
                    state, rtl, currentBounds, faceColors, promptHint, towardEnd,
                    onToggle = {
                        // With the prompt on offer a tap goes straight to typing. A lone button
                        // needs no menu: the tap does what it would do.
                        when {
                            state.expanded -> state.toggle()
                            prompt != null && prompt in actions -> onAction(prompt)
                            actions.size == 1 -> onAction(actions.single())
                            else -> state.toggle()
                        }
                    },
                    onLongPress = if (prompt != null && promptLongPress != null && prompt in actions) {
                        { onAction(promptLongPress) }
                    } else null,
                    longPressLabel = promptLongPress?.label,
                    onSubmitPrompt = onSubmitPrompt,
                    icon = worn,
                    onDrop = onDrop,
                    promptText = promptText,
                    onPromptTextChange = onPromptTextChange,
                )
            },
            modifier = Modifier.fillMaxSize().onPreviewKeyEvent {
                val close = state.expanded && it.key == Key.Escape && it.type == KeyEventType.KeyDown
                if (close) state.collapse()
                close
            },
        ) { measurables, layoutConstraints ->
            val beside = state.dialogOpen && dialog != null
            val panel = measurables[0].measure(
                Constraints(
                    maxWidth = if (beside) (sideWidth - orbPx - gapPx.roundToInt()).coerceAtLeast(0)
                    else minOf(sideWidth, panelMaxWidthPx),
                    maxHeight = if (beside) orbPx else room.coerceAtMost(layoutConstraints.maxHeight),
                ),
            )
            // Closed it is the circle; with the prompt open it grows into the available side.
            val faceW = if (state.promptOpen) {
                minOf(panelMaxWidthPx, sideWidth).coerceAtLeast(orbPx)
            } else orbPx
            val dialogMaxW = bounds.anchoredWidth(position, dialogTowardEnd).toInt()
            val dialogMaxH = room
            val box = measurables[1].measure(
                if (dialog != null && state.dialogOpen) {
                    val w = requestedDialogW.coerceIn(0, dialogMaxW)
                    val h = dialog.height
                    // A fixed height is exact; none means "as tall as the content, up to the room there is".
                    if (h != null) Constraints.fixed(w, with(density) { h.roundToPx() }.coerceIn(0, dialogMaxH))
                    else Constraints(minWidth = w, maxWidth = w, minHeight = 0, maxHeight = dialogMaxH)
                } else Constraints.fixed(0, 0),
            )
            val face = measurables[2].measure(Constraints.fixed(faceW, orbPx))
            layout(layoutConstraints.maxWidth, layoutConstraints.maxHeight) {
                val panelAt = if (beside) {
                    // The dialog occupies a vertical side; the row occupies the horizontal side.
                    Offset(
                        if (towardEnd) position.x + bounds.orbPx + gapPx else position.x - gapPx - panel.width,
                        position.y + (bounds.orbPx - panel.height) / 2f,
                    )
                } else panelOrigin(
                    orb = position,
                    orbPx = bounds.orbPx,
                    panelW = panel.width.toFloat(),
                    panelH = panel.height.toFloat(),
                    areaW = bounds.widthPx,
                    bottomLimit = bounds.heightPx - bounds.bottomClearancePx,
                    gapPx = gapPx,
                    marginPx = bounds.marginPx,
                )
                val panelX = if (beside) panelAt.x else bounds.anchoredX(position, panel.width.toFloat(), towardEnd)
                panel.placeRelative(panelX.roundToInt(), panelAt.y.roundToInt())
                if (box.width > 0) {
                    val boxAt = panelOrigin(
                        orb = position, orbPx = bounds.orbPx, panelW = box.width.toFloat(), panelH = box.height.toFloat(),
                        areaW = bounds.widthPx, bottomLimit = bounds.heightPx - bounds.bottomClearancePx, gapPx = gapPx, marginPx = bounds.marginPx,
                    )
                    val boxX = bounds.anchoredX(position, box.width.toFloat(), dialogTowardEnd)
                    box.placeRelative(boxX.roundToInt(), boxAt.y.roundToInt())
                }
                val faceX = bounds.anchoredX(position, faceW.toFloat(), towardEnd)
                face.placeRelative(faceX.roundToInt(), position.y.roundToInt())
            }
        }
    }
}

/** The host's dialog: the orb's face colour and rim around whatever the host composes. Empty (zero-sized) while closed. */
@Composable
private fun OrbDialogBox(state: OrbState, dialog: OrbDialog?, colors: OrbColors) {
    Box {
        if (dialog == null || !state.dialogOpen) return@Box
        Box(
            Modifier
                .then(if (dialog.height == null) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                .clip(RoundedCornerShape(24.dp))
                .background(colors.face)
                .border(2.dp, colors.rim, RoundedCornerShape(24.dp))
                .padding(16.dp),
        ) { dialog.content(state::collapse) }
    }
}

/**
 * The orb itself: its icon (two dots unless given another), draggable; a tap opens the panel (or the
 * input), a double tap does the same while the orb is faded, a long press runs [onLongPress]. With the prompt open it is a pill
 * holding the text input, the icon (or send, once there is text) at its anchored side: the same spot the
 * circle occupied.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OrbFace(
    state: OrbState,
    rtl: State<Boolean>,
    currentBounds: State<OrbBounds>,
    colors: OrbColors,
    promptHint: String,
    towardEnd: Boolean,
    onToggle: () -> Unit,
    onLongPress: (() -> Unit)?,
    longPressLabel: String?,
    onSubmitPrompt: (String) -> Unit,
    icon: OrbIcon,
    onDrop: (() -> Unit)?,
    promptText: String?,
    onPromptTextChange: ((String) -> Unit)?,
) {
    if (state.promptOpen) {
        OrbPromptPill(colors, promptHint, towardEnd, onClose = state::collapse, onSubmit = onSubmitPrompt, icon = icon, controlledText = promptText, onTextChange = onPromptTextChange)
        return
    }
    val toggle = rememberUpdatedState(onToggle)
    val dropped = rememberUpdatedState(onDrop)
    val alpha by animateFloatAsState(if (state.faded) OrbDefaults.FadedAlpha else 1f, label = "orbFade")
    val density = LocalDensity.current
    // Moving the orb without a drag: arrow keys while it has focus, and four actions for assistive technology.
    fun move(x: Float, y: Float, by: Dp): Boolean {
        val px = with(density) { by.toPx() }
        state.dragBy(Offset(x * px, y * px).toLayoutDelta(rtl.value), currentBounds.value)
        dropped.value?.invoke()
        return true
    }
    Box(
        Modifier
            .size(OrbDefaults.Size)
            .onKeyEvent {
                if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                    Key.DirectionLeft -> move(-1f, 0f, OrbDefaults.KeyStep)
                    Key.DirectionRight -> move(1f, 0f, OrbDefaults.KeyStep)
                    Key.DirectionUp -> move(0f, -1f, OrbDefaults.KeyStep)
                    Key.DirectionDown -> move(0f, 1f, OrbDefaults.KeyStep)
                    else -> false
                }
            }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Move left") { move(-1f, 0f, OrbDefaults.ActionStep) },
                    CustomAccessibilityAction("Move right") { move(1f, 0f, OrbDefaults.ActionStep) },
                    CustomAccessibilityAction("Move up") { move(0f, -1f, OrbDefaults.ActionStep) },
                    CustomAccessibilityAction("Move down") { move(0f, 1f, OrbDefaults.ActionStep) },
                )
            }
            .alpha(alpha)
            .clip(CircleShape)
            .background(colors.face)
            .border(2.dp, colors.rim, CircleShape)
            .pointerInput(state) {
                detectDragGestures(onDragEnd = { dropped.value?.invoke() }) { change, drag ->
                    change.consume()
                    state.dragBy(drag.toLayoutDelta(rtl.value), currentBounds.value)
                }
            }
            // A faded orb answers only a double tap, which makes it solid again (and does what a tap would). The two
            // states use different handlers: a clickable consumes the press first, so a double-tap detector beside
            // it never sees one, and a solid orb's taps must not wait out a double-tap window.
            .then(
                if (state.faded) {
                    Modifier
                        .pointerInput(state) {
                            detectTapGestures(onDoubleTap = { if (state.doubleTapOpens()) toggle.value() })
                        }
                        .semantics(mergeDescendants = true) {
                            onClick(label = "Bring the orb back") { if (state.doubleTapOpens()) toggle.value(); true }
                        }
                } else {
                    Modifier.combinedClickable(
                        onClickLabel = if (state.expanded) "Close actions" else "Open actions",
                        onLongClickLabel = if (onLongPress != null) longPressLabel else null,
                        role = Role.Button,
                        onClick = { onToggle() },
                        onLongClick = onLongPress,
                    )
                },
            ),
        contentAlignment = Alignment.Center,
    ) { OrbMorphIcon(icon, colors.rim, OrbDefaults.Size) }
}

/** [base] in the style's typeface, when the style names one. */
@Composable
private fun orbType(base: TextStyle): TextStyle {
    val family = LocalConveyStyle.current.fontFamily ?: return base
    return base.copy(fontFamily = family)
}

/** Material's "send" glyph (the one IDEaz's pill used), as its 24-unit path, so the library needs no icon set. */
@Composable
private fun OrbSendGlyph(color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val k = size.width / 24f
        val p = Path().apply {
            moveTo(2.01f * k, 21f * k)
            lineTo(23f * k, 12f * k)
            lineTo(2.01f * k, 3f * k)
            lineTo(2f * k, 10f * k)
            lineTo(17f * k, 12f * k)
            lineTo(2f * k, 14f * k)
            close()
        }
        drawPath(p, color)
    }
}

/** The orb opened into a text input. Enter sends where the keyboard has a Send key; the end button also sends. */
@Composable
private fun OrbPromptPill(colors: OrbColors, hint: String, towardEnd: Boolean, onClose: () -> Unit, onSubmit: (String) -> Unit, icon: OrbIcon, controlledText: String? = null, onTextChange: ((String) -> Unit)? = null) {
    var draft by remember { mutableStateOf("") }
    val text = controlledText ?: draft
    fun edit(value: String) { if (controlledText == null) draft = value else onTextChange?.invoke(value) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val submit = {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            onSubmit(trimmed)
            if (controlledText == null) draft = ""
        }
    }
    Row(
        Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(colors.face)
            .border(2.dp, colors.rim, CircleShape),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val input: @Composable () -> Unit = {
        Box(Modifier.weight(1f).padding(start = if (towardEnd) 0.dp else 20.dp, end = if (towardEnd) 20.dp else 0.dp), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) Text(hint, color = colors.quiet, style = orbType(MaterialTheme.typography.bodyLarge))
            BasicTextField(
                value = text,
                onValueChange = { edit(it) },
                maxLines = 1,
                textStyle = orbType(TextStyle(color = colors.rim, fontSize = MaterialTheme.typography.bodyLarge.fontSize)),
                cursorBrush = SolidColor(colors.rim),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        }
        val anchor: @Composable () -> Unit = {
        Box(
            Modifier
                .size(OrbDefaults.Size)
                .clip(CircleShape)
                .clickable(
                    onClickLabel = if (text.isBlank()) "Close prompt" else "Send",
                    role = Role.Button,
                    onClick = { if (text.isBlank()) onClose() else submit() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (text.isNotBlank()) OrbSendGlyph(colors.rim) else OrbMorphIcon(icon, colors.rim, OrbDefaults.Size)
        }
        }
        if (towardEnd) { anchor(); input() } else { input(); anchor() }
    }
}

/**
 * Buttons stack above or below the orb, with captions growing into the available horizontal side.
 * Their centers stay aligned with the orb, independent of caption width.
 */
@Composable
private fun OrbPanel(state: OrbState, actions: List<OrbButton>, onAction: (OrbButton) -> Unit, colors: OrbColors, beside: Boolean = false, towardEnd: Boolean = false) {
    Box {
        if (!state.expanded) return@Box
        // The panel is content that came to the user (they did not navigate): the grammar's "reveal".
        val reveal = remember { Animatable(0f) }
        val grammar = LocalConveyGrammar.current
        LaunchedEffect(Unit) { reveal.animateTo(1f, grammar["reveal"]) }
        val buttons: @Composable () -> Unit = {
            actions.forEach { action ->
                val long = action.longPress
                val face = @Composable { OrbButtonFace(action, colors, onClick = { onAction(action) }, onLongClick = long?.let { { onAction(it) } }) }
                val caption = action.caption
                if (caption != null && !beside) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val hint: @Composable () -> Unit = { Text(
                            caption,
                            color = colors.rim,
                            style = orbType(MaterialTheme.typography.labelLarge),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(CircleShape)
                                .background(colors.face)
                                .border(1.dp, colors.quietRim, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) }
                        if (towardEnd) { face(); hint() } else { hint(); face() }
                    }
                } else face()
            }
        }
        val lift = Modifier.graphicsLayer {
            alpha = reveal.value.coerceIn(0f, 1f)
        }
        if (beside) {
            // The dialog is above or below: the buttons occupy the horizontal side of the orb.
            Row(
                lift.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { buttons() }
        } else {
            Column(
                lift
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = if (towardEnd) (OrbDefaults.Size - OrbDefaults.ButtonSize) / 2 else 0.dp,
                        end = if (towardEnd) 0.dp else (OrbDefaults.Size - OrbDefaults.ButtonSize) / 2,
                    ),
                horizontalAlignment = if (towardEnd) Alignment.Start else Alignment.End,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { buttons() }
        }
    }
}

/**
 * Heroic: filled with the hero colour. Primary: high-contrast outline. Anything quieter: grey outline.
 * Every action is a circle with its label as the description. Drawn by hand, because a Material
 * button consumes the press and so cannot also tell a long press.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OrbButtonFace(action: OrbButton, colors: OrbColors, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    val hero = action.weight == ConveyWeight.Heroic
    val fill = if (hero) colors.hero else colors.face
    val ink = when {
        action.destructive -> colors.destructive
        hero -> colors.onHero
        action.weight == ConveyWeight.Primary -> colors.rim
        else -> colors.quiet
    }
    val rim = when {
        hero -> colors.hero
        action.weight == ConveyWeight.Primary -> colors.rim
        else -> colors.quietRim
    }
    Box(
        Modifier
            .size(OrbDefaults.ButtonSize)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, rim, CircleShape)
            .semantics { contentDescription = action.label }
            .combinedClickable(
                onClickLabel = action.label,
                onLongClickLabel = action.longPress?.label,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (val icon = action.icon) {
            is OrbIcon.Vector -> Icon(icon.image, contentDescription = null, tint = ink)
            is OrbIcon.Draw -> icon.content(ink)
        }
    }
}
