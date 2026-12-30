package compose.conveyance.foundation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle
import compose.conveyance.rememberConveyMotionPolicy
import compose.conveyance.tokens.ConveySize

/**
 * Whether someone is around. Each value is a different *shape* of the one presence dot, so it never
 * depends on colour alone: round for [Online], bitten for [Away], a bar that breathes for [Busy],
 * hollow for [Offline].
 */
enum class ConveyPresence { Online, Away, Busy, Offline }

/** The default words a screen reader hears for a [ConveyPresence]: "online", "away", "busy", "offline". */
fun defaultConveyPresenceLabel(presence: ConveyPresence): String = when (presence) {
    ConveyPresence.Online -> "online"
    ConveyPresence.Away -> "away"
    ConveyPresence.Busy -> "busy"
    ConveyPresence.Offline -> "offline"
}

/**
 * The geometry of the presence dot, as fractions of its base diameter, so the dot can morph
 * between presences by animating four numbers.
 *
 * @property widthFraction Width relative to the base diameter.
 * @property heightFraction Height relative to the base diameter.
 * @property bite How much of a bite is taken out of the top end (0 none, 1 full).
 * @property hollow How hollow it is (0 filled, 1 an outline only).
 * @property breathes Whether it pulses while shown (busy).
 */
internal data class PresenceGeometry(
    val widthFraction: Float,
    val heightFraction: Float,
    val bite: Float,
    val hollow: Float,
    val breathes: Boolean,
)

internal fun presenceGeometry(presence: ConveyPresence): PresenceGeometry = when (presence) {
    ConveyPresence.Online -> PresenceGeometry(1f, 1f, 0f, 0f, false)
    ConveyPresence.Away -> PresenceGeometry(1f, 1f, 1f, 0f, false)
    ConveyPresence.Busy -> PresenceGeometry(1.3f, 0.45f, 0f, 0f, true)
    ConveyPresence.Offline -> PresenceGeometry(1f, 1f, 0f, 1f, false)
}

/** The presence dot's base diameter for an avatar of [avatarSize]: about a third, within 10 dp and 20 dp. */
internal fun presenceDotSize(avatarSize: Dp): Dp = (avatarSize * 0.31f).coerceIn(10.dp, 20.dp)

/** `"Ada Lovelace, online"`; just the presence or just the name when the other is absent; null for neither. */
internal fun avatarDescription(name: String?, presenceText: String?): String? =
    listOfNotNull(name?.takeIf { it.isNotBlank() }, presenceText).joinToString(", ").ifEmpty { null }

/**
 * A circular identity representation. Shows [content] if provided (typically an `Image`); falls
 * back to [name]'s initials otherwise — the same "one element, honest about what it has" spirit
 * as the rest of this library, rather than a broken-image icon when a picture hasn't loaded yet.
 *
 * ```kotlin
 * ConveyAvatar(name = "Ada Lovelace") // renders "AL"
 *
 * ConveyAvatar(name = "Ada Lovelace", presence = ConveyPresence.Busy) {
 *     AsyncImage(model = user.photoUrl, contentDescription = null, modifier = Modifier.fillMaxSize())
 * }
 * ```
 *
 * [presence] adds one dot at the bottom end that changes shape between values (morph), see
 * [ConveyPresence]. With a [presence] the avatar publishes `"name, presence"` as its content
 * description (an avatar with none publishes nothing, as before). [state] is rendered by the
 * engine on the avatar: [ConveyState.Selected] inverts it to the style's tone, [ConveyState.Yielding]
 * compresses it, [ConveyState.Refused] shakes it. The avatar is not itself pressable.
 *
 * @param size Diameter. Defaults to [compose.conveyance.tokens.ConveySize.Component.IconXLarge].
 * @param backgroundColor Fill shown behind [content], and behind the initials fallback. Defaults to
 *   the style palette's `secondaryContainer`; left at that it follows the tone when the tone is a hue or when [state] is [ConveyState.Selected].
 * @param contentColor Color of the initials fallback text. Defaults to the palette's `onSecondaryContainer`.
 * @param name Used for the initials fallback (up to two initials) when [content] is null.
 * @param content Custom content, typically an image. When null, falls back to [name]'s initials.
 * @param presence The presence dot to show, or null for none.
 * @param state The state to render. See above.
 * @param labels Reserved for the state's reason; a blocked, refused, yielding or settled word is
 *   appended to the description.
 * @param style The style levers. The avatar takes `style.shape.control` (the default Pill is the
 *   circle it always was) and the presence dot takes the tone's accent for online and away.
 * @param grammar Motion vocabulary: the dot morphs with `morph`, breathes with `yield`.
 * @param presenceRing The colour of the cut-out ring around the dot; match the surface behind the
 *   avatar. Defaults to the palette's `surface`.
 * @param presenceLabel Words for each [ConveyPresence], for the description.
 */
