package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key as composeKey
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hereliesaz.conveyance.Reversal
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyViolationHandler
import compose.conveyance.conveyEmploymentOf
import compose.conveyance.rememberConveyMotionPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/*
 * The framework's replacement for sync-conflict modals. Built first in convey-web
 * (`<convey-palimpsest>`) and ported here at parity: the same misregistration, separation, register
 * fraction, window, words and jobs. Differences are listed on [ConveyPalimpsest].
 *
 * A conflict modal lists two whole copies of a record side by side, away from the record, and asks
 * which one to keep. A palimpsest leaves the record where it is and prints only what disagrees
 * twice, like a sheet run through the press two times out of register: a field that both versions
 * agree on reads once; a field they disagree on carries both impressions, slightly apart
 * (`one-element.per-element`). Nothing else says "conflict".
 */

/** The jobs a palimpsest does (`employment.jobs`): the two versions, whose each is, registering one, only what differs, on the field. */
val ConveyPalimpsestJobs: Set<ConveyJob> =
    setOf(ConveyJob.Separate, ConveyJob.Identify, ConveyJob.Confirm, ConveyJob.Report, ConveyJob.Locate)

/** Which version. [Ours] is the first passed to `compare`. */
enum class ConveyPalimpsestSide { Ours, Theirs }

/** Where a field is: [Clear] (one impression), [Doubled], or [Chosen] (a Ghost is pending). */
enum class ConveyPalimpsestPhase { Clear, Doubled, Chosen }

/** One version of the record: what it is called, and its value per field key. */
data class ConveyPalimpsestVersion(val label: String, val values: Map<String, String>)

/** An impression's offset from register, in px. */
data class ConveyPalimpsestOffset(val x: Float, val y: Float)

/** Where each impression sits. */
data class ConveyPalimpsestOffsets(val ours: ConveyPalimpsestOffset, val theirs: ConveyPalimpsestOffset) {
    operator fun get(side: ConveyPalimpsestSide): ConveyPalimpsestOffset =
        if (side == ConveyPalimpsestSide.Ours) ours else theirs
}

/** How far along the way back to register a drag must carry an impression to keep it. */
const val CONVEY_PALIMPSEST_REGISTER_FRACTION: Float = 0.75f

private fun normalizeSpace(s: String): String = s.replace(Regex("\\s+"), " ").trim()

/**
 * The keys whose values differ between [ours] and [theirs] once whitespace is collapsed and
 * trimmed; a key missing on one side counts as empty. [ours]' keys first, in their order. The same
 * function as convey-web's `palimpsestDiff`.
 */
fun conveyPalimpsestDiff(ours: Map<String, String>, theirs: Map<String, String>): List<String> {
    val keys = LinkedHashSet<String>().apply {
        addAll(ours.keys)
        addAll(theirs.keys)
    }
    return keys.filter { normalizeSpace(ours[it].orEmpty()) != normalizeSpace(theirs[it].orEmpty()) }
}

private fun tenth(n: Float): Float = (n * 10f).roundToInt() / 10f

/**
 * Where each impression sits for a field set at [fontSizePx] on [lineHeightPx] lines. Out of
 * register (at rest): `ours` up and left by 0.12em by 0.08em, `theirs` the same down and right,
 * like a misregistered second pass. [separated]: `ours` half a line up, `theirs` half a line
 * down, one line apart, so neither covers the other. The same function as convey-web's
 * `palimpsestOffsets`.
 */
fun conveyPalimpsestOffsets(fontSizePx: Float, lineHeightPx: Float, separated: Boolean): ConveyPalimpsestOffsets {
    if (separated) {
        val half = tenth(lineHeightPx / 2f)
        return ConveyPalimpsestOffsets(ConveyPalimpsestOffset(0f, -half), ConveyPalimpsestOffset(0f, half))
    }
    val x = tenth(fontSizePx * 0.12f)
    val y = tenth(fontSizePx * 0.08f)
    return ConveyPalimpsestOffsets(ConveyPalimpsestOffset(-x, -y), ConveyPalimpsestOffset(x, y))
}

/**
 * How far a drag of ([dx], [dy]) has carried an impression whose separated offset is ([baseX],
 * [baseY]) back toward register: 0 where it started, 1 at register. Only the part of the motion
 * back toward register counts. An impression already in register (no length) counts as there.
 */
