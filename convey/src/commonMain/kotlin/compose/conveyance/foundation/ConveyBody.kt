package compose.conveyance.foundation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.LocalConveyStyle
import compose.conveyance.ConveyKineticText
import compose.conveyance.ConveyLexicons
import compose.conveyance.ConveyLife
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyNounAnimacy
import compose.conveyance.ConveyNounCountability
import compose.conveyance.ConveyNounLexicon
import compose.conveyance.ConveyVerbClass
import compose.conveyance.ConveyVerbLexicon
import compose.conveyance.rememberConveyMotionPolicy
import compose.conveyance.toConveyLife
import compose.conveyance.tokens.ConveyTypeVariation
import compose.conveyance.tokens.conveyTypeFontFamily

/**
 * The Body block: [ConveyDesign]'s sibling for body-level prose. Where `DESIGN` composes the
 * small number of dominant, occasional lines that establish a page's hierarchy, the Body block is
 * for the prose read at length beneath them: a `Paragraph`, a `Quote`. It is this library's own
 * extension of the Conveyance Manifesto; the canon does not define a Body block, so nothing here
 * cites it.
 *
 * It never chooses a paragraph's semantic role: each line is announced once, whole, as the text
 * it is, however many words and glyphs it is drawn as. Motion and weight are layered on top of
 * that.
 *
 * **One classification, two outputs.** [ConveyBodyClassifier] runs the same verb/noun
 * classification built for kinetic typography ([ConveyVerbLexicon]/[ConveyNounLexicon]) once per
 * word, and that single result drives both the emotive motion (via the existing [toConveyLife]
 * mapping [compose.conveyance.ConveyKineticSentence] already uses) and a fluid font weight. Words
 * are classified without their punctuation, so the last word of a sentence moves like any other.
 *
 * **Restrained motion.** Prose is read for a long time, so by default motion is capped at
 * [ConveyMotionPolicy.Economy]: a word plays one cycle of its idle profile and rests. A
 * continuously moving page is a choice the caller makes with `maxMotion = ConveyMotionPolicy.Full`,
 * and a person's own reduced-motion setting always wins. Whatever the tier, every line in the
 * block is treated the same way, so a page never reads as half alive.
 *
 * **Wrapping and scrolling.** Words wrap as ordinary text does. Given a bounded height the block
 * scrolls itself and each line enters as it scrolls into view (a `Paragraph` horizontally, a
 * `Quote` vertically); that entrance is skipped when everything fits, so nothing is left faded.
 * Given an unbounded height (inside a scrolling parent, a `LazyColumn`) it lays out in full, with
 * no scrolling of its own and no entrance, and the parent scrolls it.
 *
 * Weight renders through the real Azrienoch `wght` axis via [conveyTypeFontFamily], one
 * `FontFamily` resolution per word's fluid weight. The weight-delta mapping in
 * [ConveyBodyClassifier] is a ratio tool in the same spirit as [ConveyDesignSolver.inkScore]: a
 * deliberate, documented judgment call about which verb classes should read as heavier, not an
 * empirically validated scale. Until [ConveyLexicons] has loaded the lines show as plain text.
 */
enum class ConveyBodyRole(internal val parallaxDirection: ConveyParallaxDirection) {
    Paragraph(ConveyParallaxDirection.Horizontal),
    Quote(ConveyParallaxDirection.Vertical),
}

@Immutable
data class ConveyBodyLine(
    val text: String,
    val role: ConveyBodyRole = ConveyBodyRole.Paragraph,
)

/**
 * The one classification pass, and the pure weight-delta math it spends on the fluid weight. Kept free of any Composable/UI dependency for the delta functions so
 * they are directly unit-testable, the same discipline [ConveyDesignSolver] follows;
 * [classifyWord] itself calls into [ConveyVerbLexicon]/[ConveyNounLexicon], which parse their
 * compiled-in data the first time they are used (see [ConveyLexicons.warmUp] to do that ahead of
 * time) and strip a word's edge punctuation before looking it up.
 */
