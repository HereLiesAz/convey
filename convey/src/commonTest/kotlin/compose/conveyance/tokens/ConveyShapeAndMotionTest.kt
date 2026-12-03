package compose.conveyance.tokens

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConveyShapeAndMotionTest {

    private fun radiusAt(shape: CornerBasedShape, side: Float): Float =
        shape.topStart.toPx(Size(side, side), Density(1f))

    @Test
    fun theScaleIsAscendingOnceTheShortestSideIsLargeEnough() {
        val corners = ConveyShape.scale.map { radiusAt(it as CornerBasedShape, 200f) }

        assertEquals(corners.sorted(), corners, "scale must ascend at 200dp: $corners")
    }

    @Test
    fun onASmallElementExtraLargeIsRounderThanSquircleWhichTheDocSays() {
        val extraLarge = radiusAt(ConveyShape.ExtraLarge as CornerBasedShape, 40f)
        val squircle = radiusAt(ConveyShape.Squircle as CornerBasedShape, 40f)

        assertTrue(extraLarge > squircle, "at 40dp ExtraLarge=$extraLarge Squircle=$squircle")
    }

    @Test
    fun estimatedDurationIsTheSettleTimeOfTheSpringItDescribes() {
        val critical = spring<Float>(stiffness = 380f, dampingRatio = 1f) as SpringSpec<Float>

        assertEquals(springSettleMillis(380f, 1f), critical.estimatedDurationMs())
        assertTrue(critical.estimatedDurationMs() > 100, "a critically damped spring is not instant")
    }
}