fun conveyPalimpsestProgress(dx: Float, dy: Float, baseX: Float, baseY: Float): Float {
    val length = hypot(baseX, baseY)
    return if (length == 0f) 1f else (dx * -baseX + dy * -baseY) / (length * length)
}

/** Whether letting go at [progress] keeps the impression: it got at least [CONVEY_PALIMPSEST_REGISTER_FRACTION] of the way. */
fun conveyPalimpsestRegisters(progress: Float): Boolean = progress >= CONVEY_PALIMPSEST_REGISTER_FRACTION

/** "2 fields differ: Time, Place" / "1 field differs: Time" / "No fields differ". */
internal fun conveyPalimpsestCompareText(names: List<String>): String = when (names.size) {
    0 -> "No fields differ"
    1 -> "1 field differs: ${names[0]}"
    else -> "${names.size} fields differ: ${names.joinToString(", ")}"
}

/** An impression's accessible name: "Yours: 7 pm. Press to keep", or the Ghost's. */
internal fun conveyPalimpsestImpressionLabel(who: String, value: String, ghost: Boolean): String =
    if (ghost) "$who: $value, not kept. Press to show both again" else "$who: $value. Press to keep"

/** A doubled field: the two values, the labels they carry, and the text the field had. */
internal data class ConveyPalimpsestConflict(
    val id: Int,
    val key: String,
    val ours: String,
    val theirs: String,
    val oursLabel: String,
    val theirsLabel: String,
    val original: String,
    val phase: ConveyPalimpsestPhase,
    val chosen: ConveyPalimpsestSide?,
) {
    fun value(side: ConveyPalimpsestSide): String = if (side == ConveyPalimpsestSide.Ours) ours else theirs
    fun label(side: ConveyPalimpsestSide): String = if (side == ConveyPalimpsestSide.Ours) oursLabel else theirsLabel
    val ghostSide: ConveyPalimpsestSide?
        get() = chosen?.let { if (it == ConveyPalimpsestSide.Ours) ConveyPalimpsestSide.Theirs else ConveyPalimpsestSide.Ours }
}

/** A field a [ConveyPalimpsestScope.Field] has registered: the caller's own text, what it shows, its name. */
internal class ConveyPalimpsestFieldInfo(val base: String, val shown: String, val label: String?)

/**
 * The conflicts of one [ConveyPalimpsest]: the fields doubled, and the ones whose Ghost is still
 * pending. Owned by the caller; [rememberConveyPalimpsestState] gives it a clock that outlives the
 * fields.
 *
 * @param windowMillis How long the Ghost stays: the item scope's window (10 s), `behavior.ghost-window`.
 * @param onChoose A version was kept for a field (the Ghost is pending): its key, the side and the value.
 * @param onCommit The Ghost's window passed: the caller's signal to write the resolution for real.
 */
