package compose.conveyance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** The values the simulation hands the draw phase each frame. Fields are snapshot state, so only drawing re-runs. */
@Stable
private class SvoFrame {
    val subjectX: MutableFloatState = mutableFloatStateOf(0f)
    val subjectY: MutableFloatState = mutableFloatStateOf(0f)
    val squash: MutableFloatState = mutableFloatStateOf(0f)
    val bob: MutableFloatState = mutableFloatStateOf(0f)
    val tilt: MutableFloatState = mutableFloatStateOf(0f)

    fun publish(sim: ConveySvoSimulation) {
        subjectX.floatValue = sim.subjectOffset.x
        subjectY.floatValue = sim.subjectOffset.y
        squash.floatValue = sim.squash
        bob.floatValue = sim.bob
        tilt.floatValue = sim.tiltDegrees
    }
}

/** A word's laid-out box in dp, relative to the sentence block. */
private data class WordBox(val left: Float, val top: Float, val width: Float, val height: Float)

/**
 * The top-level orchestrating composable synthesizing every real piece built for
 * `docs/Procedural Animation of Subject-Verb-Object Typography.md`: [parseSvo] picks the subject,
 * verb and object out of the sentence, [ConveyNounLexicon] classifies the subject and object's
 * animacy and countability, [ConveyVerbLexicon]/[ConveyVerbClass.toEventTimeline] classify the
 * verb onto a physical event timeline, and [ConveySvoSimulation] (built on
 * [compose.conveyance.foundation.ConveyForceDynamics]'s pure-Kotlin primitives) drives the
 * subject word toward the object word accordingly. Position, squash and gait are snapshot state
 * read in the draw phase, so a frame re-draws the three words and recomposes nothing.
 *
 * **The whole sentence is always on screen**, laid out and wrapped as ordinary text. Only the
 * three chosen words move, and the event ends with the subject back in its place, so the sentence
 * you were reading is the sentence you are left with. Words other than the chosen three are
 * plain; the verb carries its own idle motion.
 *
 * - A verb whose [ConveyVerbEventTimeline.approaches] is true sends the subject toward the object
 *   along the straight line between their centres, at a speed in dp per second that does not
 *   depend on the display's refresh rate or density.
 * - [ConveyVerbEventTimeline.contactAtEnd] stops the subject when the two words touch and gives
 *   the object a spring impulse, read back as a squash/stretch scale. Real variable-font axis
 *   interpolation (the report's §"Variable Fonts and Parametric Axes") is not reliably available
 *   on every target, so this is a scale transform, everywhere.
 * - A no-contact verb ("run", "walk") stops just short of the object and never squashes it.
 * - An [ConveyNounAnimacy.Animate] subject also bobs and tilts with [compose.conveyance.foundation.ConveyGaitOscillator]
 *   while it travels, standing in for true multi-bone IK (see [compose.conveyance.foundation.ConveySpringMassBody]
 *   and the SVO doc's "Implementation status" for why real IK solving is out of scope).
 * - A [ConveyNounCountability.Mass] object keeps wobbling after contact (the spring's own natural
 *   decay) rather than settling at once — the "soft-body wobble" a count-noun object doesn't get.
 *
 * Word-as-image morphing (diffusion-guided glyph warping) is explicitly **not** attempted — see
 * the SVO doc's "Implementation status" for why.
 *
 * **When nothing moves.** A sentence [parseSvo] can't confidently split falls back to
 * [ConveyKineticSentence]. A verb with no spatial component (a cognition or state verb) leaves
 * every word in place. Under [ConveyMotionPolicy.Rest] nothing moves at all. The frame loop stops
 * the moment the event has settled, so a finished scene asks for no further frames.
 *
 * The sentence is announced once, whole. Until [ConveyLexicons] has loaded (see
 * [ConveyLexicons.warmUp]) it shows as plain text.
 *
 * @param sceneWidth The widest the sentence block may be before it wraps onto another line.
 * @param sceneHeight The least height the block reserves, so a short sentence and a long one
 *   leave the same room.
 * @param motion The policy this scene obeys; null reads [rememberConveyMotionPolicy].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConveySvoScene(
    sentence: String,
    style: TextStyle = TextStyle.Default,
    sceneWidth: Dp = 320.dp,
    sceneHeight: Dp = 96.dp,
    modifier: Modifier = Modifier,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    wordSpacing: Dp = 6.dp,
    motion: ConveyMotionPolicy? = null,
) {
    val ready by produceState(ConveyLexicons.isLoaded) {
        ConveyLexicons.warmUp()
        value = true
    }
    if (!ready) {
        Text(text = sentence, style = style, modifier = modifier.widthIn(max = sceneWidth))
        return
    }

    val parse = remember(sentence) { parseSvo(sentence) }
    if (parse == null) {
        ConveyKineticSentence(text = sentence, grammar = grammar, style = style, modifier = modifier, motion = motion)
        return
    }

    val policy = motion ?: rememberConveyMotionPolicy()
    val parts = parse.parts
    val subjectProps = remember(parse) { ConveyNounLexicon.classify(parts.subject, sentence) }
    val objectProps = remember(parse) { ConveyNounLexicon.classify(parts.obj, sentence) }
    val verbClass = remember(parse) { ConveyVerbLexicon.classify(parts.verb, sentence) }
    val timeline = remember(verbClass) { verbClass.toEventTimeline() }
    val subjectAnimate = subjectProps?.animacy == ConveyNounAnimacy.Animate
    val objectIsMass = objectProps?.countability == ConveyNounCountability.Mass

    val pxPerDp = LocalDensity.current.density
    var subjectBox by remember(parse) { mutableStateOf<WordBox?>(null) }
    var objectBox by remember(parse) { mutableStateOf<WordBox?>(null) }
    val frame = remember(parse) { SvoFrame() }

    val geometry = run {
        val s = subjectBox
        val o = objectBox
        if (s == null || o == null) null else ConveySvoGeometry.of(
            s.left, s.top, s.width, s.height, o.left, o.top, o.width, o.height,
        )
    }

    LaunchedEffect(geometry, timeline, subjectAnimate, objectIsMass, policy) {
        if (geometry == null || !timeline.approaches || policy == ConveyMotionPolicy.Rest) return@LaunchedEffect
        val sim = ConveySvoSimulation(
            timeline, geometry.objectOffset, geometry.contactRadius, subjectAnimate, objectIsMass,
        )
        var last = -1L
        while (!sim.isSettled) {
            val now = withFrameNanos { it }
            if (last >= 0L) sim.advance((now - last) / 1_000_000_000f)
            last = now
            frame.publish(sim)
        }
        frame.publish(sim)
    }

    fun record(box: LayoutCoordinates, set: (WordBox) -> Unit, previous: WordBox?) {
        val position = box.positionInParent()
        val next = WordBox(
            left = roundHalf(position.x / pxPerDp),
            top = roundHalf(position.y / pxPerDp),
            width = roundHalf(box.size.width / pxPerDp),
            height = roundHalf(box.size.height / pxPerDp),
        )
        if (next != previous) set(next)
    }

    FlowRow(
        modifier = modifier
            .widthIn(max = sceneWidth)
            .heightIn(min = sceneHeight)
            .clearAndSetSemantics { this.text = AnnotatedString(sentence) },
        horizontalArrangement = Arrangement.spacedBy(wordSpacing),
    ) {
        parse.tokens.forEachIndexed { index, token ->
            when (index) {
                parse.subjectIndex -> Text(
                    text = token,
                    style = style,
                    modifier = Modifier
                        .zIndex(1f)
                        .onGloballyPositioned { record(it, { b -> subjectBox = b }, subjectBox) }
                        .graphicsLayer {
                            translationX = frame.subjectX.floatValue * pxPerDp
                            translationY = (frame.subjectY.floatValue - if (subjectAnimate) frame.bob.floatValue else 0f) * pxPerDp
                            rotationZ = if (subjectAnimate) frame.tilt.floatValue else 0f
                        },
                )
                parse.objectIndex -> Text(
                    text = token,
                    style = style,
                    modifier = Modifier
                        .onGloballyPositioned { record(it, { b -> objectBox = b }, objectBox) }
                        .graphicsLayer {
                            val squash = frame.squash.floatValue
                            scaleX = (1f + squash * SQUASH_X).coerceIn(0.6f, 1.6f)
                            scaleY = (1f - squash * SQUASH_Y).coerceIn(0.4f, 1.6f)
                        },
                )
                parse.verbIndex -> ConveyKineticText(
                    text = token,
                    idle = verbClass.toConveyLife(),
                    grammar = grammar,
                    style = style,
                    motion = policy,
                )
                else -> Text(text = token, style = style)
            }
        }
    }
}

private const val SQUASH_X = 0.35f
private const val SQUASH_Y = 0.5f

/** Rounds to the nearest half so sub-pixel layout noise never re-triggers the simulation. */
private fun roundHalf(value: Float): Float = (value * 2f).roundToInt() / 2f