@Composable
fun ConveyAvatar(
    name: String? = null,
    modifier: Modifier = Modifier,
    size: Dp = ConveySize.Component.IconXLarge,
    backgroundColor: Color = LocalConveyStyle.current.palette.secondaryContainer,
    contentColor: Color = LocalConveyStyle.current.palette.onSecondaryContainer,
    presence: ConveyPresence? = null,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    presenceRing: Color = LocalConveyStyle.current.palette.surface,
    presenceLabel: (ConveyPresence) -> String = ::defaultConveyPresenceLabel,
    content: @Composable (BoxScope.() -> Unit)? = null,
) {
    val palette = style.palette
    val shape = style.shape.control
    val selected = state == ConveyState.Selected
    val fill = resolveToneColor(backgroundColor, palette.secondaryContainer, style, forceTone = selected) { it.accent }
    val ink = resolveToneColor(contentColor, palette.onSecondaryContainer, style, forceTone = selected) { it.onAccent }
    val morph = grammar["morph"]

    val animatedFill by animateColorAsState(fill, morph.toColorSpec(), label = "ConveyAvatar.fill")
    val animatedInk by animateColorAsState(ink, morph.toColorSpec(), label = "ConveyAvatar.ink")

    val description = avatarDescription(
        name = name,
        presenceText = presence?.let(presenceLabel),
    )?.let { describeEvolvedState(it, state, labels) }

    Box(
        modifier = modifier
            .size(size)
            .conveyStateMotion(state = state, yieldFill = Color.Transparent, grammar = grammar)
            .then(
                if (description != null && presence != null) {
                    Modifier.semantics {
                        role = Role.Image
                        contentDescription = description
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(animatedFill),
            contentAlignment = Alignment.Center,
        ) {
            if (content != null) {
                content()
            } else if (name != null) {
                Text(
                    text = initialsOf(name),
                    color = animatedInk,
                    style = TextStyle(fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Medium),
                )
            }
        }

        if (presence != null) {
            PresenceDot(
                presence = presence,
                baseSize = presenceDotSize(size),
                ring = presenceRing,
                accent = style.tone.accent,
                grammar = grammar,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = presenceDotSize(size) * 0.25f + 4.dp, y = presenceDotSize(size) * 0.1f + 4.dp),
            )
        }
    }
}

@Composable
private fun PresenceDot(
    presence: ConveyPresence,
    baseSize: Dp,
    ring: Color,
    accent: Color,
    grammar: ConveyGrammar,
    modifier: Modifier = Modifier,
) {
    val palette = LocalConveyStyle.current.palette
    val morph = grammar["morph"]
    val geometry = presenceGeometry(presence)
    val width by animateFloatAsState(geometry.widthFraction, morph, label = "ConveyAvatar.dotWidth")
    val height by animateFloatAsState(geometry.heightFraction, morph, label = "ConveyAvatar.dotHeight")
    val bite by animateFloatAsState(geometry.bite, morph, label = "ConveyAvatar.dotBite")
    val hollow by animateFloatAsState(geometry.hollow, morph, label = "ConveyAvatar.dotHollow")
    val color by animateColorAsState(
        targetValue = when (presence) {
            ConveyPresence.Busy -> palette.error
            ConveyPresence.Offline -> palette.outline
            else -> accent
        },
        animationSpec = morph.toColorSpec(),
        label = "ConveyAvatar.dotColor",
    )

    val pulse = remember { Animatable(1f) }
    val passes = yieldLoopPasses(rememberConveyMotionPolicy().atMost(grammar.yieldMaxMotion()))
    LaunchedEffect(geometry.breathes, grammar, passes) {
        val spec = grammar["yield"]
        var played = 0
        // Without end under Full, once under Economy, not at all under Rest or a snap.
        while (geometry.breathes && (passes == null || played < passes)) {
            pulse.animateTo(0.45f, spec)
            pulse.animateTo(1f, spec)
            played++
        }
        pulse.snapTo(1f)
    }

    // The dot is drawn in a box of the widest shape (the bar) plus its ring, centred on the corner.
    val ringWidth = 4.dp
    Canvas(modifier = modifier.size(baseSize * 1.3f + ringWidth * 2, baseSize + ringWidth * 2)) {
        val d = baseSize.toPx()
        val w = d * width
        val h = d * height
        val rw = ringWidth.toPx()
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
        val corner = CornerRadius(minOf(w, h) / 2f)

        // The ring that cuts the dot out of the avatar.
        drawRoundRect(
            color = ring,
            topLeft = Offset(topLeft.x - rw, topLeft.y - rw),
            size = Size(w + 2 * rw, h + 2 * rw),
            cornerRadius = CornerRadius(minOf(w, h) / 2f + rw),
        )
        val dotColor = color.copy(alpha = color.alpha * pulse.value)
        if (hollow < 1f) {
            drawRoundRect(
                color = dotColor.copy(alpha = dotColor.alpha * (1f - hollow)),
                topLeft = topLeft,
                size = Size(w, h),
                cornerRadius = corner,
            )
        }
        if (hollow > 0f) {
            val s = 3.dp.toPx()
            drawRoundRect(
                color = dotColor.copy(alpha = dotColor.alpha * hollow),
                topLeft = Offset(topLeft.x + s / 2f, topLeft.y + s / 2f),
                size = Size(w - s, h - s),
                cornerRadius = CornerRadius(minOf(w, h) / 2f - s / 2f),
                style = Stroke(width = s),
            )
        }
        if (bite > 0f) {
            // The bite: a ring-coloured disc overlapping the top end of the dot.
            val r = d / 2f
            drawCircle(
                color = ring,
                radius = r * 0.78f,
                center = Offset(center.x + r * 0.62f * bite, center.y - r * 0.5f * bite),
            )
        }
    }
}

private fun initialsOf(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")

private fun AnimationSpec<Float>.toColorSpec(): AnimationSpec<Color> = when (this) {
    is SpringSpec<Float> -> spring(dampingRatio = dampingRatio, stiffness = stiffness)
    is TweenSpec<Float> -> tween(durationMillis = durationMillis, easing = easing)
    is SnapSpec<Float> -> snap()
    else -> spring()
}
