package compose.conveyance.foundation

import compose.conveyance.ConveyWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class ConveyExpressiveBadgeTest {
    @Test
    fun accentWeightForCyclesThroughThreeDistinctWeights() {
        assertEquals(ConveyWeight.Primary, accentWeightFor(ConveyWeight.Heroic))
        assertEquals(ConveyWeight.Secondary, accentWeightFor(ConveyWeight.Primary))
        assertEquals(ConveyWeight.Heroic, accentWeightFor(ConveyWeight.Secondary))
    }

    @Test
    fun accentWeightForNeverMatchesItsOwnInput() {
        for (weight in ConveyWeight.entries) {
            assertNotEquals(weight, accentWeightFor(weight))
        }
    }

    @Test
    fun accentWeightForGivesTheWeightsOutsideTheCycleASecondarySlot() {
        assertEquals(accentWeightFor(ConveyWeight.Secondary), accentWeightFor(ConveyWeight.Tertiary))
        assertEquals(accentWeightFor(ConveyWeight.Secondary), accentWeightFor(ConveyWeight.Supporting))
    }
}
