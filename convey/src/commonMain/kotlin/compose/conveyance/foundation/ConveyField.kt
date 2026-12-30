package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.conveyPress
import compose.conveyance.rememberConveyMotionPolicy
import compose.conveyance.tokens.ConveySize
import compose.conveyance.conveyEmploymentOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp as lerpColor

// ── Pure logic (internal, unit-tested in commonTest) ─────────────────────────

/** What a [ConveyField] draws for a state, as plain flags so the decision can be tested without a composition. */
internal data class ConveyFieldLook(
    /** The label has travelled up to make room for the value. */
    val labelFloated: Boolean,
    /** The bar under the field is filled. */
    val barFilled: Boolean,
    /** The bar is in the error colour (the field was refused). */
    val barDanger: Boolean,
    /** The accepted check mark is showing. */
    val markShown: Boolean,
    /** The bar breathes: the field is working in place. */
    val pulsing: Boolean,
)

/**
 * The look of a field. [focused] and [hasValue] are the field's own facts (it knows where focus is
 * and whether it holds text); [state] is the one it was handed. A working, accepted or refused
 * field always keeps its label up and its bar filled, whether or not it still has focus.
 */
internal fun conveyFieldLook(state: ConveyState, focused: Boolean, hasValue: Boolean): ConveyFieldLook {
    val working = state == ConveyState.Yielding
    val settled = state == ConveyState.Settled
    val refused = state == ConveyState.Refused
    return ConveyFieldLook(
        labelFloated = focused || hasValue || working || settled || refused,
        barFilled = focused || working || settled || refused,
        barDanger = refused,
        markShown = settled,
        pulsing = working,
    )
}

/**
 * Whether typing changes the value. A [ConveyState.Blocked] field is locked, so it takes no
 * edits; a [ConveyState.Yielding] field is checking the value it has, so it takes none either.
 * Every other state (including [ConveyState.Refused]: typing is how a person fixes it) accepts input.
 */
internal fun conveyFieldAcceptsInput(state: ConveyState): Boolean =
    state != ConveyState.Blocked && state != ConveyState.Yielding

/** What pressing the keyboard's submit key does in a field. */
internal enum class ConveyFieldSubmit {
    /** Run the submit callback. */
    Submit,

    /** Resist: the field is blocked. Refuse and, if there is a gate, escort to it. */
    Refuse,

    /** Nothing: the field is already working. */
    Ignore,
}

internal fun conveyFieldSubmit(state: ConveyState): ConveyFieldSubmit = when (state) {
    ConveyState.Blocked -> ConveyFieldSubmit.Refuse
    ConveyState.Yielding -> ConveyFieldSubmit.Ignore
    else -> ConveyFieldSubmit.Submit
}

/**
 * The reason an element in [state] says in place: the `blocked` label while [ConveyState.Blocked],
 * the `refused` label (falling back to `blocked`) while [ConveyState.Refused], and null otherwise
 * or when the label is missing or blank. Shared by the field, slider and choice, which all say
 * why in the same way.
 */
internal fun conveyInPlaceReason(state: ConveyState, labels: ConveyLabels): String? {
    val text = when (state) {
        ConveyState.Blocked -> labels.blocked
        ConveyState.Refused -> labels.refused ?: labels.blocked
        else -> null
    }
    return text?.takeUnless { it.isBlank() }
}

/**
 * The words a screen reader gets for a field's state. A supplied label wins; the fallbacks keep
 * a field with no labels from being silent about being locked, working, accepted or refused.
 * Null at rest, where the field needs no state description.
 */
internal fun conveyFieldStateDescription(state: ConveyState, labels: ConveyLabels): String? = when (state) {
    ConveyState.Blocked -> conveyInPlaceReason(state, labels) ?: "locked"
    ConveyState.Refused -> conveyInPlaceReason(state, labels) ?: "refused"
    ConveyState.Yielding -> labels.yielding?.takeUnless { it.isBlank() } ?: "checking"
    ConveyState.Settled -> labels.settled?.takeUnless { it.isBlank() } ?: "accepted"
    else -> null
}

