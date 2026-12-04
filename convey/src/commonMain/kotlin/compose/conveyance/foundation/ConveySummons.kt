package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Consequence
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyPracticeRegistry
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyPracticeRegistry
import compose.conveyance.conveyEmploymentOf
import kotlinx.coroutines.launch

/*
 * The framework's replacement for the command palette, the help centre and "No results", built
 * first in convey-web (`<convey-summons>`) and ported here at parity: the same matching, the same
 * lift and recede, the same escort-then-invoke rule and words.
 */

/** The jobs a summons does (`employment.jobs`): Locate, Identify, Separate, Navigate, Report. */
val ConveySummonsJobs: Set<ConveyJob> =
    setOf(ConveyJob.Locate, ConveyJob.Identify, ConveyJob.Separate, ConveyJob.Navigate, ConveyJob.Report)

/** The lower-cased words of [text]: runs of letters and digits. */
fun conveySummonsWords(text: String): List<String> {
    val words = mutableListOf<String>()
    val current = StringBuilder()
    for (c in text.lowercase()) {
        if (c.isLetterOrDigit()) {
            current.append(c)
        } else if (current.isNotEmpty()) {
            words += current.toString()
            current.clear()
        }
    }
    if (current.isNotEmpty()) words += current.toString()
    return words
}

/**
 * The terms [act] can be found by: its verb, the words of its id and of its consequence's subject,
 * destination, collection, property and target, then the words of [label] (the offer's purpose).
 * Deduplicated, in that order. The same as convey-web's `summonsTermsOf`.
 */
fun conveySummonsTermsOf(act: Act, label: String = ""): List<String> {
    val parts = mutableListOf(act.verb.name, act.id.value)
    when (val c = act.consequence) {
        is Consequence.Reveal -> parts += c.target.value
        is Consequence.Enter -> parts += c.target.value
        is Consequence.Create -> parts += listOf(c.subject.value, c.into.value)
        is Consequence.Destroy -> parts += listOf(c.subject.value, c.target.value)
        is Consequence.Alter -> parts += listOf(c.subject.value, c.property, c.target.value)
        is Consequence.Send -> parts += listOf(c.subject.value, c.to.value)
    }
    parts += label
    return parts.flatMap(::conveySummonsWords).distinct()
}

/** What [conveySummonsMatch] found: matching candidates' indices, and query words that begin no term. */
data class ConveySummonsMatch(val matches: List<Int>, val unknown: List<String>)

/**
 * Which [candidates] (each a list of terms) [query] finds: a candidate matches when every word of
 * the query begins one of its terms, directly or through [aliases] (a resolved word, matched as
 * its whole term). An empty query matches nothing.
 */
fun conveySummonsMatch(
    query: String,
    candidates: List<List<String>>,
    aliases: Map<String, String> = emptyMap(),
): ConveySummonsMatch {
    val words = conveySummonsWords(query)
    if (words.isEmpty()) return ConveySummonsMatch(emptyList(), emptyList())
    fun hits(term: String, word: String) = term.startsWith(word) || aliases[word] == term
    val matches = candidates.indices.filter { i -> words.all { w -> candidates[i].any { hits(it, w) } } }
    val unknown = words.filter { w -> candidates.none { c -> c.any { hits(it, w) } } }.distinct()
    return ConveySummonsMatch(matches, unknown)
}

/** What the live region says for [names] found by [query], with [via] the resolved words (word to term). */
internal fun conveySummonsReport(query: String, names: List<String>, via: List<Pair<String, String>>): String {
    if (conveySummonsWords(query).isEmpty()) return ""
    if (names.isEmpty()) return "No act matches “${query.trim()}”"
    val shown = names.take(ANNOUNCED_NAMES).joinToString(", ")
    val more = if (names.size > ANNOUNCED_NAMES) ", and ${names.size - ANNOUNCED_NAMES} more" else ""
    val resolved = if (via.isEmpty()) "" else via.joinToString(", ") { (w, t) -> "“$w” as $t" } + ". "
    return "$resolved${names.size} ${if (names.size == 1) "act" else "acts"}: $shown$more"
}

/** How many names the live region reads before "and N more". */
private const val ANNOUNCED_NAMES = 3

/** The shortest unknown word worth resolving: shorter ones are still being typed. */
private const val MIN_RESOLVE_LENGTH = 3

/** Whether choosing an act escorts to it or, once the person is fluent with it, presses it. */
enum class ConveySummonMode { Escort, Invoke }

/** What a choice is about to do; `onSummon` returning false keeps the summons from doing it. */
data class ConveySummon(val act: Act, val entry: ConveyActEntry, val mode: ConveySummonMode, val query: String)

/**
 * The state of a [ConveySummons]: the query and what it found. Hoist it to read the results or
 * to [choose] from outside the field.
 */
@Stable
class ConveySummonsState {
    /** The text in the field. Setting it searches, as typing does. */
    var query: String by mutableStateOf("")

    /** The matched acts, in reading order. */
    var results: List<ConveyActEntry> by mutableStateOf(emptyList())
        internal set

