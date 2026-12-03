package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ConveyStepperLogicTest {
    private val range = 0..5

    private fun resolve(value: Int, direction: Int, state: ConveyState = ConveyState.Rest, step: Int = 1, r: IntRange = range) =
        stepperResolve(state, value, direction, step, r)

    @Test
    fun aStepInsideTheRangeLands() {
        assertEquals(StepperOutcome.Land(3), resolve(2, 1))
        assertEquals(StepperOutcome.Land(1), resolve(2, -1))
    }

    @Test
    fun aPressAtTheTopIsRefusedAsAtMaximum() {
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.AtMaximum), resolve(5, 1))
    }

    @Test
    fun aPressAtTheBottomIsRefusedAsAtMinimum() {
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.AtMinimum), resolve(0, -1))
    }

    @Test
    fun theOppositeDirectionAtALimitStillLands() {
        assertEquals(StepperOutcome.Land(4), resolve(5, -1))
        assertEquals(StepperOutcome.Land(1), resolve(0, 1))
    }

    @Test
    fun aStepThatWouldOvershootLandsOnTheLimit() {
        assertEquals(StepperOutcome.Land(5), resolve(4, 1, step = 3))
        assertEquals(StepperOutcome.Land(0), resolve(1, -1, step = 3))
    }

    @Test
    fun aValueOutsideTheRangeIsPulledBackToTheNearestLimit() {
        assertEquals(StepperOutcome.Land(5), resolve(9, -1, step = 1))
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.AtMaximum), resolve(9, 1))
        assertEquals(StepperOutcome.Land(0), resolve(-4, 1, step = 1))
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.AtMinimum), resolve(-4, -1))
    }

    @Test
    fun aSingletonRangeRefusesBothWays() {
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.AtMaximum), resolve(3, 1, r = 3..3))
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.AtMinimum), resolve(3, -1, r = 3..3))
    }

    @Test
    fun hugeStepsAndValuesDoNotWrap() {
        val wide = Int.MIN_VALUE..Int.MAX_VALUE
        assertEquals(StepperOutcome.Land(Int.MAX_VALUE), resolve(Int.MAX_VALUE - 1, 1, step = Int.MAX_VALUE, r = wide))
        assertEquals(StepperOutcome.Land(Int.MIN_VALUE), resolve(Int.MIN_VALUE + 1, -1, step = Int.MAX_VALUE, r = wide))
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.AtMaximum), resolve(Int.MAX_VALUE, 1, r = wide))
    }

    @Test
    fun aBlockedStepperRefusesEveryPressEvenInsideTheRange() {
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.Blocked), resolve(2, 1, ConveyState.Blocked))
        assertEquals(StepperOutcome.Refuse(ConveyStepRefusal.Blocked), resolve(2, -1, ConveyState.Blocked))
    }

    @Test
    fun aYieldingStepperIgnoresPressesBecauseAWriteIsInFlight() {
        assertEquals(StepperOutcome.Ignore, resolve(2, 1, ConveyState.Yielding))
        assertEquals(StepperOutcome.Ignore, resolve(5, 1, ConveyState.Yielding))
    }

    @Test
    fun settledAndRefusedStillAcceptTheNextPress() {
        assertEquals(StepperOutcome.Land(3), resolve(2, 1, ConveyState.Settled))
        assertEquals(StepperOutcome.Land(3), resolve(2, 1, ConveyState.Refused))
    }

    @Test
    fun badArgumentsAreRejected() {
        assertFailsWith<IllegalArgumentException> { resolve(2, 0) }
        assertFailsWith<IllegalArgumentException> { resolve(2, 1, step = 0) }
        assertFailsWith<IllegalArgumentException> { resolve(2, 1, r = 5..0) }
    }

    @Test
    fun theRollFollowsTheDirectionOfTheChange() {
        assertEquals(1, stepperRollDirection(2, 3))
        assertEquals(-1, stepperRollDirection(3, 2))
        assertEquals(0, stepperRollDirection(3, 3))
        assertEquals(1, stepperRollDirection(Int.MIN_VALUE, Int.MAX_VALUE))
    }

    @Test
    fun onlyBlockedAndRefusedShowAMessageAndRefusedFallsBackToBlocked() {
        val labels = ConveyLabels(rest = "Quantity", blocked = "Locked", refused = "Five is the most.")
        assertEquals("Locked", stepperMessage(ConveyState.Blocked, labels))
        assertEquals("Five is the most.", stepperMessage(ConveyState.Refused, labels))
        assertEquals("Locked", stepperMessage(ConveyState.Refused, ConveyLabels(blocked = "Locked")))
        assertNull(stepperMessage(ConveyState.Rest, labels))
        assertNull(stepperMessage(ConveyState.Yielding, labels))
        assertNull(stepperMessage(ConveyState.Refused, ConveyLabels(refused = "  ")))
        assertNull(stepperMessage(ConveyState.Blocked, ConveyLabels()))
    }

    @Test
    fun theDescriptionCarriesTheReasonOrWhatIsHappening() {
        val labels = ConveyLabels(blocked = "Locked", refused = "Five is the most.", yielding = "Saving", settled = "Saved")
        assertEquals("2", stepperDescription("2", ConveyState.Rest, labels))
        assertEquals("5. Five is the most.", stepperDescription("5", ConveyState.Refused, labels))
        assertEquals("5. Locked", stepperDescription("5", ConveyState.Blocked, labels))
        assertEquals("3. Saving", stepperDescription("3", ConveyState.Yielding, labels))
        assertEquals("3. Saved", stepperDescription("3", ConveyState.Settled, labels))
        assertEquals("3", stepperDescription("3", ConveyState.Settled, ConveyLabels()))
    }

    @Test
    fun rangeStepsCountsThePositionsBetweenTheEnds() {
        assertEquals(4, stepperRangeSteps(0..5, 1))
        assertEquals(0, stepperRangeSteps(0..1, 1))
        assertEquals(0, stepperRangeSteps(3..3, 1))
        assertEquals(2, stepperRangeSteps(0..9, 3))
        assertEquals(0, stepperRangeSteps(0..100, 1000))
    }
}
