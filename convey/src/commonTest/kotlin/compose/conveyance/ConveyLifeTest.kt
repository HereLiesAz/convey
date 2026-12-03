package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyLifeTest {

    private val full = ConveyMotionPolicy.Full
    private val economy = ConveyMotionPolicy.Economy
    private val rest = ConveyMotionPolicy.Rest

    @Test
    fun aZeroOrNegativePeriodIsRejectedInsteadOfDividingByZeroLater() {
        assertFailsWith<IllegalArgumentException> { ConveyLife.Breathe(period = 0L) }
        assertFailsWith<IllegalArgumentException> { ConveyLife.Twinkle(period = -5L) }
        assertFailsWith<IllegalArgumentException> { ConveyLife.Wobble(period = 0L) }
    }

    @Test
    fun opacityAndScaleOutsideTheirRangesAreRejected() {
        assertFailsWith<IllegalArgumentException> { ConveyLife.Breathe(minOpacity = 1.5f) }
        assertFailsWith<IllegalArgumentException> { ConveyLife.Twinkle(minOpacity = -0.1f) }
        assertFailsWith<IllegalArgumentException> { ConveyLife.Breathe(peakScale = 0f) }
        assertFailsWith<IllegalArgumentException> { ConveyLife.Wobble(skewDegrees = Float.NaN) }
    }

    @Test
    fun wobbleSwingsBothWaysAboutRest() {
        val wobble = ConveyLife.Wobble(period = 1000L, skewDegrees = 4f)
        val rotations = (0 until 1000 step 10).map { ConveyLifeMotion.frame(wobble, full, it.toLong(), 0L).rotationZ }
        assertTrue(rotations.max() > 3.9f, "max ${rotations.max()}")
        assertTrue(rotations.min() < -3.9f, "min ${rotations.min()}")
        assertEquals(0f, rotations.sum() / rotations.size, 0.05f)
    }

    @Test
    fun wobbleTensionNeverShrinksBelowRest() {
        val wobble = ConveyLife.Wobble(period = 1000L)
        for (t in 0 until 1000 step 10) {
            assertTrue(ConveyLifeMotion.frame(wobble, full, t.toLong(), 0L).scaleY >= 1f)
        }
    }

    @Test
    fun breatheHitsItsPeakAndItsTroughAtQuarterPeriods() {
        val breathe = ConveyLife.Breathe(period = 1000L, peakScale = 1.2f, minOpacity = 0.6f)
        val peak = ConveyLifeMotion.frame(breathe, full, 250L, 0L)
        assertEquals(1.2f, peak.scale, 1e-4f)
        assertEquals(1f, peak.alpha, 1e-4f)
        val trough = ConveyLifeMotion.frame(breathe, full, 750L, 0L)
        assertEquals(1f, trough.scale, 1e-4f)
        assertEquals(0.6f, trough.alpha, 1e-4f)
    }

    @Test
    fun twinkleStaysWithinItsOpacityRange() {
        val twinkle = ConveyLife.Twinkle(period = 700L, minOpacity = 0.4f)
        for (t in 0 until 1400 step 7) {
            val alpha = ConveyLifeMotion.frame(twinkle, full, t.toLong(), 0L).alpha
            assertTrue(alpha in 0.4f - 1e-4f..1f + 1e-4f, "alpha $alpha at $t")
        }
    }

    @Test
    fun economyPlaysOneCycleThenReturnsToExactRest() {
        val breathe = ConveyLife.Breathe(period = 1000L)
        assertEquals(ConveyLifeFrame.Neutral, ConveyLifeMotion.frame(breathe, economy, 0L, 0L))
        val moving = ConveyLifeMotion.frame(breathe, economy, 250L, 0L)
        assertTrue(moving.scale > 1.05f, "scale ${moving.scale}")
        for (t in listOf(1000L, 1001L, 5_000L, 123_456_789L)) {
            assertEquals(ConveyLifeFrame.Neutral, ConveyLifeMotion.frame(breathe, economy, t, 0L), "at $t")
        }
    }

    @Test
    fun restNeverMoves() {
        for (profile in listOf(ConveyLife.Breathe(), ConveyLife.Twinkle(), ConveyLife.Wobble())) {
            for (t in listOf(0L, 300L, 1_234L, 99_999L)) {
                assertEquals(ConveyLifeFrame.Neutral, ConveyLifeMotion.frame(profile, rest, t, 0L))
            }
        }
    }

    @Test
    fun aPhaseOffsetIsATimeShift() {
        val breathe = ConveyLife.Breathe(period = 1000L)
        for (t in listOf(0L, 130L, 777L, 2_500L)) {
            assertEquals(
                ConveyLifeMotion.frame(breathe, full, t - 300L, 0L),
                ConveyLifeMotion.frame(breathe, full, t, 300L),
            )
        }
    }

    @Test
    fun aStaggeredElementWaitsForItsTurnUnderEconomy() {
        val breathe = ConveyLife.Breathe(period = 1000L)
        assertEquals(ConveyLifeFrame.Neutral, ConveyLifeMotion.frame(breathe, economy, 200L, 500L))
        assertTrue(ConveyLifeMotion.frame(breathe, economy, 750L, 500L).scale > 1.05f)
    }

    @Test
    fun aLongRunningClockLosesNoPrecision() {
        val breathe = ConveyLife.Breathe(period = 2600L)
        val hundredDays = 2600L * 3_323_077L
        assertEquals(
            ConveyLifeMotion.frame(breathe, full, 650L, 0L),
            ConveyLifeMotion.frame(breathe, full, hundredDays + 650L, 0L),
        )
    }

    @Test
    fun profilesThatDoNotMoveProduceNeutralFrames() {
        assertEquals(ConveyLifeFrame.Neutral, ConveyLifeMotion.frame(ConveyLife.None, full, 500L, 0L))
        assertEquals(ConveyLifeFrame.Neutral, ConveyLifeMotion.frame(ConveyLife.Burst(), full, 500L, 0L))
    }

    @Test
    fun clockSpanIsForeverZeroOrOneCyclePlusStagger() {
        val breathe = ConveyLife.Breathe(period = 2000L)
        assertNull(ConveyLifeMotion.spanMs(breathe, full, 300L))
        assertEquals(2300L, ConveyLifeMotion.spanMs(breathe, economy, 300L))
        assertEquals(0L, ConveyLifeMotion.spanMs(breathe, rest, 300L))
    }

    @Test
    fun policiesOrderFromMostToLeastMotion() {
        assertEquals(economy, full.atMost(economy))
        assertEquals(economy, economy.atMost(full))
        assertEquals(rest, rest.atMost(full))
        assertEquals(rest, full.atMost(rest))
        assertTrue(full.allowsLoops && !economy.allowsLoops && !rest.allowsLoops)
        assertTrue(full.allowsMotion && economy.allowsMotion && !rest.allowsMotion)
    }
}