// ── Shared in-place pieces (internal to the input elements) ──────────────────

private val FieldLabelLine = 22.dp
private val FieldFloatedTop = 7.dp

/**
 * A pulse between 1 and a low alpha while [active], for the part of an element that shows it is
 * working in place (a field's bar, a slider's locked span). Its period is the grammar's `yield`
 * period and it uses that meaning's easing. Rests at 1 when inactive, and under reduced motion
 * (where `yield` is a snap, or the policy is `Rest`) never pulses, and `Economy` pulses once.
 */
@Composable
internal fun rememberInputYieldPulse(active: Boolean, grammar: ConveyGrammar): State<Float> {
    val pulse = remember { Animatable(1f) }
    val passes = yieldLoopPasses(rememberConveyMotionPolicy().atMost(grammar.yieldMaxMotion()))
    LaunchedEffect(active, grammar, passes) {
        val spec = grammar["yield"]
        if (!active || passes == 0) {
            pulse.snapTo(1f)
            return@LaunchedEffect
        }
        val half = (grammar.yieldPeriodMillis() / 2).toInt().coerceAtLeast(1)
        val easing = (spec as? TweenSpec<*>)?.easing ?: FastOutSlowInEasing
        var played = 0
        while (passes == null || played < passes) {
            pulse.animateTo(0.45f, tween(half, easing = easing))
            pulse.animateTo(1f, tween(half, easing = easing))
            played++
        }
    }
    return pulse.asState()
}

/**
 * The line of words an input element says in place: it unfolds under the element when [text]
 * arrives (the grammar's `reveal`) and folds away when it goes. The text is a polite live region
 * while shown, so it is announced without moving focus.
 */
@Composable
internal fun ConveyInputMessage(
    text: String?,
    grammar: ConveyGrammar,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: ConveyStyle = LocalConveyStyle.current,
) {
    val ink = if (color.isSpecified) color else style.palette.onSurfaceVariant
    var retained by remember { mutableStateOf(text) }
    if (text != null && text != retained) retained = text
    val reveal by animateFloatAsState(
        targetValue = if (text != null) 1f else 0f,
        animationSpec = grammar["reveal"],
        label = "ConveyInputMessage",
    )
    val shown = retained
    if (shown == null || (text == null && reveal <= 0.001f)) return
    Text(
        text = shown,
        color = ink,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clipToBounds()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val h = (placeable.height * reveal.coerceIn(0f, 1f)).roundToInt()
                layout(placeable.width, h) { placeable.placeRelative(0, 0) }
            }
            .graphicsLayer { alpha = reveal.coerceIn(0f, 1f) }
            .padding(start = 4.dp, top = 8.dp)
            .then(
                if (text != null) {
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                } else {
                    // Folding away: the old words must not be read out.
                    Modifier.clearAndSetSemantics {}
                },
            ),
    )
}

// ── The element ──────────────────────────────────────────────────────────────

