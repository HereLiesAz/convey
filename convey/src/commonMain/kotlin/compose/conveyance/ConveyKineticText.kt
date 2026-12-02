package compose.conveyance

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Text is a composable, not a label.
 *
 * Every other element in this library carries the grammar — shape, color, and hierarchy
 * are never just "styling," they are signals. Type has been the one exception: most
 * Compose surfaces treat [Text] as inert content dropped into a layout. [ConveyKineticText]
 * closes that gap. A headline is not less alive than a FAB; it has simply never been asked
 * to demonstrate it.
 *
 * Each glyph gets its own phase of [idle] via [staggerMs] — a word breathing in unison is
 * one puppet; a word whose letters breathe out of phase is a colony. That distinction is
 * not decorative, it is the same "resourceful minimalism" argument the Manifesto makes for
 * every other element: don't animate the container when animating the parts says more. All
 * glyphs share one clock, so a long line is one animation, not one per letter.
 *
 * When [triggerKey] changes (typically on a tap), each glyph plays its burst, started
 * [staggerMs] after the one before — a wave passing left to right, not a simultaneous flash.
 * That stagger IS the message for a burst: "this word noticed you, one letter at a time."
 *
 * ```kotlin
 * var struck by remember { mutableStateOf(0) }
 *
 * ConveyKineticText(
 *     text = "KINETIC",
 *     idle = ConveyLife.Wobble(period = 4500L),
 *     staggerMs = 90L,
 *     triggerKey = struck,
 *     onClick = { struck++ },
 *     style = MaterialTheme.typography.displayMedium,
 * )
 * ```
 *
 * **What a glyph is.** The text is cut into user-perceived characters (see `splitGraphemes`), so
 * an emoji, a flag or an accented letter is never torn in two. Scripts whose letters join or
 * reorder (Arabic, Hebrew, the Indic scripts, Thai and others) cannot be cut at all, so such a
 * text moves as one piece instead. Laying Latin letters out one `Text` each also drops the kerning
 * between them, so the per-glyph layout is used only while something is actually moving per
 * glyph; a still word is one ordinary `Text`.
 *
 * **Accessibility.** The text is announced once, whole, however many glyphs it is drawn as. With
 * [onClick] it is a button.
 *
 * @param text The word or phrase.
 * @param idle The continuous per-glyph motion. [ConveyLife.None] for text that should sit
 *   still until struck — stillness is itself a valid, deliberate signal (see LIBRARY.md:
 *   not every element must move to prove it's alive; some communicate by refusing to fidget).
 * @param staggerMs Delay between each glyph's phase and, on trigger, its burst. 0 = unison.
 * @param triggerKey Any value; a change after the first composition plays [burstMeaning] across
 *   all glyphs, staggered. The first composition never plays.
 * @param burstMeaning Grammar entry for the triggered burst. Defaults to "delight" — reserve
 *   it, per the grammar's own rule, for moments that deserve peak expressiveness.
 * @param onClick Optional; when present the text becomes interactive chrome, not prose.
 * @param motion The policy this text obeys; null reads [rememberConveyMotionPolicy]. Under
 *   [ConveyMotionPolicy.Rest] it is a plain `Text`.
 */
@Composable
fun ConveyKineticText(
    text: String,
    idle: ConveyLife = ConveyLife.None,
    staggerMs: Long = 90L,
    triggerKey: Any = 0,
    burstMeaning: String = "delight",
    peakBurstScale: Float = 1.4f,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    style: TextStyle = TextStyle.Default,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    motion: ConveyMotionPolicy? = null,
) {
    val policy = motion ?: rememberConveyMotionPolicy()
    val stagger = staggerMs.coerceAtLeast(0L)
    val shaped = remember(text) { needsContextualShaping(text) }
    val glyphs = remember(text, shaped) { if (shaped) listOf(text) else splitGraphemes(text) }

    val idleActive = policy != ConveyMotionPolicy.Rest && ConveyLifeMotion.isIdle(idle)
    val clock = rememberConveyLifeClock(
        policy = if (idleActive) policy else ConveyMotionPolicy.Rest,
        spanMs = if (idleActive) ConveyLifeMotion.spanMs(idle, policy, (glyphs.size - 1) * stagger) else 0L,
    )

    val spec = remember(grammar, burstMeaning) { grammar[burstMeaning] }
    val curve = remember(spec, peakBurstScale) { ConveyBurstCurve(peakBurstScale, spec) }
    val burstClock = remember { Animatable(0f) }
    val seenFirstTrigger = remember { BooleanArray(1) }
    LaunchedEffect(triggerKey) {
        if (!seenFirstTrigger[0]) {
            seenFirstTrigger[0] = true
            return@LaunchedEffect
        }
        if (policy == ConveyMotionPolicy.Rest) return@LaunchedEffect
        val total = (glyphs.size - 1) * stagger + curve.durationMs
        burstClock.snapTo(0f)
        burstClock.animateTo(total.toFloat(), tween(total.toInt(), easing = LinearEasing))
    }

    // The one-Text-per-glyph layout is worth its kerning loss only while a glyph is moving on its
    // own: an idle profile that is running, or a burst in flight.
    val perGlyph = !shaped && glyphs.size > 1 && (idleActive || burstClock.isRunning)

    fun glyphModifier(index: Int): Modifier = if (policy == ConveyMotionPolicy.Rest) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            val frame = if (idleActive) {
                ConveyLifeMotion.frame(idle, policy, clock.longValue, index * stagger)
            } else {
                ConveyLifeFrame.Neutral
            }
            val burst = curve.scaleAt(burstClock.value - index * stagger)
            scaleX = frame.scale * burst
            scaleY = frame.scale * frame.scaleY * burst
            alpha = frame.alpha
            rotationZ = frame.rotationZ
        }
    }

    val clickable = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    if (perGlyph) {
        Row(
            modifier = modifier
                .then(clickable)
                .clearAndSetSemantics { this.text = AnnotatedString(text) },
        ) {
            glyphs.forEachIndexed { index, glyph ->
                Text(text = glyph, style = style, modifier = glyphModifier(index))
            }
        }
    } else {
        Text(text = text, style = style, modifier = modifier.then(clickable).then(glyphModifier(0)))
    }
}

