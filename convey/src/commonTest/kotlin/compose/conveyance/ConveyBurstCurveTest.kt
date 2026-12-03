package compose.conveyance

import androidx.compose.animation.core.tween
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConveyBurstCurveTest {

    private val curve = ConveyBurstCurve(peak = 1.5f, spec = tween(300))

    @Test
    fun theBurstRisesToItsPeakThenReturnsToExactlyOne() {
        assertEquals(1f, curve.scaleAt(0f))
        assertEquals(1.5f, curve.scaleAt(BURST_RISE_MS.toFloat() - 0.01f), 0.01f)
        assertEquals(1f, curve.scaleAt(curve.durationMs.toFloat()))
        assertEquals(1f, curve.scaleAt(curve.durationMs + 1000f))
    }

    @Test
    fun theBurstTakesTheRiseAndTheGrammarSpecsDuration() {
        assertEquals(BURST_RISE_MS + 300L, curve.durationMs)
    }

    @Test
    fun scaleIsOneBeforeAGlyphsOwnBurstStarts() {
        assertEquals(1f, curve.scaleAt(-1f))
        assertEquals(1f, curve.scaleAt(-5000f))
    }

    @Test
    fun scaleStaysBetweenRestAndPeakThroughout() {
        var t = 0f
        while (t <= curve.durationMs) {
            val s = curve.scaleAt(t)
            assertTrue(s in 1f - 1e-3f..1.5f + 1e-3f, "scale $s at $t")
            t += 5f
        }
    }

    @Test
    fun glyphsOfOneWordPeakOneAfterAnotherNotTogether() {
        val stagger = 90f
        val clock = BURST_RISE_MS.toFloat() // glyph 0 is at its peak now
        val scales = (0 until 4).map { index -> curve.scaleAt(clock - index * stagger) }
        assertEquals(1.5f, scales[0], 0.01f)
        // The later a glyph is in the word, the less far into its burst it is.
        assertTrue(scales[0] > scales[1], "$scales")
        assertTrue(scales[1] > scales[2], "$scales")
        assertEquals(1f, scales[2], 1e-6f)
        assertEquals(1f, scales[3], 1e-6f)
    }

    @Test
    fun theWholeWaveEndsWhenTheLastGlyphsBurstEnds() {
        val stagger = 90L
        val glyphs = 5
        val total = (glyphs - 1) * stagger + curve.durationMs
        for (index in 0 until glyphs) {
            assertEquals(1f, curve.scaleAt((total - index * stagger).toFloat()), 1e-6f)
        }
    }
}