    /** Index into [results] of the match the arrow keys are on, or -1. */
    var activeIndex: Int by mutableIntStateOf(-1)
        internal set

    /** The active match, or null. */
    val active: ConveyActEntry? get() = results.getOrNull(activeIndex)

    internal var chooser: (ConveyActEntry?) -> Unit = {}

    /** Clears the query and restores the surface. */
    fun clear() {
        query = ""
    }

    /** Chooses [entry] (the active match by default): escorts to it, or presses it once the person is fluent. */
    fun choose(entry: ConveyActEntry? = active) = chooser(entry)
}

/** Remembers a [ConveySummonsState]. */
@Composable
fun rememberConveySummonsState(): ConveySummonsState = remember { ConveySummonsState() }

/**
 * The framework's replacement for the command palette, the help centre and "No results". A
 * command palette is a second, floating copy of the surface's acts, in a list standing in front of
 * the surface and teaching nothing about where those acts live. In a summons the surface itself is
 * the result list (`one-element.identity`): typing lifts every matching act where it already lives
 * and recedes the rest, so the answer to "how do I…" is the control, in its place.
 *
 * - **What is searched is derived, not typed again.** Every `ConveyOffer(act = ...)` inside the
 *   same [compose.conveyance.ConveySystem] registers in its [ConveyActRegistry]; the summons reads
 *   it. An act is found by its verb, the words of its id and consequence, and the offer's purpose
 *   ([conveySummonsTermsOf]); every word typed must begin one of its terms ([conveySummonsMatch]).
 * - **Lift and recede.** A match rises a little toward the person on `reveal`, the rest sink back
 *   and fade on `dismiss`, clearing returns them on `morph`; under Rest a match gains a 1 dp outline
 *   and the rest fade, at once. The active match (arrow keys) carries a 2 dp outline always, since
 *   focus stays in the field.
 * - **Choosing escorts, until practice says otherwise.** Enter (or [ConveySummonsState.choose]) on
 *   a match does not run it: the summons clears, the offer is brought into view and focused, and it
 *   shows itself with one Tell (`tell`). Once the person has operated that act [fluentAfter] times
 *   (counted in [practice] from each real invocation of a registered offer, `practice.decay`),
 *   choosing it presses the offer instead, through the offer's own path, so a gated act still
 *   refuses and escorts to its gate.
 * - **No "No results".** When nothing matches, nothing on the surface changes, the field resists
 *   once (`refuse`), and a polite live region says so in words. An unknown word of three letters or
 *   more can be resolved to a known term through [resolver] (for example through `ConveyVerbLexicon`
 *   synonyms); answers outside the known terms count as none, and nothing is announced while one is
 *   pending.
 *
 * The field is labelled [label]. The live region gives the count and the first three names, the
 * active match ("2 of 3: Delete draft") as the arrows move, and the absence of a match. ArrowDown
 * and ArrowUp move between matches in reading order, Enter chooses, Escape clears.
 *
 * Outside a [compose.conveyance.ConveySystem] there is no registry, and the summons finds nothing.
 *
 * Jobs ([ConveySummonsJobs]): Locate, Identify, Separate, Navigate, Report.
 *
 * @param fluentAfter Operations of an act after which choosing it presses it. Default 3.
 * @param practice Where operations are counted, keyed by act id; the system's registry by default.
 * @param onSummon Called before a choice escorts or invokes; return false to do neither.
 */
