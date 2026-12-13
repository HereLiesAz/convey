package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyStyle
import compose.conveyance.LocalConveyGrammar
import compose.conveyance.LocalConveyStyle

/** What a [ConveyBadge] is showing, named: a dot is a count without a number. */
internal enum class ConveyBadgeKind { None, Dot, Count, Overflow }

/** The kind for [count]: null is a dot, zero or less is none, above [maxCount] is overflow. */
internal fun badgeKind(count: Int?, maxCount: Int): ConveyBadgeKind = when {
    count == null -> ConveyBadgeKind.Dot
    count <= 0 -> ConveyBadgeKind.None
    count > maxCount -> ConveyBadgeKind.Overflow
    else -> ConveyBadgeKind.Count
}

/** The number drawn in the badge: `"3"`, `"99+"`, or null for a dot or nothing. */
internal fun badgeText(count: Int?, maxCount: Int): String? = when (badgeKind(count, maxCount)) {
    ConveyBadgeKind.Count -> count.toString()
    ConveyBadgeKind.Overflow -> "$maxCount+"
    ConveyBadgeKind.Dot, ConveyBadgeKind.None -> null
}

/**
 * What a screen reader hears for the badge, or null for nothing. [ConveyLabels.rest] is a noun
 * phrase: `"3 unread"` for a count (the real count, even past the cap, so `"120 unread"`), and
 * just `"unread"` for a dot. No label means the badge stays silent, as it always was.
 */
internal fun badgeDescription(count: Int?, maxCount: Int, labels: ConveyLabels): String? {
    val noun = labels.rest ?: return null
    return when (badgeKind(count, maxCount)) {
        ConveyBadgeKind.None -> null
        ConveyBadgeKind.Dot -> noun
        ConveyBadgeKind.Count, ConveyBadgeKind.Overflow -> "$count $noun"
    }
}

/**
 * A small status indicator anchored to [anchor]'s top-end corner: a bare dot when [count] is
 * null, a count pill otherwise. Appearing/disappearing scales in and out (the "morph" meaning);
 * a genuine count change gets a brief confirm bounce, so a new notification reads as an event,
 * not a silent number swap. Going between a dot and a count grows or shrinks the badge (morph);
 * a count past [maxCount] reads `"99+"`, so it never grows wider than the corner it sits in.
 *
 * ```kotlin
 * ConveyBadge(
 *     count = unreadCount,
 *     labels = ConveyLabels(rest = "unread"), // announced as "3 unread"
 * ) {
 *     Icon(Icons.Default.Notifications, contentDescription = null)
 * }
 * ```
 *
 * With [labels] set the badge is a polite live region, so a change is announced. Without it the
 * badge publishes nothing, as before. [state] is rendered by the engine on the badge itself, never
 * on the anchor: [ConveyState.Yielding] compresses it while a count syncs, [ConveyState.Refused]
 * shakes it, [ConveyState.Settled] overshoots once.
 *
 * @param count Null shows a bare dot (present/absent only). Zero or less hides the badge
 *   entirely. A positive count renders as text, capped at [maxCount] (shown as `"$maxCount+"`).
 * @param color Badge fill; defaults to the style palette's `error`. A badge is an alert, so it does not follow the style's tone.
 * @param contentColor Count text color; defaults to the palette's `onError`.
 * @param anchor The element this badge is attached to.
 * @param state The state to render on the badge. See above.
 * @param labels `rest` is the noun the badge announces (see [badgeDescription]).
 * @param style The style levers. The badge takes `style.shape.control`; the default Pill is the
 *   circle it always was. Speed and reduced motion arrive through [grammar].
 * @param anchorCorner Which corner of [anchor] the badge sits on; top end by default.
 */
@Composable
fun ConveyBadge(
    modifier: Modifier = Modifier,
    count: Int? = null,
    color: Color = LocalConveyStyle.current.palette.error,
    contentColor: Color = LocalConveyStyle.current.palette.onError,
    maxCount: Int = 99,
    grammar: ConveyGrammar = LocalConveyGrammar.current,
    state: ConveyState = ConveyState.Rest,
    labels: ConveyLabels = ConveyLabels(),
    style: ConveyStyle = LocalConveyStyle.current,
    anchorCorner: Alignment = Alignment.TopEnd,
    anchor: @Composable () -> Unit,
) {
    val kind = badgeKind(count, maxCount)
    val visible = count == null || count > 0
    val scale = remember { Animatable(if (visible) 1f else 0f) }
    val shape = style.shape.control

    LaunchedEffect(visible) {
        scale.animateTo(if (visible) 1f else 0f, grammar["morph"])
    }
    LaunchedEffect(count) {
        if (visible && count != null) {
            scale.animateTo(1.25f, grammar["confirm"])
            scale.animateTo(1f, grammar["confirm"])
        }
    }

    val isDot = kind == ConveyBadgeKind.Dot
    val minSide by animateFloatAsState(
        targetValue = if (isDot) 8f else 16f,
        animationSpec = grammar["morph"],
        label = "ConveyBadge.size",
    )
    val sidePadding by animateFloatAsState(
        targetValue = if (isDot) 0f else 4f,
        animationSpec = grammar["morph"],
        label = "ConveyBadge.padding",
    )
    val description = badgeDescription(count, maxCount, labels)

    Box(modifier = modifier) {
        anchor()

        Box(
            modifier = Modifier
                .align(anchorCorner)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .conveyStateMotion(state = state, yieldFill = Color.Transparent, grammar = grammar)
                .then(
                    if (description != null) {
                        Modifier.semantics {
                            contentDescription = description
                            liveRegion = LiveRegionMode.Polite
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (scale.value > 0.01f) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = minSide.dp, minHeight = minSide.dp)
                        .clip(shape)
                        .background(color)
                        .padding(horizontal = sidePadding.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val text = badgeText(count, maxCount)
                    if (text != null) {
                        Text(
                            text = text,
                            color = contentColor,
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                        )
                    }
                }
            }
        }
    }
}
