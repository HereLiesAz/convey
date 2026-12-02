package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyTellTest {

    private fun assertNear(expected: Float, actual: Float, message: String = "") =
        assertTrue(kotlin.math.abs(expected - actual) < 1e-4f, "$message expected $expected but was $actual")

    @Test
    fun eachUseShortensTheTellByTheDecayRate() {
        assertNear(1f, tellDecay(0))
        assertNear(0.75f, tellDecay(1))
        assertNear(0.5625f, tellDecay(2))
    }

    @Test
    fun theTellNeverPlaysAgainAfterTheThirdUse() {
        assertEquals(0f, tellDecay(3))
        assertEquals(0f, tellDecay(40))
    }

    @Test
    fun silenceAfterAndRateAreLevers() {
        assertEquals(0f, tellDecay(1, rate = 0.5f, silenceAfter = 1))
        assertNear(0.25f, tellDecay(2, rate = 0.5f, silenceAfter = 5))
        assertEquals(0f, tellDecay(0, silenceAfter = 0), "0 means never")
    }

    @Test
    fun aNegativeCountIsTreatedAsUnpracticed() {
        assertNear(1f, tellDecay(-3))
    }

    @Test
    fun anOutOfRangeRateIsRejected() {
        assertFailsWith<IllegalArgumentException> { tellDecay(0, rate = 0f) }
        assertFailsWith<IllegalArgumentException> { tellDecay(0, rate = 1.5f) }
    }

    @Test
    fun theTellPlaysOnlyWhenTheActIsAcceptedAndNotYetPractised() {
        listOf(ConveyState.Rest, ConveyState.Focused, ConveyState.Selected).forEach {
            assertTrue(tellShouldTeach(it, count = 0, silenceAfter = 3, snapped = false), "$it")
        }
        listOf(
            ConveyState.Pressed, ConveyState.Blocked, ConveyState.Yielding,
            ConveyState.Settled, ConveyState.Refused, ConveyState.Residue,
        ).forEach {
            assertFalse(tellShouldTeach(it, count = 0, silenceAfter = 3, snapped = false), "$it")
        }
    }

    @Test
    fun practiceAndReducedMotionSilenceIt() {
        assertTrue(tellShouldTeach(ConveyState.Rest, count = 2, silenceAfter = 3, snapped = false))
        assertFalse(tellShouldTeach(ConveyState.Rest, count = 3, silenceAfter = 3, snapped = false))
        assertFalse(tellShouldTeach(ConveyState.Rest, count = 0, silenceAfter = 0, snapped = false))
        assertFalse(tellShouldTeach(ConveyState.Rest, count = 0, silenceAfter = 3, snapped = true))
    }

    @Test
    fun theFrameStartsInvisibleAndEndsInvisible() {
        val start = tellFrame(0f)
        assertEquals(0f, start.dotAlpha)
        assertNear(0.6f, start.dotScale)
        assertEquals(0f, start.nudge)
        val end = tellFrame(1f)
        assertNear(0f, end.dotAlpha)
        assertNear(0f, end.nudge)
        assertNear(1.1f, end.dotAdvance)
    }

    @Test
    fun theFingerLandsThenDragsThenFades() {
        val landed = tellFrame(0.15f)
        assertNear(1f, landed.dotAlpha)
        assertNear(1f, landed.dotScale)
        assertNear(0f, landed.dotAdvance)
        val peak = tellFrame(0.70f)
        assertNear(1f, peak.dotAdvance)
        assertNear(1f, peak.nudge)
        assertNear(1f, peak.dotAlpha)
        val mid = tellFrame(0.425f)
        assertNear(0.5f, mid.dotAdvance)
        assertNear(0.5f, mid.nudge)
    }

    @Test
    fun theAdvanceNeverGoesBackwards() {
        var last = -1f
        for (i in 0..100) {
            val advance = tellFrame(i / 100f).dotAdvance
            assertTrue(advance >= last - 1e-6f, "advance went back at step $i")
            last = advance
        }
    }

    @Test
    fun progressOutsideZeroToOneIsClamped() {
        assertEquals(tellFrame(0f), tellFrame(-2f))
        assertEquals(tellFrame(1f), tellFrame(9f))
    }

    @Test
    fun endAndStartFlipInRightToLeftLayouts() {
        assertEquals(1f to 0f, tellDirection(ConveyTellGesture.SwipeEnd, rtl = false))
        assertEquals(-1f to 0f, tellDirection(ConveyTellGesture.SwipeEnd, rtl = true))
        assertEquals(-1f to 0f, tellDirection(ConveyTellGesture.SwipeStart, rtl = false))
        assertEquals(1f to 0f, tellDirection(ConveyTellGesture.SwipeStart, rtl = true))
    }

    @Test
    fun verticalGesturesIgnoreLayoutDirection() {
        assertEquals(0f to 1f, tellDirection(ConveyTellGesture.SwipeDown, rtl = true))
        assertEquals(0f to -1f, tellDirection(ConveyTellGesture.SwipeUp, rtl = true))
    }

    @Test
    fun theFingerStartsAtTheLeavingEdgeAndTravelsAlongTheGesture() {
        val (x0, y0) = tellDotPosition(300f, 64f, 1f, 0f, advance = 0f, inset = 28f)
        assertEquals(28f, x0)
        assertEquals(32f, y0)
        val (x1, _) = tellDotPosition(300f, 64f, 1f, 0f, advance = 1f, inset = 28f)
        assertNear(28f + 0.667f * 300f, x1)
    }

    @Test
    fun aLeftwardGestureStartsAtTheRightEdgeAndMovesLeft() {
        val (x0, _) = tellDotPosition(300f, 64f, -1f, 0f, advance = 0f, inset = 28f)
        assertEquals(272f, x0)
        val (x1, _) = tellDotPosition(300f, 64f, -1f, 0f, advance = 1f, inset = 28f)
        assertTrue(x1 < x0)
    }

    @Test
    fun aVerticalGestureTravelsTheHeightAndStaysCentredAcross() {
        val (x, y0) = tellDotPosition(120f, 200f, 0f, 1f, advance = 0f, inset = 28f)
        assertEquals(60f, x)
        assertEquals(28f, y0)
        val (_, y1) = tellDotPosition(120f, 200f, 0f, 1f, advance = 1f, inset = 28f)
        assertNear(28f + 0.667f * 200f, y1)
    }

    @Test
    fun theDescriptionIsTheHintWhileTeachingAndTheReasonWhenBlockedOrRefused() {
        val labels = ConveyLabels(rest = "Swipe to archive", blocked = "Nothing to archive", refused = "Archive failed")
        assertEquals("Swipe to archive", tellDescription(ConveyState.Rest, teaching = true, labels = labels))
        assertNull(tellDescription(ConveyState.Rest, teaching = false, labels = labels))
        assertEquals("Nothing to archive", tellDescription(ConveyState.Blocked, teaching = false, labels = labels))
        assertEquals("Archive failed", tellDescription(ConveyState.Refused, teaching = false, labels = labels))
        assertEquals("Nothing to archive", tellDescription(ConveyState.Refused, false, ConveyLabels(blocked = "Nothing to archive")))
        assertNull(tellDescription(ConveyState.Settled, teaching = false, labels = labels))
    }
}