@Stable
class ConveyPalimpsestState(
    windowMillis: Long = Reversal.Windows.Default.item,
    private val onChoose: (field: String, side: ConveyPalimpsestSide, value: String) -> Unit = { _, _, _ -> },
    private val onCommit: (field: String, side: ConveyPalimpsestSide, value: String) -> Unit = { _, _, _ -> },
) {
    /** How long the Ghost stays reversible. */
    val windowMillis: Long = if (windowMillis > 0L) windowMillis else Reversal.Windows.Default.item

    private val conflicts = mutableStateMapOf<String, ConveyPalimpsestConflict>()
    internal val fields = mutableStateMapOf<String, ConveyPalimpsestFieldInfo>()
    private val settled = mutableStateMapOf<String, Pair<String, String>>()
    private val focusRequests = mutableStateMapOf<String, Int>()
    private val focusedImpressions = mutableSetOf<Pair<String, ConveyPalimpsestSide>>()
    private val timers = mutableMapOf<String, Job>()
    private var scope: CoroutineScope? = null
    private var nextId = 0

    /** The latest announcement, published in a polite live region. */
    var announcement: String by mutableStateOf("")
        private set

    /** The keys of the fields still doubled. */
    val conflictKeys: List<String>
        get() = conflicts.values.filter { it.phase == ConveyPalimpsestPhase.Doubled }.map { it.key }

    /** Where [field] is. */
    fun stateOf(field: String): ConveyPalimpsestPhase = conflicts[field]?.phase ?: ConveyPalimpsestPhase.Clear

    /**
     * Doubles every field whose values differ between the two versions; returns their keys. Keys
     * with no [ConveyPalimpsestScope.Field] composed are left out. Any pending Ghost commits
     * first, and fields doubled by an earlier comparison are cleared (without writing their old
     * text anywhere: the caller may have updated it).
     */
    fun compare(ours: ConveyPalimpsestVersion, theirs: ConveyPalimpsestVersion): List<String> {
        for (c in conflicts.values.toList()) {
            if (c.phase == ConveyPalimpsestPhase.Chosen) commitConflict(c) else conflicts.remove(c.key)
        }
        val oursLabel = ours.label.trim().ifEmpty { "Yours" }
        val theirsLabel = theirs.label.trim().ifEmpty { "Theirs" }
        val opened = mutableListOf<String>()
        for (key in conveyPalimpsestDiff(ours.values, theirs.values)) {
            val info = fields[key] ?: continue
            conflicts[key] = ConveyPalimpsestConflict(
                id = nextId++,
                key = key,
                ours = ours.values[key].orEmpty(),
                theirs = theirs.values[key].orEmpty(),
                oursLabel = oursLabel,
                theirsLabel = theirsLabel,
                original = info.shown,
                phase = ConveyPalimpsestPhase.Doubled,
                chosen = null,
            )
            opened += key
        }
        announcement = conveyPalimpsestCompareText(opened.map { name(it) })
        return opened
    }

    /** Keeps [side]'s value for [field]: it registers (`confirm`), and the other becomes the Ghost. */
    fun choose(field: String, side: ConveyPalimpsestSide) {
        val c = conflicts[field]?.takeIf { it.phase == ConveyPalimpsestPhase.Doubled } ?: return
        val next = c.copy(phase = ConveyPalimpsestPhase.Chosen, chosen = side)
        conflicts[field] = next
        announcement = "${name(field)}: ${c.label(side)} kept"
        startTimer(field)
        onChoose(field, side, c.value(side))
    }

    /** Opens a chosen field's conflict again (its Ghost was pressed), with the text the field had. */
    fun restore(field: String) {
        val c = conflicts[field]?.takeIf { it.phase == ConveyPalimpsestPhase.Chosen } ?: return
        stopTimer(field)
        conflicts[field] = c.copy(phase = ConveyPalimpsestPhase.Doubled, chosen = null)
        announcement = "${name(field)}: both versions shown"
    }

    /** Commits every pending Ghost now (the state is leaving composition). */
    fun commitAll() {
        for (c in conflicts.values.toList()) if (c.phase == ConveyPalimpsestPhase.Chosen) commitConflict(c)
    }

    private fun commitConflict(c: ConveyPalimpsestConflict) {
        val current = conflicts[c.key] ?: return
        val side = current.chosen ?: return
        if (current.phase != ConveyPalimpsestPhase.Chosen) return
        stopTimer(c.key)
        val value = current.value(side)
        fields[c.key]?.let { settled[c.key] = it.base to value }
        conflicts.remove(c.key)
        val ghost = current.ghostSide
        if (ghost != null && (c.key to ghost) in focusedImpressions) {
            focusedImpressions.remove(c.key to ghost)
            focusRequests[c.key] = (focusRequests[c.key] ?: 0) + 1
        }
        onCommit(c.key, side, value)
    }

    // ── What the composables read ─────────────────────────────────────────────

    internal fun conflictOf(key: String): ConveyPalimpsestConflict? = conflicts[key]

    /** What a field shows when no conflict is on it: its own text, or the value last committed to it. */
    internal fun effectiveText(key: String, text: String): String =
        settled[key]?.takeIf { it.first == text }?.second ?: text

    internal fun focusRequestOf(key: String): Int = focusRequests[key] ?: 0

    internal fun register(key: String, base: String, shown: String, label: String?) {
        fields[key] = ConveyPalimpsestFieldInfo(base, shown, label)
    }

    internal fun unregister(key: String) {
        fields.remove(key)
    }

    internal fun name(key: String): String {
        val label = fields[key]?.label?.trim().orEmpty()
        return label.ifEmpty { key }
    }

    /** An impression of [key] gained or lost focus. The Ghost's window does not pass while it has focus. */
    internal fun hold(key: String, side: ConveyPalimpsestSide, has: Boolean) {
        if (has) focusedImpressions += key to side else focusedImpressions -= key to side
        val c = conflicts[key] ?: return
        if (c.phase != ConveyPalimpsestPhase.Chosen || c.ghostSide != side) return
        if (has) stopTimer(key) else startTimer(key)
    }

    internal fun attach(scope: CoroutineScope) {
        this.scope = scope
        for (c in conflicts.values.toList()) if (c.phase == ConveyPalimpsestPhase.Chosen) startTimer(c.key)
    }

    internal fun detach(scope: CoroutineScope) {
        if (this.scope !== scope) return
        timers.values.forEach { it.cancel() }
        timers.clear()
        this.scope = null
    }

    private fun stopTimer(key: String) {
        timers.remove(key)?.cancel()
    }

    private fun startTimer(key: String) {
        stopTimer(key)
        val s = scope ?: return
        val c = conflicts[key] ?: return
        val ghost = c.ghostSide ?: return
        if (c.phase != ConveyPalimpsestPhase.Chosen || (key to ghost) in focusedImpressions) return
        timers[key] = s.launch {
            delay(windowMillis)
            conflicts[key]?.let { commitConflict(it) }
        }
    }
}