/**
 * A text field that takes the nine states in place. It replaces the disabled input, the red
 * helper text that appears from nowhere, the validation spinner and the "please fix the errors
 * above" summary:
 *
 * - The label is one element that travels: it sits where the value will go, and moves up and
 *   shrinks (`morph`) when the field has focus or a value.
 * - [ConveyState.Blocked] never greys the field out. It leans toward its gate (`morph`) and says
 *   why, in place, from `labels.blocked`. It takes no edits; pressing it refuses ([onRefuse]) and
 *   escorts to [gate] if there is one (see [ConveyEscort]).
 * - [ConveyState.Yielding] is async validation: the bar under the field fills and breathes
 *   (`yield`) while the field works in place. There is no spinner. It takes no edits while it works.
 * - [ConveyState.Settled] shows a check mark in place when the value is accepted. The spec shows
 *   no overshoot for a settled field, so none is played.
 * - [ConveyState.Refused] shakes once (`refuse`), turns the bar to the error colour and says the
 *   reason in place from `labels.refused` (falling back to `labels.blocked`). Typing is how it is
 *   fixed, so it still takes edits; the caller moves it back to rest when [value] changes.
 *
 * The field renders the state it is handed; it does not own it. Focus and "has a value" are the
 * field's own facts and are folded into the look, so a field at [ConveyState.Rest] still looks
 * focused when it has focus. Drive the transient states with a [ConveyStateController]:
 *
 * ```kotlin
 * var email by remember { mutableStateOf("") }
 * val check = rememberConveyStateController()
 * val scope = rememberCoroutineScope()
 * ConveyField(
 *     value = email,
 *     onValueChange = { email = it; check.set(ConveyState.Rest) },
 *     label = "Email",
 *     state = check.state,
 *     labels = ConveyLabels(refused = "That is not an address. It needs an @ and a domain."),
 *     onSubmit = { scope.launch { check.yieldWhile { api.isAddress(email) } } },
 * )
 * ```
 *
 * **Accessibility.** The label, the text and the state read as one merged field. Its
 * `stateDescription` is the reason while blocked or refused (the label, or "locked"/"refused" if
 * none was given), and "checking"/"accepted" (or the matching label) while yielding or settled. A
 * refused field also publishes the reason as its semantics `error`. The in-place reason is a polite
 * live region. The field is never marked disabled. The drawn field is at least 56 dp tall.
 *
 * **Masked entry.** `masked = true` draws every character as [maskCharacter] (a
 * [VisualTransformation]; the cursor, selection and IME work on the real text, and the field's
 * height, shape, palette and font are unchanged). For secret entry it also asks for a password
 * keyboard (unless [keyboardOptions] chose another type), turns autocorrect off, publishes the
 * field as a password to accessibility services (they do not read the characters), and withholds
 * copy and cut while the text is masked (paste still works). While masked and typing, the one
 * character just appended stays in the clear for a moment (the period of the grammar's `yield`,
 * or [lastCharacterMillis]) and then masks; under reduced motion (a snapped grammar) there is no
 * reveal. With [revealable] a trailing show/hide control (a button, the control shape, 48 dp)
 * toggles the whole text between masked and clear; its words come from [revealLabels] and are
 * never the value. The value is in no description, state description or `toString` this field
 * makes. On Android this does not set `FLAG_SECURE`: blocking screenshots and the recents
 * thumbnail is the app's decision. See `docs/MASKED-FIELD.md`.
 *
 * **Verification.** The decisions (look per state, what accepts input, what submit does, which
 * words are said) are unit-tested; typing, submitting and refusing are driven headlessly on desktop
 * (`ConveyInputsDesktopTest`, `ConveyFieldMaskDesktopTest`). There has been no visual check.
 *
 * @param value The text.
 * @param onValueChange Called with the new text. Not called while the field does not accept input.
 * @param label The label that travels. Required: a field names what it is for.
 * @param modifier Applied to the whole element (field and in-place message).
 * @param state The state to render. See above for what each one does here; Pressed, Focused,
 *   Selected and Residue draw as Rest (focus is read from the field itself).
 * @param labels The words per state. Only `blocked`, `refused`, `yielding` and `settled` are used:
 *   the first two are drawn in place, the last two are spoken to a screen reader. `rest` is [label].
 * @param style Tone (the bar and the cursor), shape (`shape.surface` rounds the field) and density
 *   (the field is [ConveyStyle.density]'s control height plus 12 dp, so it has room for the label).
 * @param grammar Motion vocabulary. Defaults to the ambient, already speed-scaled grammar.
 * @param gate If set, a press on the blocked field escorts the person to where this gate lives.
 * @param escortRegistry Where [gate] is resolved. Defaults to the ambient registry.
 * @param keyboardOptions Passed to the text field. The IME action defaults to Done.
 * @param masked Draw the text as [maskCharacter] and apply secret-entry hygiene (see above). False,
 *   the default, is the field as it always was.
 * @param maskCharacter The glyph drawn per character while masked. Defaults to a bullet.
 * @param revealable While [masked], show the trailing show/hide control. Ignored when not masked.
 * @param revealLabels The control's spoken words ("Show text"/"Hide text", "hidden"/"shown").
 * @param lastCharacterMillis How long the just-typed character stays clear while masked. Null takes
 *   the time from the grammar (its `yield` period), 0 turns the reveal off, a positive number
 *   replaces the grammar's time. A reduced-motion grammar never reveals, whatever this says.
 * @param onSubmit Called when the submit key is pressed and the field can act (not blocked, not
 *   yielding). Null means the field has no submit.
 * @param onRefuse Called when the person tries to act on a blocked field (a press, or the submit
 *   key). Run [ConveyStateController.refuse] here to play the shake and show the reason.
 */
