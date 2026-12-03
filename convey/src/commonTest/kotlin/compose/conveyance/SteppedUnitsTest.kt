package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SteppedUnitsTest {
    private val c = ConveySteppedConfig()

    private fun width(raw: Float) = conveySnapDp(raw, c.minWidthDp, c.maxWidthDp, c.stepDp)

    @Test
    fun roundsDownToAMultipleOfTheStep() {
        assertEquals(360f, width(399.9f))
        assertEquals(400f, width(400f))
    }

    @Test
    fun clampsBelowTheMinimumAndAboveTheMaximum() {
        assertEquals(320f, width(100f))
        assertEquals(840f, width(5000f))
    }

    @Test
    fun aCustomStepChangesTheSnap() {
        val wide = ConveySteppedConfig(stepDp = 100f, minWidthDp = 300f, maxWidthDp = 900f)
        assertEquals(500f, conveySnapDp(560f, wide.minWidthDp, wide.maxWidthDp, wide.stepDp))
    }

    @Test
    fun configsAreValuesNotSharedState() {
        assertEquals(ConveySteppedConfig(), ConveySteppedConfig())
        assertEquals(40f, ConveySteppedConfig().stepDp)
    }

    @Test
    fun invalidConfigsAreRejected() {
        assertFailsWith<IllegalArgumentException> { ConveySteppedConfig(stepDp = 0f) }
        assertFailsWith<IllegalArgumentException> { ConveySteppedConfig(minWidthDp = 900f, maxWidthDp = 800f) }
        assertFailsWith<IllegalArgumentException> { ConveySteppedConfig(minHeightDp = 900f, maxHeightDp = 800f) }
    }
}