object ConveyBodyClassifier {

    const val BASE_WEIGHT = 400f

    @Immutable
    data class WordClassification(val word: String, val idle: ConveyLife, val weight: Float)

    /**
     * Heavy: classes describing forceful, physical, or competitive action. Light: classes
     * describing mental/perceptual states or possession with no physical force behind it.
     * Everything else (Change, Communication, Consumption, Creation, Emotion, Social, Weather,
     * StateMetaphor, Unclassified) stays at [BASE_WEIGHT] — a deliberate, documented judgment
     * call in three buckets rather than 22 individually tuned deltas, in the same spirit as
     * [ConveyDesignSolver.inkScore]'s own ratio-tool framing.
     */
    fun verbWeightDelta(verbClass: ConveyVerbClass): Float = when (verbClass) {
        ConveyVerbClass.Competition,
        ConveyVerbClass.MannerAgent,
        ConveyVerbClass.Contact,
        ConveyVerbClass.Punctual,
        ConveyVerbClass.Body,
        ConveyVerbClass.SubtleBody,
        ConveyVerbClass.Motion,
        -> HEAVY_DELTA

        ConveyVerbClass.Cognition,
        ConveyVerbClass.Perception,
        ConveyVerbClass.Possession,
        ConveyVerbClass.Stative,
        ConveyVerbClass.PurePath,
        ConveyVerbClass.Scalar,
        -> LIGHT_DELTA

        else -> 0f
    }

    /** An animate noun reads slightly heavier than an inanimate one; a mass noun slightly lighter than a count noun. Additive, so both can apply. */
    fun nounWeightDelta(animacy: ConveyNounAnimacy, countability: ConveyNounCountability): Float {
        var delta = 0f
        if (animacy == ConveyNounAnimacy.Animate) delta += NOUN_ANIMATE_DELTA
        if (countability == ConveyNounCountability.Mass) delta += NOUN_MASS_DELTA
        return delta
    }

    /**
     * Classifies one word against [context] (its whole containing line, the same
     * disambiguating-context convention [ConveyVerbLexicon.classify]/[ConveyNounLexicon.classify]
     * already use). A word that resolves as a verb drives both outputs from [ConveyVerbClass];
     * failing that, a word that resolves as a noun drives weight alone from
     * [compose.conveyance.ConveyNounProperties] (nouns carry no motion mapping); anything neither
     * lexicon can place renders still, at [BASE_WEIGHT].
     */
    fun classifyWord(word: String, context: String): WordClassification {
        val verbClass = ConveyVerbLexicon.classify(word, context)
        if (verbClass != ConveyVerbClass.Unclassified) {
            return WordClassification(word, verbClass.toConveyLife(), BASE_WEIGHT + verbWeightDelta(verbClass))
        }

        val nounProps = ConveyNounLexicon.classify(word, context)
        if (nounProps != null) {
            return WordClassification(word, ConveyLife.None, BASE_WEIGHT + nounWeightDelta(nounProps.animacy, nounProps.countability))
        }

        return WordClassification(word, ConveyLife.None, BASE_WEIGHT)
    }

    private const val HEAVY_DELTA = 150f
    private const val LIGHT_DELTA = -100f
    private const val NOUN_ANIMATE_DELTA = 50f
    private const val NOUN_MASS_DELTA = -50f
}

/**
 * Decides whether the scroll-linked entrance runs, as a pure function so the rule is testable.
 * It needs motion to be allowed, a container that scrolls on its own (a bounded height), and
 * content that overflows it: with nothing to scroll, a line low in the viewport would otherwise
 * stay faded for good.
 */
internal fun conveyBodyEntranceActive(policy: ConveyMotionPolicy, boundedHeight: Boolean, maxScrollPx: Int): Boolean =
    policy.allowsMotion && boundedHeight && maxScrollPx > 0

