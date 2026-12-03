package compose.conveyance

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ConveyGrammarScaleTest {

    private val default = ConveyGrammar.Default

    @Test
    fun defaultKeepsTheOriginalEightMeaningsAndAddsRefuseYieldAndTell() {
        val original = setOf("navigate", "reveal", "confirm", "dismiss", "morph", "load", "error", "delight")
        assertTrue(default.vocabulary.containsAll(original), "an original meaning was removed")
        assertTrue(default.vocabulary.containsAll(setOf("refuse", "yield", "tell")))
        assertEquals(11, default.vocabulary.size)
    }

    @Test
    fun auditStaysQuietAtTheRecommendedMaximumAndWarnsPastIt() {
        assertFalse("a lot" in default.audit(), "11 meanings is within the recommended maximum")
        val twelve = default.extend { meaning("reorder") { androidx.compose.animation.core.tween(durationMillis = 77) } }
        assertTrue("a lot" in twelve.audit())
    }

    @Test
    fun scalingByOneReturnsTheSameGrammar() {
        assertSame(default, default.scaled(1f))
    }

    @Test
    fun scalingByTwoHalvesATweenAndQuadruplesASpringsStiffness() {
        val fast = default.scaled(2f)
        val dismissBefore = default["dismiss"] as TweenSpec<Float>
        val dismissAfter = fast["dismiss"] as TweenSpec<Float>
        assertEquals(dismissBefore.durationMillis / 2, dismissAfter.durationMillis)

        val before = default["morph"] as SpringSpec<Float>
        val after = fast["morph"] as SpringSpec<Float>
        assertEquals(before.stiffness * 4f, after.stiffness, 0.001f)
        assertEquals(before.dampingRatio, after.dampingRatio)
    }

    @Test
    fun scalingKeepsEveryMeaningAndLeavesASnapASnap() {
        val slow = default.scaled(0.5f)
        assertEquals(default.vocabulary, slow.vocabulary)
        assertTrue(slow["error"] is SnapSpec<Float>)
    }

    @Test
    fun scalingRejectsANonPositiveSpeed() {
        assertFailsWith<IllegalArgumentException> { default.scaled(0f) }
        assertFailsWith<IllegalArgumentException> { default.scaled(-1f) }
    }

    @Test
    fun reducedCollapsesEveryMeaningToASnapWithoutDroppingAny() {
        val reduced = default.reduced()
        assertEquals(default.vocabulary, reduced.vocabulary)
        reduced.vocabulary.forEach { assertTrue(reduced[it] is SnapSpec<Float>, "$it is not a snap") }
    }

    @Test
    fun aRestPolicyReducesTheGrammarWhateverTheStyleSays() {
        val rest = ConveyStyle().resolve(default, ConveyMotionPolicy.Rest)
        rest.vocabulary.forEach { assertTrue(rest[it] is SnapSpec<Float>, "$it is not a snap under Rest") }

        assertSame(default, ConveyStyle().resolve(default, ConveyMotionPolicy.Full))
        assertSame(default, ConveyStyle().resolve(default, ConveyMotionPolicy.Economy))
        assertTrue(ConveyStyle(reduceMotion = true).resolve(default, ConveyMotionPolicy.Full)["confirm"] is SnapSpec<Float>)
        val doubled = ConveyStyle(motionSpeed = 2f).resolve(default, ConveyMotionPolicy.Full)["refuse"] as TweenSpec<Float>
        assertEquals((default["refuse"] as TweenSpec<Float>).durationMillis / 2, doubled.durationMillis)
    }

    @Test
    fun theStyleResolvesAGrammarAndTheDefaultStyleLeavesItAlone() {
        assertSame(default, ConveyStyle().resolve(default))
        assertTrue(ConveyStyle(reduceMotion = true).resolve(default)["refuse"] is SnapSpec<Float>)
        val doubled = ConveyStyle(motionSpeed = 2f).resolve(default)["refuse"] as TweenSpec<Float>
        assertEquals((default["refuse"] as TweenSpec<Float>).durationMillis / 2, doubled.durationMillis)
    }
}
