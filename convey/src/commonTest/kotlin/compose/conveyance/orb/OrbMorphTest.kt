package compose.conveyance.orb

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrbMorphTest {
    private val n = 32

    private fun box(left: Int, top: Int, right: Int, bottom: Int) =
        FloatArray(n * n) { if (it % n in left until right && it / n in top until bottom) 1f else 0f }

    private val bar = signedDistance(box(2, 2, 6, 30), n)
    private val other = signedDistance(box(26, 2, 30, 30), n)

    @Test
    fun aFieldIsNegativeExactlyWhereTheIconIs() {
        assertEquals(4 * 28, coveredArea(bar))
        assertTrue(bar[16 * n + 3] < 0f)
        assertTrue(bar[16 * n + 20] > 0f)
    }

    @Test
    fun theEndsAreTheTwoIcons() {
        assertTrue(morphField(bar, other, n, 0f).contentEquals(bar))
        assertTrue(morphField(bar, other, n, 1f).contentEquals(other))
    }

    @Test
    fun strokesThatDoNotOverlapNeverVanishOnTheWay() {
        for (t in listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)) {
            val area = coveredArea(morphField(bar, other, n, t))
            assertTrue(abs(area - 4 * 28) <= 8, "area $area at $t")
        }
    }

    @Test
    fun theInkTravelsFromOneShapeToTheOther() {
        val middle = morphField(bar, other, n, 0.5f)
        val xs = middle.indices.filter { middle[it] < 0f }.map { it % n }
        assertTrue(xs.average() in 13.0..18.0, "centre at ${xs.average()}")
    }

    @Test
    fun aRingHasTwoOutlinesAndAnEmptyFieldNone() {
        val whole = box(4, 4, 28, 28)
        val hole = box(10, 10, 22, 22)
        val ring = FloatArray(n * n) { if (whole[it] == 1f && hole[it] == 0f) 1f else 0f }
        assertEquals(2, contours(signedDistance(ring, n), n).size)
        assertEquals(0, contours(signedDistance(FloatArray(n * n), n), n).size)
        assertEquals(1, contours(signedDistance(FloatArray(n * n) { 1f }, n), n).size)
    }

    @Test
    fun outlinesLieOnTheIconsEdge() {
        val xs = contours(bar, n).single().filterIndexed { i, _ -> i % 2 == 0 }
        assertEquals(2f, xs.min())
        assertEquals(6f, xs.max())
    }

    @Test
    fun theSmallestRegionUnderTheOrbNamesItsIcon() {
        val page = OrbIcon.Draw.keyed("page") {}
        val card = OrbIcon.Draw.keyed("card") {}
        val regions = listOf(OrbBackdrop(Rect(0f, 0f, 100f, 100f), page), OrbBackdrop(Rect(10f, 10f, 40f, 40f), card))
        assertEquals(card, backdropIconAt(Offset(20f, 20f), regions))
        assertEquals(page, backdropIconAt(Offset(70f, 70f), regions))
        assertNull(backdropIconAt(Offset(200f, 70f), regions))
    }
}