/**
 * The scale curve of one glyph's burst, sampled by time instead of run as an animation of its own:
 * a rise to [peak] over [BURST_RISE_MS], then the grammar meaning's own spec back to rest. Being a
 * function of time is what lets one clock drive every glyph of a word, each shifted by its stagger.
 */
internal class ConveyBurstCurve(peak: Float, spec: AnimationSpec<Float>) {
    private val rise = TargetBasedAnimation(
        animationSpec = tween(BURST_RISE_MS, easing = FastOutSlowInEasing),
        typeConverter = Float.VectorConverter,
        initialValue = 1f,
        targetValue = peak,
    )
    private val fall = TargetBasedAnimation(
        animationSpec = spec,
        typeConverter = Float.VectorConverter,
        initialValue = peak,
        targetValue = 1f,
    )

    /** Total length of one glyph's burst, in milliseconds. */
    val durationMs: Long = BURST_RISE_MS + fall.durationNanos / NANOS_PER_MS

    /** The glyph's scale [localMs] after its own burst began: 1 before it starts and after it ends. */
    fun scaleAt(localMs: Float): Float = when {
        localMs <= 0f -> 1f
        localMs < BURST_RISE_MS -> rise.getValueFromNanos((localMs * NANOS_PER_MS).toLong())
        localMs < durationMs -> fall.getValueFromNanos(((localMs - BURST_RISE_MS) * NANOS_PER_MS).toLong())
        else -> 1f
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}

/**
 * Context-aware kinetic text: each word's idle motion is chosen by its own verb class, not
 * one profile applied uniformly across the whole sentence.
 *
 * This is [ConveyKineticText] driven by [ConveyVerbLexicon] — a full implementation of
 * `docs/kinetic-text-verb-classification.md`'s architecture over real Princeton WordNet and
 * VerbNet data, not a hand-picked word list. Every word is looked up
 * ([ConveyVerbLexicon.classify], passing the whole sentence as its own disambiguating context)
 * and mapped to a [ConveyLife] profile ([ConveyVerbClass.toConveyLife]); a word with no WordNet
 * verb entry at all (slang, a typo, a proper noun) renders with [fallback] rather than a guessed
 * motion. Genuinely polysemous verbs are disambiguated per-sentence via the Simplified Lesk
 * algorithm — see [ConveyVerbLexicon.classify]'s own doc comment for exactly how, and for its
 * honestly-documented limits (Lesk can fail to disambiguate when the sentence's vocabulary
 * doesn't literally overlap any candidate sense's dictionary gloss).
 *
 * ```kotlin
 * ConveyKineticSentence(
 *     text = "He told her the exciting news",
 *     style = MaterialTheme.typography.headlineSmall,
 * )
 * // "told" resolves to Communication; "yeeted" (not in Princeton WordNet 3.0) would resolve
 * // to Unclassified and render with `fallback` instead.
 * ```
 *
 * Words wrap onto further lines when the sentence is wider than its space. The sentence is
 * announced once, whole. Until [ConveyLexicons] has loaded (see [ConveyLexicons.warmUp]) the
 * sentence shows as plain text, so the first frame never waits on the lexicon.
 *
 * Not implemented: syntactic coercion (report §"Selectional Restrictions and Syntactic
 * Coercion"). `ConveyKineticSentence` classifies each verb in isolation from real WordNet/
 * VerbNet sense data, but has no parser, so it cannot detect a caused-motion construction (NP V
 * NP PP) overriding a verb's own semantics — e.g. "The crowd laughed the clown off the stage"
 * classifies "laughed" by its ordinary WordNet senses (a communication/emotion verb), not by the
 * NP V NP PP frame's own injected CAUSE+MOTION predicates the report describes, which a real
 * implementation of that section would need a syntactic parser to detect.
 *
 * @param text The sentence. Split on whitespace; punctuation attached to a word (e.g. "stage.")
 *   is kept in the rendered glyphs but stripped before lexicon lookup (the lexicons normalise
 *   their input). Also passed as the disambiguating context to every word's own
 *   [ConveyVerbLexicon.classify] call.
 * @param fallback Idle motion for a word [ConveyVerbLexicon.classify] can't place —
 *   [ConveyLife.None] by default, so an unrecognized word sits still rather than fidgets.
 * @param wordSpacing Horizontal gap between words.
 * @param motion As for [ConveyKineticText]; also gates the whole-line entrance slide.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConveyKineticSentence(
    text: String,
    staggerMs: Long = 90L,
    wordSpacing: Dp = 6.dp,
    fallback: ConveyLife = ConveyLife.None,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    style: TextStyle = TextStyle.Default,
    modifier: Modifier = Modifier,
    motion: ConveyMotionPolicy? = null,
) {
    val ready by produceState(ConveyLexicons.isLoaded) {
        ConveyLexicons.warmUp()
        value = true
    }
    if (!ready) {
        Text(text = text, style = style, modifier = modifier)
        return
    }

    val policy = motion ?: rememberConveyMotionPolicy()
    val words = remember(text) { text.split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val classes = remember(text, words) { words.map { ConveyVerbLexicon.classify(it, context = text) } }

    // Global kineticism (report §"Global Kineticism, Local Kineticism, and Fluid Typography"):
    // PurePath/Scalar are *spatial-path* verb classes -- toConveyLife() maps them to
    // ConveyLife.None deliberately, since per-glyph idle motion can't express "this sentence
    // moved from somewhere." A sentence whose own verb resolves to either instead slides the
    // whole line in via ConveyTransform, once, on entry -- real translation, not a metaphor for it.
    val hasGlobalMotion = classes.any { it == ConveyVerbClass.PurePath || it == ConveyVerbClass.Scalar }
    val flowModifier = if (hasGlobalMotion && policy != ConveyMotionPolicy.Rest) {
        modifier.conveyTransform(grammar) { Modifier.slideIn(horizontal = true) }
    } else {
        modifier
    }

    FlowRow(
        modifier = flowModifier.clearAndSetSemantics { this.text = AnnotatedString(text) },
        horizontalArrangement = Arrangement.spacedBy(wordSpacing),
    ) {
        words.forEachIndexed { index, word ->
            val verbClass = classes[index]
            val idle = if (verbClass == ConveyVerbClass.Unclassified) fallback else verbClass.toConveyLife()
            ConveyKineticText(
                text = word,
                idle = idle,
                staggerMs = staggerMs,
                grammar = grammar,
                style = style,
                motion = policy,
            )
        }
    }
}