@Composable
fun ConveyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    gate: ConveyGate? = null,
    escortRegistry: ConveyEscortRegistry = LocalConveyEscortRegistry.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    masked: Boolean = false,
    maskCharacter: Char = ConveyDefaultMaskCharacter,
    revealable: Boolean = true,
    revealLabels: ConveyRevealLabels = ConveyRevealLabels(),
    lastCharacterMillis: Long? = null,
    onSubmit: (() -> Unit)? = null,
    onRefuse: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }

    // Masked entry. [shown] is the show/hide control's choice; the last-character reveal is the one
    // character just appended to [revealValue], clear from [revealFrom] until the effect below ends it.
    var shown by remember { mutableStateOf(false) }
    var revealFrom by remember { mutableIntStateOf(-1) }
    var revealValue by remember { mutableStateOf("") }
    var revealToken by remember { mutableIntStateOf(0) }
    val masking = masked && !shown
    val revealMillis = conveyMaskRevealMillis(grammar, lastCharacterMillis)
    LaunchedEffect(masked) { if (!masked) shown = false }
    LaunchedEffect(revealToken) {
        if (revealFrom >= 0) {
            delay(revealMillis)
            revealFrom = -1
        }
    }
    val clearFrom = if (masking && revealFrom >= 0 && revealValue == value) revealFrom else -1
    val transformation = remember(masking, maskCharacter, clearFrom) {
        when {
            !masking -> VisualTransformation.None
            // At rest masked, the platform's own transformation, which the text field knows to withhold
            // copy and cut for. Only the moment of a reveal needs the custom one.
            clearFrom < 0 -> PasswordVisualTransformation(maskCharacter)
            else -> ConveyMaskTransformation(maskCharacter, clearFrom)
        }
    }
    // Whatever the text field decides about copy and cut, a masked field puts nothing on the clipboard.
    val clipboard = LocalClipboard.current
    val fieldClipboard = remember(clipboard, masking) {
        if (masking) ConveyNoWriteClipboard(clipboard) else clipboard
    }
    val showToggle = masked && revealable

    val accent = style.tone.accent
    val look = conveyFieldLook(state, focused, value.isNotEmpty())
    val accepts = conveyFieldAcceptsInput(state)
    val reason = conveyInPlaceReason(state, labels)
    val description = conveyFieldStateDescription(state, labels)
    val height = style.density.controlHeight + 12.dp
    val restTop = (height - FieldLabelLine) / 2

    val labelLift by animateFloatAsState(if (look.labelFloated) 1f else 0f, grammar["morph"], label = "ConveyField.label")
    val barFill by animateFloatAsState(if (look.barFilled) 1f else 0f, grammar["morph"], label = "ConveyField.bar")
    val barDanger by animateFloatAsState(if (look.barDanger) 1f else 0f, grammar["morph"], label = "ConveyField.danger")
    val markShown by animateFloatAsState(if (look.markShown) 1f else 0f, grammar["morph"], label = "ConveyField.mark")
    val pulse by rememberInputYieldPulse(look.pulsing, grammar)

    val refuse: () -> Unit = {
        onRefuse()
        gate?.let { g -> scope.launch { escortRegistry.escortTo(g.identity) } }
    }
    val currentRefuse by rememberUpdatedState(refuse)
    val blocked = conveyFieldSubmit(state) == ConveyFieldSubmit.Refuse
    val blockedNow by rememberUpdatedState(blocked)

    // The spec shows a settled field as a check mark only, with no overshoot of the whole field.
    val motionState = if (state == ConveyState.Settled) ConveyState.Rest else state

    CompositionLocalProvider(LocalClipboard provides fieldClipboard) {
    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 160.dp)
            .conveyEmploymentOf(
                declared = setOf(ConveyJob.Report, ConveyJob.Progress, ConveyJob.Confirm, ConveyJob.Warn),
                derived = setOf(ConveyJob.Invite),
                ambient = false,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .conveyStateMotion(
                    state = motionState,
                    lean = 8.dp,
                    yieldFill = accent.copy(alpha = 0.18f),
                    grammar = grammar,
                )
                .clip(style.shape.surface)
                .background(style.palette.surfaceContainerHigh)
                .pointerInput(accepts) {
                    detectTapGestures {
                        if (accepts) focusRequester.requestFocus() else if (blockedNow) currentRefuse()
                    }
                }
                .semantics(mergeDescendants = true) {
                    if (description != null) stateDescription = description
                    if (state == ConveyState.Refused) error(description ?: "refused")
                },
        ) {
            Text(
                text = label,
                color = style.palette.onSurfaceVariant,
                fontSize = 17.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .align(Alignment.TopStart)
                    .padding(start = 20.dp, top = restTop)
                    .graphicsLayer {
                        val rise = (restTop - FieldFloatedTop).toPx() * labelLift
                        val shrink = 1f - 0.3f * labelLift
                        translationY = -rise
                        scaleX = shrink
                        scaleY = shrink
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
            )

            // Keyed on [masked]: the text field settles whether it withholds copy and cut when it is
            // first composed, so a field that starts masked keeps doing so (even while shown), and a
            // change of [masked] starts the field afresh rather than leave a masked one copyable.
            key(masked) {
                BasicTextField(
                    value = value,
                    onValueChange = { next ->
                        if (accepts) {
                            if (masking) {
                                revealFrom = conveyMaskRevealStart(value, next, revealMillis > 0L)
                                revealValue = next
                                revealToken++
                            }
                            onValueChange(next)
                        }
                    },
                    visualTransformation = transformation,
                    readOnly = !accepts,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = style.palette.onSurface,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = style.fontFamily,
                    ),
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = conveyMaskKeyboardOptions(
                        if (keyboardOptions.imeAction == ImeAction.Default || keyboardOptions.imeAction == ImeAction.Unspecified) {
                            keyboardOptions.copy(imeAction = ImeAction.Done)
                        } else {
                            keyboardOptions
                        },
                        masked,
                    ),
                    keyboardActions = KeyboardActions(
                        onAny = {
                            when (conveyFieldSubmit(state)) {
                                ConveyFieldSubmit.Submit -> onSubmit?.invoke()
                                ConveyFieldSubmit.Refuse -> currentRefuse()
                                ConveyFieldSubmit.Ignore -> Unit
                            }
                        },
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = if (showToggle) FieldMaskedEndPadding else 56.dp, bottom = 10.dp)
                        .focusRequester(focusRequester)
                        .onFocusChanged {
                            focused = it.isFocused
                            if (!it.isFocused) revealFrom = -1
                        }
                        .conveyFieldRefusal(blocked) { currentRefuse() }
                        // The input is a node of its own to a screen reader, and the drawn label is outside it.
                        .semantics { text = AnnotatedString(label) }
                        .then(
                            if (masking) {
                                Modifier.semantics {
                                    password()
                                    // The text field also publishes the real text as its input text, whatever
                                    // the transformation draws; a masked field says only the masked text.
                                    this[SemanticsProperties.InputText] = AnnotatedString(conveyMaskText(value, maskCharacter, -1))
                                }
                            } else {
                                Modifier
                            },
                        ),
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(4.dp)
                    .graphicsLayer {
                        scaleX = barFill.coerceAtLeast(0f)
                        alpha = pulse
                    }
                    .background(lerpColor(accent, style.palette.error, barDanger.coerceIn(0f, 1f))),
            )

            Canvas(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 18.dp)
                    .size(24.dp)
                    .graphicsLayer { alpha = markShown.coerceIn(0f, 1f) },
            ) {
                val unit = size.width / 24f
                val check = Path().apply {
                    moveTo(5f * unit, 12f * unit)
                    lineTo(10f * unit, 17f * unit)
                    lineTo(19f * unit, 7f * unit)
                }
                drawPath(
                    path = check,
                    color = style.palette.onSurface,
                    style = Stroke(width = 3f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            if (showToggle) {
                val (action, stateWords) = conveyRevealDescription(revealLabels, shown)
                ConveyRevealToggle(
                    shown = shown,
                    action = action,
                    stateWords = stateWords,
                    style = style,
                    grammar = grammar,
                    onToggle = { if (state == ConveyState.Blocked) currentRefuse() else shown = !shown },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = FieldToggleEnd),
                )
            }

            if (state == ConveyState.Blocked) {
                // A blocked field answers a press instead of taking it: it refuses, then escorts.
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .pointerInput(Unit) { detectTapGestures { currentRefuse() } },
                )
            }
        }

        ConveyInputMessage(text = reason, grammar = grammar)
    }
    }
}

