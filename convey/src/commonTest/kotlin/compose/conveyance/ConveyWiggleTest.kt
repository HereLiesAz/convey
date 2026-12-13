package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class ConveyWiggleTest {
    @Test
    fun onlyOneElementWigglesAtATime() {
        val registry = ConveyWiggleRegistry(clock = TestTimeSource())
        assertTrue(registry.tryBegin())
        assertTrue(registry.isWiggling)
        assertFalse(registry.tryBegin())
    }

    @Test
    fun noOneWigglesImmediatelyAfterAnother() {
        val time = TestTimeSource()
        val registry = ConveyWiggleRegistry(quiet = 2.seconds, clock = time)
        assertTrue(registry.tryBegin())
        registry.end()
        assertFalse(registry.tryBegin())
        time += 1.seconds
        assertFalse(registry.tryBegin())
        time += 1.seconds
        assertTrue(registry.tryBegin())
    }

    @Test
    fun endingWithoutATurnChangesNothing() {
        val registry = ConveyWiggleRegistry(clock = TestTimeSource())
        registry.end()
        assertTrue(registry.tryBegin())
    }

    @Test
    fun theWaitSpansTheConfiguredRangeAndClamps() {
        assertEquals(ConveyWiggleMinWaitMillis, conveyWiggleWaitMillis(0f))
        assertEquals(ConveyWiggleMaxWaitMillis, conveyWiggleWaitMillis(1f))
        assertEquals(ConveyWiggleMinWaitMillis, conveyWiggleWaitMillis(-3f))
        assertEquals(ConveyWiggleMaxWaitMillis, conveyWiggleWaitMillis(9f))
    }
}
