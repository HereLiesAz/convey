package compose.conveyance.foundation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyScrubFieldTest {
    private val range = 0f..100f
    private val one = Density(1f, 1f)

    // ── sizing ──

    @Test
    fun theDiameterDecidesFontDotAndLine() {
        val m = conveyScrubMetrics(ConveyScrubSize.Diameter(60.dp), one)
        assertEquals(60.dp, m.diameter)
        assertEquals(24f, m.fontSize.value, 0.001f)
        // One 1.25-em line (30 dp) leaves 15 dp each side.
        assertEquals(15f, m.padding.value, 0.001f)
        assertEquals(18f, m.dot.value, 0.001f)
        assertEquals(3f, m.line.value, 0.001f)
    }

    @Test
    fun aDiameterFixesThePhysicalFontWhateverTheFontScale() {
        val m = conveyScrubMetrics(ConveyScrubSize.Diameter(60.dp), Density(2f, fontScale = 2f))
        // 24 dp of type is 12 sp at a font scale of 2.
        assertEquals(12f, m.fontSize.value, 0.001f)
    }

    @Test
    fun typeAndPaddingDecideTheDiameterAndFromItDotAndLine() {
        val m = conveyScrubMetrics(ConveyScrubSize.Type(fontSize = 16.sp, padding = 8.dp), one)
        assertEquals(36f, m.diameter.value, 0.001f)
        assertEquals(16f, m.fontSize.value, 0.001f)
        assertEquals(8.dp, m.padding)
        assertEquals(10.8f, m.dot.value, 0.001f)
        assertEquals(1.8f, m.line.value, 0.001f)
    }

    @Test
    fun typeModeHonoursTheFontScale() {
        // Compose scales large font scales non-linearly (16 sp at 1.5 is 23 dp, not 24), so the
        // expectation goes through the same Density rather than assuming fontSize * fontScale.
        val density = Density(1f, fontScale = 1.5f)
        val m = conveyScrubMetrics(ConveyScrubSize.Type(fontSize = 16.sp, padding = 8.dp), density)
        val font = with(density) { 16.sp.toDp() }.value
        assertTrue(font > 16f, "a larger font scale makes the text larger, was $font dp")
        assertEquals(font * 1.25f + 16f, m.diameter.value, 0.001f)
    }

    @Test
    fun theLineIsNeverThinnerThanOneDp() {
        assertEquals(1f, conveyScrubMetrics(ConveyScrubSize.Diameter(10.dp), one).line.value, 0.001f)
    }

    @Test
    fun impossibleSizesThrow() {
        assertFailsWith<IllegalArgumentException> { conveyScrubMetrics(ConveyScrubSize.Diameter(0.dp), one) }
        assertFailsWith<IllegalArgumentException> { conveyScrubMetrics(ConveyScrubSize.Type(0.sp, 4.dp), one) }
        assertFailsWith<IllegalArgumentException> { conveyScrubMetrics(ConveyScrubSize.Type(12.sp, (-1).dp), one) }
    }

    // ── colour ──

    @Test
    fun dotAndLineTakeTheOutlineWhenThereIsOne() {
        val c = ConveyScrubColors(text = Color.White, fill = Color.Red, outline = Color.Blue, showOutline = true)
        assertEquals(Color.Blue, c.tether)
    }

    @Test
    fun withoutAnOutlineDotAndLineTakeTheFillEvenWhenTheFillIsNotDrawn() {
        val filled = ConveyScrubColors(text = Color.White, fill = Color.Red, outline = Color.Blue)
        val unfilled = filled.copy(showFill = false)
        assertEquals(Color.Red, filled.tether)
        assertEquals(Color.Red, unfilled.tether)
    }

    // ── axis and direction ──

    @Test
    fun aDirectionMustBelongToAnAxisTheFieldMovesOn() {
        assertTrue(conveyScrubCompatible(ConveyScrubAxis.Horizontal, ConveyScrubDirection.Left))
        assertTrue(conveyScrubCompatible(ConveyScrubAxis.Vertical, ConveyScrubDirection.Up))
        assertTrue(conveyScrubCompatible(ConveyScrubAxis.Both, ConveyScrubDirection.Down))
        assertTrue(conveyScrubCompatible(ConveyScrubAxis.Both, ConveyScrubDirection.Right))
        assertFalse(conveyScrubCompatible(ConveyScrubAxis.Horizontal, ConveyScrubDirection.Up))
        assertFalse(conveyScrubCompatible(ConveyScrubAxis.Vertical, ConveyScrubDirection.Right))
        ConveyScrubAxis.entries.forEach { assertTrue(conveyScrubCompatible(it, ConveyScrubDirection.Bidirectional)) }
    }

    @Test
    fun oneAxisDropsTheOther() {
        assertEquals(Offset(12f, 0f), conveyScrubConstrain(Offset(12f, 30f), ConveyScrubAxis.Horizontal, ConveyScrubDirection.Bidirectional))
        assertEquals(Offset(0f, 30f), conveyScrubConstrain(Offset(12f, 30f), ConveyScrubAxis.Vertical, ConveyScrubDirection.Bidirectional))
        assertEquals(Offset(12f, 30f), conveyScrubConstrain(Offset(12f, 30f), ConveyScrubAxis.Both, ConveyScrubDirection.Bidirectional))
    }

    @Test
    fun aSingleDirectionStopsAtTheCentre() {
        assertEquals(Offset(0f, 0f), conveyScrubConstrain(Offset(-20f, 0f), ConveyScrubAxis.Horizontal, ConveyScrubDirection.Right))
        assertEquals(Offset(20f, 0f), conveyScrubConstrain(Offset(20f, 0f), ConveyScrubAxis.Horizontal, ConveyScrubDirection.Right))
        assertEquals(Offset(0f, -20f), conveyScrubConstrain(Offset(0f, -20f), ConveyScrubAxis.Vertical, ConveyScrubDirection.Up))
        assertEquals(Offset(0f, 0f), conveyScrubConstrain(Offset(0f, 20f), ConveyScrubAxis.Vertical, ConveyScrubDirection.Up))
        // With both axes, the direction restricts only its own axis.
        assertEquals(Offset(-15f, 0f), conveyScrubConstrain(Offset(-15f, 20f), ConveyScrubAxis.Both, ConveyScrubDirection.Up))
    }

    @Test
    fun rightAndUpCountUpLeftAndDownCountDown() {
        assertEquals(10f, conveyScrubTravel(Offset(10f, 0f)))
        assertEquals(10f, conveyScrubTravel(Offset(0f, -10f)))
        assertEquals(-10f, conveyScrubTravel(Offset(-10f, 0f)))
        assertEquals(-10f, conveyScrubTravel(Offset(0f, 10f)))
        assertEquals(20f, conveyScrubTravel(Offset(10f, -10f)))
    }

    // ── value ──

    @Test
    fun aDragMovesTheValueBySensitivityThenClampsAndSnaps() {
        assertEquals(60f, conveyScrubValueFor(50f, Offset(20f, 0f), 0.5f, range, 1f))
        assertEquals(100f, conveyScrubValueFor(50f, Offset(500f, 0f), 0.5f, range, 1f))
        assertEquals(0f, conveyScrubValueFor(50f, Offset(0f, 500f), 0.5f, range, 1f))
        assertEquals(55f, conveyScrubValueFor(50f, Offset(13f, 0f), 0.5f, range, 5f))
        assertEquals(56.5f, conveyScrubValueFor(50f, Offset(13f, 0f), 0.5f, range, 0f))
    }

    @Test
    fun resolveSnapsFromTheRangeStartAndReadsNaNAsTheStart() {
        assertEquals(12.5f, conveyScrubResolve(12.4f, 10f..20f, 2.5f))
        assertEquals(10f, conveyScrubResolve(Float.NaN, 10f..20f, 1f))
    }

    @Test
    fun aSingleDirectionOnlyMovesTheValueOneWay() {
        assertTrue(conveyScrubAllows(ConveyScrubDirection.Up, 5f, 6f))
        assertFalse(conveyScrubAllows(ConveyScrubDirection.Up, 5f, 4f))
        assertTrue(conveyScrubAllows(ConveyScrubDirection.Left, 5f, 4f))
        assertFalse(conveyScrubAllows(ConveyScrubDirection.Left, 5f, 6f))
        assertTrue(conveyScrubAllows(ConveyScrubDirection.Bidirectional, 5f, 4f))
        assertTrue(conveyScrubAllows(ConveyScrubDirection.Down, 5f, 5f))
    }

    @Test
    fun keysFollowTheAxisAndDirection() {
        assertEquals(1f, conveyScrubKeySteps(ConveyScrubKey.Right, ConveyScrubAxis.Horizontal, ConveyScrubDirection.Bidirectional))
        assertEquals(0f, conveyScrubKeySteps(ConveyScrubKey.Up, ConveyScrubAxis.Horizontal, ConveyScrubDirection.Bidirectional))
        assertEquals(1f, conveyScrubKeySteps(ConveyScrubKey.Up, ConveyScrubAxis.Vertical, ConveyScrubDirection.Bidirectional))
        assertEquals(-1f, conveyScrubKeySteps(ConveyScrubKey.Down, ConveyScrubAxis.Both, ConveyScrubDirection.Bidirectional))
        assertEquals(0f, conveyScrubKeySteps(ConveyScrubKey.Down, ConveyScrubAxis.Vertical, ConveyScrubDirection.Up))
        assertEquals(10f, conveyScrubKeySteps(ConveyScrubKey.PageUp, ConveyScrubAxis.Both, ConveyScrubDirection.Bidirectional))
        assertEquals(0f, conveyScrubKeySteps(ConveyScrubKey.PageUp, ConveyScrubAxis.Horizontal, ConveyScrubDirection.Left))
        assertEquals(-10f, conveyScrubKeySteps(ConveyScrubKey.PageDown, ConveyScrubAxis.Horizontal, ConveyScrubDirection.Left))
    }

    // ── text ──

    @Test
    fun decimalsComeFromTheStep() {
        assertEquals(0, conveyScrubDecimals(1f))
        assertEquals(0, conveyScrubDecimals(5f))
        assertEquals(1, conveyScrubDecimals(0.5f))
        assertEquals(2, conveyScrubDecimals(0.25f))
        assertEquals(2, conveyScrubDecimals(0f))
    }

    @Test
    fun gridDecimalsKeepARangeStartsOwnDecimals() {
        assertEquals(1, conveyScrubGridDecimals(0.5f, 1f))
        assertEquals(2, conveyScrubGridDecimals(0f, 0.25f))
        assertEquals(3, conveyScrubGridDecimals(-2.125f, 1f))
        assertEquals(0, conveyScrubGridDecimals(20f, 5f))
        // A range from 0.5 by 1 holds 1.5: the default text says so, and committing it unchanged keeps it.
        val half = 0.5f..10.5f
        val shown = conveyScrubFormat(1.5f, conveyScrubGridDecimals(half.start, 1f))
        assertEquals("1.5", shown)
        assertEquals(
            ConveyScrubCommit.Accept(1.5f),
            conveyScrubCommit(shown, 1.5f, half, 1f, ConveyScrubDirection.Bidirectional, ::conveyScrubParse),
        )
    }

    @Test
    fun aPressIsClaimedOnlyAlongTheFieldsAxis() {
        val slop = 8f
        assertEquals(ConveyScrubSlop.Waiting, conveyScrubSlop(Offset(3f, 4f), ConveyScrubAxis.Horizontal, slop))
        assertEquals(ConveyScrubSlop.Scrub, conveyScrubSlop(Offset(9f, 2f), ConveyScrubAxis.Horizontal, slop))
        // A vertical swipe over a horizontal field is the parent's (a scroll), not a scrub.
        assertEquals(ConveyScrubSlop.Elsewhere, conveyScrubSlop(Offset(2f, -12f), ConveyScrubAxis.Horizontal, slop))
        assertEquals(ConveyScrubSlop.Elsewhere, conveyScrubSlop(Offset(12f, 2f), ConveyScrubAxis.Vertical, slop))
        assertEquals(ConveyScrubSlop.Scrub, conveyScrubSlop(Offset(0f, 9f), ConveyScrubAxis.Vertical, slop))
        // A field that moves both ways claims any travel past the slop.
        assertEquals(ConveyScrubSlop.Scrub, conveyScrubSlop(Offset(6f, 6f), ConveyScrubAxis.Both, slop))
        assertEquals(ConveyScrubSlop.Waiting, conveyScrubSlop(Offset(5f, 5f), ConveyScrubAxis.Both, slop))
    }

    @Test
    fun formatDropsTrailingZerosAndNegativeZero() {
        assertEquals("42", conveyScrubFormat(42f, 0))
        assertEquals("42", conveyScrubFormat(42f, 2))
        assertEquals("42.5", conveyScrubFormat(42.5f, 2))
        assertEquals("0.25", conveyScrubFormat(0.25f, 2))
        assertEquals("-3.1", conveyScrubFormat(-3.1f, 1))
        assertEquals("-0.05", conveyScrubFormat(-0.05f, 2))
        assertEquals("0", conveyScrubFormat(-0.001f, 2))
    }

    @Test
    fun parseTakesACommaAndRefusesWhatIsNotANumber() {
        assertEquals(3.5f, conveyScrubParse(" 3,5 "))
        assertEquals(-12f, conveyScrubParse("-12"))
        assertEquals(null, conveyScrubParse(""))
        assertEquals(null, conveyScrubParse("twelve"))
        assertEquals(null, conveyScrubParse("Infinity"))
    }

    @Test
    fun typedNumbersAreResolvedAndRefusedWhenTheyCannotBeTaken() {
        fun commit(text: String, direction: ConveyScrubDirection = ConveyScrubDirection.Bidirectional) =
            conveyScrubCommit(text, 50f, range, 5f, direction, ::conveyScrubParse)
        assertEquals(ConveyScrubCommit.Accept(65f), commit("63"))
        assertEquals(ConveyScrubCommit.Accept(100f), commit("400"))
        assertEquals(ConveyScrubCommit.Refuse, commit("lots"))
        assertEquals(ConveyScrubCommit.Refuse, commit("40", ConveyScrubDirection.Up))
        assertEquals(ConveyScrubCommit.Accept(40f), commit("40", ConveyScrubDirection.Down))
    }
}