/**
 * Line pitch of body prose as a multiple of its size: the type scale's own Body step
 * ([compose.conveyance.tokens.ConveyExpressiveType.bodyLarge], 16sp on a 24sp line).
 */
private const val BODY_LINE_HEIGHT = 1.5f

/**
 * Renders a Body block: [ConveyBodyLine]s, each classified word by word and wrapped like prose,
 * on a line pitch of 1.5 times [baseSizeSp] (the type scale's Body leading).
 *
 * @param maxMotion the most motion the block may make; the effective policy is the calmer of this
 *   and [motion]. [ConveyMotionPolicy.Economy] by default, see the block's own documentation.
 * @param motion the policy the surroundings ask for; null reads [rememberConveyMotionPolicy].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConveyBody(
    lines: List<ConveyBodyLine>,
    modifier: Modifier = Modifier,
    color: Color = LocalConveyStyle.current.palette.onSurface,
    baseSizeSp: Float = 16f,
    parallaxDistance: Dp = 48.dp,
    entranceZoneFraction: Float = ConveyScrollParallax.DEFAULT_ENTRANCE_ZONE_FRACTION,
    maxMotion: ConveyMotionPolicy = ConveyMotionPolicy.Economy,
    motion: ConveyMotionPolicy? = null,
) {
    val ready by produceState(ConveyLexicons.isLoaded) {
        ConveyLexicons.warmUp()
        value = true
    }
    val policy = (motion ?: rememberConveyMotionPolicy()).atMost(maxMotion)
    val scrollState = rememberScrollState()
    val viewport = rememberConveyParallaxViewport()
    val distancePx = with(LocalDensity.current) { parallaxDistance.toPx() }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val bounded = constraints.hasBoundedHeight
        val entrance = conveyBodyEntranceActive(policy, bounded, scrollState.maxValue)
        val column = if (bounded) {
            Modifier.fillMaxWidth().conveyParallaxViewport(viewport).verticalScroll(scrollState)
        } else {
            Modifier.fillMaxWidth()
        }
        Column(modifier = column, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (line in lines) {
                ConveyBodyLineRow(
                    line = line,
                    ready = ready,
                    color = color,
                    baseSizeSp = baseSizeSp,
                    policy = policy,
                    parallax = Modifier.conveyScrollParallax(
                        direction = line.role.parallaxDirection,
                        viewport = viewport,
                        distancePx = distancePx,
                        entranceZoneFraction = entranceZoneFraction,
                        enabled = entrance,
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConveyBodyLineRow(
    line: ConveyBodyLine,
    ready: Boolean,
    color: Color,
    baseSizeSp: Float,
    policy: ConveyMotionPolicy,
    parallax: Modifier,
) {
    // Every word carries the same line box, so the FlowRow's rows are pitched like a paragraph's
    // lines and the plain-text fallback wraps at the same pitch. Without it a row was only as tall
    // as the font's own ascent and descent, which in Azrienoch leaves about one pixel between one
    // line's descenders and the next line's ascenders.
    val plain = TextStyle(
        color = color,
        fontSize = baseSizeSp.sp,
        lineHeight = (baseSizeSp * BODY_LINE_HEIGHT).sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    if (!ready) {
        Text(text = line.text, style = plain, modifier = Modifier.fillMaxWidth())
        return
    }

    val words = remember(line.text) { line.text.split(Regex("\\s+")).filter { it.isNotEmpty() } }
    val classifications = remember(line.text, words) { words.map { ConveyBodyClassifier.classifyWord(it, line.text) } }

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .then(parallax)
            .clearAndSetSemantics { this.text = AnnotatedString(line.text) },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (classification in classifications) {
            val style = plain.copy(fontFamily = conveyTypeFontFamily(ConveyTypeVariation(weight = classification.weight)))
            ConveyKineticText(text = classification.word, idle = classification.idle, style = style, motion = policy)
        }
    }
}