@Composable
fun ConveySummons(
    modifier: Modifier = Modifier,
    state: ConveySummonsState = rememberConveySummonsState(),
    label: String = "Find an act",
    placeholder: String? = null,
    fluentAfter: Int = 3,
    practice: ConveyPracticeRegistry = LocalConveyPracticeRegistry.current,
    resolver: (suspend (word: String, known: List<String>) -> String?)? = null,
    onSummon: (ConveySummon) -> Boolean = { true },
    registry: ConveyActRegistry? = LocalConveyActRegistry.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
) {
    val scope = rememberCoroutineScope()
    val entries = registry?.entries.orEmpty()
    // An offer not placed on screen with an area cannot be lifted where it lives, so it is not a
    // match (convey-web: hidden, inert or not rendered); it still recedes with the rest.
    val shown = entries.filter { e -> e.bounds?.let { it.width > 0f && it.height > 0f } == true }
    val candidates = shown.map { conveySummonsTermsOf(it.act, it.purpose) }
    // Resolved words (word to term, or null for none), until the registered acts change.
    val actsKey = entries.map { it.act.id.value to it.purpose }
    val resolved = remember(actsKey) { mutableStateMapOf<String, String?>() }
    val resolving = remember(actsKey) { mutableStateMapOf<String, Boolean>() }
    val aliases = resolved.entries.mapNotNull { (w, t) -> t?.let { w to it } }.toMap()

    val query = state.query
    val found = conveySummonsMatch(query, candidates, aliases)
    val matches = found.matches.map { shown[it] }
    val pending = found.unknown.any { resolving[it] == true }

    var status by remember { mutableStateOf("") }
    var refused by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    val latestOnSummon by rememberUpdatedState(onSummon)

    // Results and the active match follow the query; the active one survives a narrower query.
    val keep = state.active?.let { matches.indexOf(it) } ?: -1
    val activeIndex = when {
        matches.isEmpty() -> -1
        keep >= 0 -> keep
        else -> 0
    }
    val active = matches.getOrNull(activeIndex)
    SideEffect {
        state.results = matches
        state.activeIndex = activeIndex
    }

    // Lift the matches, recede the rest; with no match, everything stands as it was.
    SideEffect {
        val lifted = matches.toSet()
        for (entry in entries) {
            entry.posture = when {
                matches.isEmpty() -> ConveySummonsPosture.None
                entry in lifted -> ConveySummonsPosture.Lifted
                else -> ConveySummonsPosture.Receded
            }
            entry.active = matches.isNotEmpty() && entry === active
        }
    }
    DisposableEffect(registry) {
        onDispose {
            registry?.entries?.forEach {
                it.posture = ConveySummonsPosture.None
                it.active = false
            }
        }
    }

    // A genuine operation of a registered act: count it, and let the surface come back.
    DisposableEffect(registry, practice) {
        val stop = registry?.onInvoke { act ->
            practice.recordOperation(act.id.value)
            if (state.query.isNotEmpty()) state.clear()
        }
        onDispose { stop?.invoke() }
    }

    // Unknown words go to the resolver.
    val known = candidates.flatten().distinct()
    LaunchedEffect(found.unknown, resolver, actsKey) {
        val r = resolver ?: return@LaunchedEffect
        for (word in found.unknown) {
            if (word.length < MIN_RESOLVE_LENGTH || word in resolved || resolving[word] == true) continue
            resolving[word] = true
            // On the composition's scope, not this effect's: a further keystroke must not strand it.
            scope.launch {
                val term = try {
                    r(word, known)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                resolved[word] = term?.takeIf { it in known }
                resolving.remove(word)
            }
        }
    }

    // Words, and the field's one refusal per fruitless query.
    val names = matches.map { it.purpose.trim().ifEmpty { it.act.id.value } }
    val via = conveySummonsWords(query).filter { it in aliases }.map { it to aliases.getValue(it) }
    LaunchedEffect(query, names, pending) {
        if (!pending) status = conveySummonsReport(query, names, via)
        if (conveySummonsWords(query).isEmpty() || names.isNotEmpty()) {
            refused = false
        } else if (!pending && !refused) {
            refused = true
            shake.playRefuseShake(grammar)
        }
    }

    SideEffect {
        state.chooser = choose@{ entry ->
            if (entry == null) return@choose
            val mode = if (practice.operationCount(entry.act.id.value) >= fluentAfter) ConveySummonMode.Invoke else ConveySummonMode.Escort
            if (!latestOnSummon(ConveySummon(entry.act, entry, mode, state.query))) return@choose
            state.clear()
            if (mode == ConveySummonMode.Invoke) {
                entry.press()
            } else {
                scope.launch {
                    entry.escort()
                    entry.tells++
                }
            }
        }
    }

    val ink = LocalContentColor.current
    val textStyle = LocalTextStyle.current.copy(color = ink)
    Box(
        modifier = modifier.conveyEmploymentOf(
            // Locate and Identify are derived: each match is shown where it lives, matched from not.
            declared = setOf(ConveyJob.Separate, ConveyJob.Navigate, ConveyJob.Report),
            derived = setOf(ConveyJob.Locate, ConveyJob.Identify),
            ambient = false,
        ),
    ) {
        BasicTextField(
            value = query,
            onValueChange = { state.query = it },
            singleLine = true,
            textStyle = textStyle,
            cursorBrush = SolidColor(ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { state.choose() }),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = conveyRefuseShakeOffset(shake.value, 6.dp.toPx()) }
                .drawBehind {
                    val y = size.height - 0.5.dp.toPx()
                    drawLine(ink, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionDown, Key.DirectionUp -> {
                            val n = state.results.size
                            if (n == 0) return@onPreviewKeyEvent false
                            val step = if (event.key == Key.DirectionDown) 1 else -1
                            state.activeIndex = (state.activeIndex + step + n) % n
                            val entry = state.results[state.activeIndex]
                            scope.launch { entry.reveal() }
                            status = "${state.activeIndex + 1} of $n: ${entry.purpose.trim().ifEmpty { entry.act.id.value }}"
                            true
                        }
                        Key.Enter, Key.NumPadEnter -> {
                            if (state.results.isEmpty()) return@onPreviewKeyEvent false
                            state.choose()
                            true
                        }
                        Key.Escape -> {
                            if (state.query.isEmpty()) return@onPreviewKeyEvent false
                            state.clear()
                            true
                        }
                        else -> false
                    }
                }
                .semantics { contentDescription = label }
                .padding(vertical = 4.dp),
            decorationBox = { field ->
                Box {
                    if (query.isEmpty() && placeholder != null) Text(placeholder, style = textStyle.copy(color = ink.copy(alpha = 0.5f)))
                    field()
                }
            },
        )
        // The polite live region: the count and names, the active match, or the absence of one.
        Box(
            Modifier
                .size(1.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = status
                },
        )
    }
}