/**
 * Remembers a [ConveyPalimpsestState] with a clock; a pending Ghost commits when it leaves
 * composition, since leaving is not taking the choice back. The latest callbacks are used.
 */
@Composable
fun rememberConveyPalimpsestState(
    windowMillis: Long = Reversal.Windows.Default.item,
    onChoose: (field: String, side: ConveyPalimpsestSide, value: String) -> Unit = { _, _, _ -> },
    onCommit: (field: String, side: ConveyPalimpsestSide, value: String) -> Unit = { _, _, _ -> },
): ConveyPalimpsestState {
    val scope = rememberCoroutineScope()
    val choose by rememberUpdatedState(onChoose)
    val commit by rememberUpdatedState(onCommit)
    val state = remember(windowMillis) {
        ConveyPalimpsestState(windowMillis, { f, s, v -> choose(f, s, v) }, { f, s, v -> commit(f, s, v) })
    }
    DisposableEffect(state, scope) {
        state.attach(scope)
        onDispose {
            state.detach(scope)
            state.commitAll()
        }
    }
    return state
}

/** The four offsets of one doubled field's impressions, animated. */
private class PalimpsestMotion(rest: ConveyPalimpsestOffsets) {
    private val x = mapOf(
        ConveyPalimpsestSide.Ours to Animatable(rest.ours.x),
        ConveyPalimpsestSide.Theirs to Animatable(rest.theirs.x),
    )
    private val y = mapOf(
        ConveyPalimpsestSide.Ours to Animatable(rest.ours.y),
        ConveyPalimpsestSide.Theirs to Animatable(rest.theirs.y),
    )

    fun at(side: ConveyPalimpsestSide) = Offset(x.getValue(side).value, y.getValue(side).value)

    suspend fun snap(side: ConveyPalimpsestSide, to: ConveyPalimpsestOffset) {
        x.getValue(side).snapTo(to.x)
        y.getValue(side).snapTo(to.y)
    }

    suspend fun go(side: ConveyPalimpsestSide, to: ConveyPalimpsestOffset, grammar: ConveyGrammar, meaning: String) {
        coroutineScope {
            launch { x.getValue(side).animateTo(to.x, grammar[meaning]) }
            launch { y.getValue(side).animateTo(to.y, grammar[meaning]) }
        }
    }
}

private val SIDES = listOf(ConveyPalimpsestSide.Ours, ConveyPalimpsestSide.Theirs)

/** What [ConveyPalimpsest]'s content declares: its fields. */
@Stable
class ConveyPalimpsestScope internal constructor(internal val state: ConveyPalimpsestState) {
    internal var grammar: ConveyGrammar = ConveyGrammar.Default
    internal var rest: Boolean = false
    private val claimed = mutableStateMapOf<String, Int>()