private val FieldToggleEnd = 42.dp
private val FieldMaskedEndPadding = 100.dp

/**
 * The show/hide control inside a masked field: an eye (crossed out while the text is shown) on a
 * 48 dp target in the control shape. It is its own accessibility node (it merges its own
 * descendants, so the field's merged node does not swallow it): a button whose description is the
 * action it takes and whose state description says shown or hidden. It never carries the value.
 */
@Composable
private fun ConveyRevealToggle(
    shown: Boolean,
    action: String,
    stateWords: String,
    style: ConveyStyle,
    grammar: ConveyGrammar,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = style.shape.control
    val ink = style.palette.onSurfaceVariant
    Box(
        modifier = modifier
            .size(ConveySize.Component.MinTouchTarget)
            .conveyPress(grammar = grammar, onClick = onToggle)
            .conveyFocusRing(shape, style.palette.onSurface, grammar)
            .clip(shape)
            .semantics(mergeDescendants = true) {
                contentDescription = action
                stateDescription = stateWords
            }
            .drawBehind {
                val unit = size.minDimension / 48f
                val cx = size.width / 2f
                val cy = size.height / 2f
                val w = 11f * unit
                val h = 7f * unit
                val eye = Path().apply {
                    moveTo(cx - w, cy)
                    quadraticTo(cx, cy - 2f * h, cx + w, cy)
                    quadraticTo(cx, cy + 2f * h, cx - w, cy)
                    close()
                }
                val stroke = Stroke(width = 2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(eye, ink, style = stroke)
                drawCircle(ink, radius = 3f * unit, center = Offset(cx, cy))
                if (shown) {
                    drawLine(ink, Offset(cx - w, cy + h), Offset(cx + w, cy - h), 2f * unit, StrokeCap.Round)
                }
            },
    )
}

/** A clipboard that reads through to [base] but takes no writes: what copy and cut reach for a moment of a masked field's reveal. */
private class ConveyNoWriteClipboard(private val base: Clipboard) : Clipboard by base {
    override suspend fun setClipEntry(clipEntry: ClipEntry?) = Unit
}

/**
 * A read-only text field ignores Enter and answers a press only by taking focus, so while the field
 * is [blocked] a press, Enter and assistive technology's click are turned into [refuse] before it
 * sees them. A long press still selects the text.
 */
private fun Modifier.conveyFieldRefusal(blocked: Boolean, refuse: () -> Unit): Modifier = if (!blocked) this else this
    .pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(PointerEventPass.Initial)
            } ?: return@awaitEachGesture
            up.consume()
            refuse()
        }
    }
    .onPreviewKeyEvent { event ->
        val submits = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (submits && event.type == KeyEventType.KeyDown) refuse()
        submits
    }
    .semantics {
        onClick {
            refuse()
            true
        }
    }
