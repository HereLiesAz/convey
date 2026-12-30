package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import compose.conveyance.ConveyGrammar
import com.hereliesaz.conveyance.Verb
import kotlin.math.ceil

/*
 * Small pieces shared by ConveyFuse, ConveyShoal, ConveySummons and ConveyTether, the four
 * mechanisms first built in convey-web and ported here. Internal: none of them is vocabulary.
 */

/**
 * The perimeter of [outline] as one closed path that starts at the top edge's leading end (just
 * after the top-left corner) and runs clockwise, so a segment `[0, f]` of it is the first `f` of a
 * walk around the element from its top-left. A generic outline keeps its own path and start.
 */
internal fun conveyPerimeterPath(outline: Outline): Path = when (outline) {
    is Outline.Rectangle -> Path().apply {
        val r = outline.rect
        moveTo(r.left, r.top)
        lineTo(r.right, r.top)
        lineTo(r.right, r.bottom)
        lineTo(r.left, r.bottom)
        close()
    }
    is Outline.Rounded -> Path().apply {
        val rr = outline.roundRect
        val l = rr.left
        val t = rr.top
        val ri = rr.right
        val b = rr.bottom
        moveTo(l + rr.topLeftCornerRadius.x, t)
        lineTo(ri - rr.topRightCornerRadius.x, t)
        corner(Rect(ri - 2 * rr.topRightCornerRadius.x, t, ri, t + 2 * rr.topRightCornerRadius.y), -90f)
        lineTo(ri, b - rr.bottomRightCornerRadius.y)
        corner(Rect(ri - 2 * rr.bottomRightCornerRadius.x, b - 2 * rr.bottomRightCornerRadius.y, ri, b), 0f)
        lineTo(l + rr.bottomLeftCornerRadius.x, b)
        corner(Rect(l, b - 2 * rr.bottomLeftCornerRadius.y, l + 2 * rr.bottomLeftCornerRadius.x, b), 90f)
        lineTo(l, t + rr.topLeftCornerRadius.y)
        corner(Rect(l, t, l + 2 * rr.topLeftCornerRadius.x, t + 2 * rr.topLeftCornerRadius.y), 180f)
        close()
    }
    is Outline.Generic -> outline.path
}

private fun Path.corner(oval: Rect, startDegrees: Float) {
    if (oval.width > 0f && oval.height > 0f) arcTo(oval, startDegrees, 90f, forceMoveTo = false)
}

/**
 * The part `[from, to]` (fractions of its length, clamped) of [perimeter], or null when empty.
 * [closed] measures the path as closed (an outline); false measures an open line as drawn.
 */
internal fun conveyPerimeterSegment(perimeter: Path, from: Float, to: Float, closed: Boolean = true): Path? {
    val a = from.coerceIn(0f, 1f)
    val b = to.coerceIn(0f, 1f)
    if (b <= a) return null
    val measure = PathMeasure()
    measure.setPath(perimeter, forceClosed = closed)
    val length = measure.length
    if (length <= 0f) return null
    val out = Path()
    measure.getSegment(a * length, b * length, out, startWithMoveTo = true)
    return out
}

/**
 * The Refuse shake as a horizontal offset in px at [t], the fraction (0 to 1) of the shake that has
 * passed: the same keyframes and easing as `playRefuseShake(grammar, amplitudePx)`, for an element
 * that composes its shake with other movement. One signature means refusal, wherever it is played.
 */
internal fun conveyRefuseShakeOffset(t: Float, amplitudePx: Float): Float {
    val p = t.coerceIn(0f, 1f) * 100f
    var from = 0f
    var start = 0f
    for ((target, percent) in refuseShakeSteps(amplitudePx)) {
        val end = start + percent
        if (p <= end) return from + (target - from) * FastOutSlowInEasing.transform((p - start) / percent)
        from = target
        start = end
    }
    return 0f
}

/**
 * Plays one Refuse shake on this progress (an `Animatable(0f)` read through [conveyRefuseShakeOffset]),
 * for as long as [grammar]'s `refuse` lasts. A snap `refuse` plays nothing.
 */
internal suspend fun Animatable<Float, AnimationVector1D>.playRefuseShake(grammar: ConveyGrammar) {
    snapTo(0f)
    val total = grammar.refuseMillis().toInt()
    if (total <= 0) return
    animateTo(1f, tween(total, easing = LinearEasing))
    snapTo(0f)
}

/** "1 second", "7 seconds": [millis] rounded up to whole seconds, never negative. */
internal fun conveySecondsText(millis: Long): String {
    val s = ceil(millis.coerceAtLeast(0L) / 1000.0).toLong()
    return "$s ${if (s == 1L) "second" else "seconds"}"
}

/** How a mechanism words an act's verb in its announcements: "Sending" / "sent" / "not sent". */
internal class ConveyVerbPhrase(val doing: String, val done: String, val undone: String)

/** The phrase for [verb], or a neutral one for none. The same table as convey-web's fuse. */
internal fun conveyVerbPhrase(verb: Verb?): ConveyVerbPhrase = when (verb) {
    Verb.Send -> ConveyVerbPhrase("Sending", "sent", "not sent")
    Verb.Destroy -> ConveyVerbPhrase("Deleting", "deleted", "not deleted")
    Verb.Create -> ConveyVerbPhrase("Creating", "created", "not created")
    Verb.Alter -> ConveyVerbPhrase("Changing", "changed", "not changed")
    Verb.Reveal -> ConveyVerbPhrase("Showing", "shown", "not shown")
    Verb.Enter -> ConveyVerbPhrase("Opening", "opened", "not opened")
    Verb.Return -> ConveyVerbPhrase("Returning", "returned", "not returned")
    Verb.Refuse -> ConveyVerbPhrase("Refusing", "refused", "not refused")
    Verb.Yield -> ConveyVerbPhrase("Working", "done", "cancelled")
    null -> ConveyVerbPhrase("Committing", "done", "cancelled")
}

/** [label] trimmed with its first letter upper-cased, or [fallback] when blank. */
internal fun conveySubject(label: String?, fallback: String): String {
    val l = label?.trim().orEmpty()
    return if (l.isEmpty()) fallback else l.replaceFirstChar { it.uppercaseChar() }
}

/** " message" for a label "Message", "" for none: what follows a gerund. */
internal fun conveyObjectText(label: String?): String {
    val l = label?.trim().orEmpty()
    return if (l.isEmpty()) "" else " ${l.lowercase()}"
}

/** Unused-size guard for drawing code: true when [size] has no area. */
internal fun Size.isEmptyArea(): Boolean = width <= 0f || height <= 0f