    /**
     * A field of the record, by [key]: plain [text] in its own [style]. While the two versions
     * disagree on it, its own text is hidden and both versions are printed over it in that same
     * style, out of register; otherwise it reads once. After a version is kept, the field shows its
     * value (until [text] changes, which is the caller's own update). [label] names it in words
     * ("Time"); the key stands in when it is left out.
     */
    @Composable
    fun Field(
        key: String,
        text: String,
        modifier: Modifier = Modifier,
        label: String? = null,
        style: TextStyle = LocalTextStyle.current,
    ) {
        val state = state
        val grammar = grammar
        val rest = rest
        val report = LocalConveyViolationHandler.current
        val density = LocalDensity.current
        val coroutines = rememberCoroutineScope()

        val effective = state.effectiveText(key, text)
        SideEffect { if (key.isNotBlank()) state.register(key, text, effective, label) }
        DisposableEffect(key) {
            if (key.isBlank()) {
                report("ConveyPalimpsest.Field needs a non-blank key: a field is doubled by the key its versions share.")
            } else {
                val before = claimed[key] ?: 0
                if (before > 0) report("ConveyPalimpsest.Field \"$key\" is composed twice: a key names one field.")
                claimed[key] = before + 1
            }
            onDispose {
                if (key.isNotBlank()) {
                    val left = (claimed[key] ?: 1) - 1
                    if (left <= 0) {
                        claimed.remove(key)
                        state.unregister(key)
                    } else {
                        claimed[key] = left
                    }
                }
            }
        }

        val c = state.conflictOf(key)
        val fontPx = with(density) { if (style.fontSize.isSpecified) style.fontSize.toPx() else 16.sp.toPx() }
        val linePx = with(density) { if (style.lineHeight.isSpecified) style.lineHeight.toPx() else fontPx * 1.2f }

        val motion = remember(c?.id) { PalimpsestMotion(conveyPalimpsestOffsets(fontPx, linePx, false)) }
        var registered by remember(c?.id) { mutableStateOf(false) }
        var dragSide by remember(c?.id) { mutableStateOf<ConveyPalimpsestSide?>(null) }
        var dragDelta by remember(c?.id) { mutableStateOf(Offset.Zero) }
        val focusedSides = remember(c?.id) { mutableStateMapOf<ConveyPalimpsestSide, Boolean>() }
        val hover = remember { MutableInteractionSource() }
        val hovered by hover.collectIsHoveredAsState()
        val dragging = dragSide != null
        val separated = c != null && c.phase == ConveyPalimpsestPhase.Doubled &&
            (hovered || focusedSides.values.any { it } || dragging)
        val requesters = remember(c?.id) { SIDES.associateWith { FocusRequester() } }
        var lastPhase by remember(c?.id) { mutableStateOf<ConveyPalimpsestPhase?>(null) }

        // Impressions settle, separate, register or swing back, each on its own grammar meaning.
        LaunchedEffect(c?.id, c?.phase, c?.chosen, separated, dragging, fontPx, linePx) {
            val cur = c ?: return@LaunchedEffect
            if (dragging) return@LaunchedEffect
            val restOffsets = conveyPalimpsestOffsets(fontPx, linePx, false)
            val previous = lastPhase
            lastPhase = cur.phase
            if (cur.phase == ConveyPalimpsestPhase.Doubled) {
                registered = false
                val target = conveyPalimpsestOffsets(fontPx, linePx, separated)
                if (rest) {
                    for (s in SIDES) motion.snap(s, target[s])
                } else {
                    val meaning = if (separated || previous == ConveyPalimpsestPhase.Chosen) "reveal" else "dismiss"
                    coroutineScope { for (s in SIDES) launch { motion.go(s, target[s], grammar, meaning) } }
                }
            } else {
                val winner = cur.chosen ?: return@LaunchedEffect
                val loser = cur.ghostSide ?: return@LaunchedEffect
                // The kept impression's focus follows to the Ghost, which holds the window.
                if (focusedSides[winner] == true) runCatching { requesters.getValue(loser).requestFocus() }
                if (rest) {
                    motion.snap(loser, restOffsets[loser])
                    motion.snap(winner, ConveyPalimpsestOffset(0f, 0f))
                } else {
                    coroutineScope {
                        launch { motion.go(loser, restOffsets[loser], grammar, "dismiss") }
                        launch { motion.go(winner, ConveyPalimpsestOffset(0f, 0f), grammar, "confirm") }
                    }
                }
                registered = true
            }
        }

        // Focus back on the field once its Ghost has been committed away.
        val fieldFocus = remember { FocusRequester() }
        var fieldFocusable by remember { mutableStateOf(false) }
        val focusRequest = state.focusRequestOf(key)
        LaunchedEffect(focusRequest) {
            if (focusRequest == 0) return@LaunchedEffect
            fieldFocusable = true
            runCatching { fieldFocus.requestFocus() }
        }

        val fieldVisible = c == null || (c.phase == ConveyPalimpsestPhase.Chosen && registered)
        val shownText = if (c != null && c.phase == ConveyPalimpsestPhase.Chosen && registered) c.value(c.chosen!!) else effective

        Box(
            modifier
                .hoverable(hover)
                .focusRequester(fieldFocus)
                .focusProperties { canFocus = fieldFocusable }
                .onFocusChanged { if (!it.hasFocus) fieldFocusable = false }
                .focusable(),
        ) {
            // The field's own text sets the size and the type; hidden while it is doubled.
            Text(
                shownText,
                style = style,
                modifier = if (fieldVisible) Modifier else Modifier.alpha(0f).clearAndSetSemantics { },
            )
            if (c != null) {
                Box(
                    Modifier
                        .matchParentSize()
                        .semantics { contentDescription = "${state.name(key)}: two versions" },
                ) {
                    // Ours is printed over theirs.
                    for (side in listOf(ConveyPalimpsestSide.Theirs, ConveyPalimpsestSide.Ours)) {
                        composeKey(side) {
                            val ghost = c.phase == ConveyPalimpsestPhase.Chosen && c.ghostSide == side
                            val keptAndSettled = c.phase == ConveyPalimpsestPhase.Chosen && c.chosen == side && registered
                            if (keptAndSettled) return@composeKey
                            val who = c.label(side)
                            val value = c.value(side)
                            val impressionLabel = conveyPalimpsestImpressionLabel(who, value, ghost)
                            val baseline = conveyPalimpsestOffsets(fontPx, linePx, true)[side]
                            val ink = when {
                                ghost -> 0.22f
                                dragSide == side -> 1f
                                side == ConveyPalimpsestSide.Theirs -> 0.55f
                                else -> 1f
                            }
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .graphicsLayer {
                                        val at = if (dragSide == side) {
                                            Offset(baseline.x + dragDelta.x, baseline.y + dragDelta.y)
                                        } else {
                                            motion.at(side)
                                        }
                                        translationX = at.x
                                        translationY = at.y
                                        alpha = ink
                                    }
                                    .focusRequester(requesters.getValue(side))
                                    .onFocusChanged {
                                        focusedSides[side] = it.isFocused
                                        state.hold(key, side, it.isFocused)
                                    }
                                    .pointerInput(c.id, side, c.phase) {
                                        if (c.phase != ConveyPalimpsestPhase.Doubled) return@pointerInput
                                        detectDragGestures(
                                            onDragStart = {
                                                dragDelta = Offset.Zero
                                                dragSide = side
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                dragDelta += amount
                                            },
                                            onDragEnd = {
                                                val delta = dragDelta
                                                val progress = conveyPalimpsestProgress(delta.x, delta.y, baseline.x, baseline.y)
                                                coroutines.launch {
                                                    // Hand the finger's place to the animation, then let go.
                                                    motion.snap(side, ConveyPalimpsestOffset(baseline.x + delta.x, baseline.y + delta.y))
                                                    dragSide = null
                                                    dragDelta = Offset.Zero
                                                    if (conveyPalimpsestRegisters(progress)) {
                                                        state.choose(key, side)
                                                    } else {
                                                        // Let go short of register: it swings back to where it can be read.
                                                        val back = conveyPalimpsestOffsets(fontPx, linePx, separated)[side]
                                                        if (rest) motion.snap(side, back) else motion.go(side, back, grammar, "morph")
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                val delta = dragDelta
                                                coroutines.launch {
                                                    motion.snap(side, ConveyPalimpsestOffset(baseline.x + delta.x, baseline.y + delta.y))
                                                    dragSide = null
                                                    dragDelta = Offset.Zero
                                                    val back = conveyPalimpsestOffsets(fontPx, linePx, separated)[side]
                                                    if (rest) motion.snap(side, back) else motion.go(side, back, grammar, "morph")
                                                }
                                            },
                                        )
                                    }
                                    .clickable(onClickLabel = if (ghost) "Show both again" else "Keep", role = Role.Button) {
                                        if (c.phase == ConveyPalimpsestPhase.Doubled) {
                                            state.choose(key, side)
                                        } else if (ghost) {
                                            state.restore(key)
                                        }
                                    }
                                    .semantics(mergeDescendants = true) { contentDescription = impressionLabel },
                            ) {
                                Text(value, style = style)
                                // Whose each is: shown while the sheets are pulled apart.
                                if (separated && !ghost) {
                                    Text(
                                        who,
                                        style = style.copy(fontSize = (style.fontSize.takeIf { it.isSpecified } ?: 16.sp) * 0.6f),
                                        modifier = Modifier
                                            .graphicsLayer { translationX = fontPx * 0.75f }
                                            .alpha(0.8f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The framework's replacement for sync-conflict modals. A conflict modal lists two whole copies of
 * a record side by side, away from the record, and asks which one to keep. A palimpsest leaves the
 * record where it is and prints only what disagrees twice, like a sheet run through the press two
 * times out of register: a field both versions agree on reads once; a field they disagree on
 * carries both impressions, slightly apart. Nothing else says "conflict".
 *
 * - **Pull the sheets apart.** Hovering, focusing or pressing a doubled field's impressions
 *   separates them (`reveal`): one rises half a line, the other drops half a line, each showing its
 *   version's label, so both can be read. Leaving lets them settle back out of register (`dismiss`).
 * - **Drag one into register.** Dragging an impression back over the field's own place, at least
 *   three quarters of the way ([CONVEY_PALIMPSEST_REGISTER_FRACTION]), and letting go keeps it; a
 *   tap, Enter or Space on it does the same. It settles into register (`confirm`) and the field
 *   reads its value. A shorter drag swings back (`morph`).
 * - **The other becomes a Ghost.** The impression not kept stays, faint (22 % ink) and out of
 *   register, for the state's window (10 s). Pressing it opens the conflict again with the text
 *   the field had; focus on it holds the window; its end calls `onCommit`, the caller's signal to
 *   write the resolution.
 *
 * Fields are the [ConveyPalimpsestScope.Field]s in [content] (their key; `label` names them in
 * words). They hold plain text. `state.compare(ours, theirs)` doubles every field whose two values
 * differ once whitespace is collapsed ([conveyPalimpsestDiff]) and returns their keys.
 *
 * ```kotlin
 * val sync = rememberConveyPalimpsestState(onCommit = { field, _, value -> api.resolve(field, value) })
 * ConveyPalimpsest(sync) {
 *     Column {
 *         Field("title", "Dinner", label = "Title", style = MaterialTheme.typography.titleLarge)
 *         Field("time", "7 pm", label = "Time")
 *     }
 * }
 * sync.compare(
 *     ConveyPalimpsestVersion("Yours", mapOf("title" to "Dinner", "time" to "7 pm")),
 *     ConveyPalimpsestVersion("Ada’s", mapOf("title" to "Dinner", "time" to "8 pm")),
 * ) // ["time"]
 * ```
 *
 * Each impression is a button in the field's own type ("Yours: 7 pm. Press to keep"; the Ghost,
 * "Ada’s: 8 pm, not kept. Press to show both again") inside a group per field. The field's
 * own text is hidden while it is doubled, so it is not read twice. A polite live region says "1
 * field differs: Time", "Time: Ada’s kept" and "Time: both versions shown".
 *
 * **Reduced motion** ([ConveyMotionPolicy.Rest]): nothing moves on its own. The impressions
 * separate, settle and register at once, and a drag still follows the finger.
 *
 * Differences from convey-web: a field's text is the `text` argument and a kept value is shown in
 * its place until `text` changes (the web writes the field's `textContent`); the pointer pulls the
 * sheets apart while it is over the field's own box (convey-web's layer reaches half a line past
 * it), though focus and a press do too; the field takes the committed value's place and focus is
 * returned to it only after a committed Ghost had focus. Not done: inputs and rich text as fields,
 * more than two versions, and separated impressions overlap whatever is half a line above and
 * below the field until the pointer or focus leaves.
 *
 * Jobs ([ConveyPalimpsestJobs]): Separate (the two versions), Confirm (registering one), Report
 * (only what differs doubles), and the derived Identify (whose each is) and Locate (on the field).
 */
@Composable
fun ConveyPalimpsest(
    state: ConveyPalimpsestState,
    modifier: Modifier = Modifier,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    content: @Composable ConveyPalimpsestScope.() -> Unit,
) {
    val rest = rememberConveyMotionPolicy() == ConveyMotionPolicy.Rest
    val scope = remember(state) { ConveyPalimpsestScope(state) }
    scope.grammar = grammar
    scope.rest = rest
    Box(
        modifier.conveyEmploymentOf(
            declared = setOf(ConveyJob.Separate, ConveyJob.Confirm, ConveyJob.Report),
            derived = setOf(ConveyJob.Identify, ConveyJob.Locate),
            ambient = false,
        ),
    ) {
        scope.content()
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
