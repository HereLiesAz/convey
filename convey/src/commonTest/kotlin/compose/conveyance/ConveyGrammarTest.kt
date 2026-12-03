package compose.conveyance

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ConveyGrammarTest {

    @Test
    fun twoMeaningsWithTheSameSpringAreRejected() {
        val failure = assertFailsWith<IllegalStateException> {
            buildConveyGrammar {
                meaning("navigate") { spring(stiffness = 380f, dampingRatio = 0.8f) }
                meaning("travel") { spring(stiffness = 380f, dampingRatio = 0.8f) }
            }
        }
        assertTrue("same animation signature" in (failure.message ?: ""), failure.message)
        assertTrue("\"navigate\"" in (failure.message ?: ""), "the message must name the twin: ${failure.message}")
    }

    @Test
    fun twoMeaningsWithTheSameTweenAreRejected() {
        assertFailsWith<IllegalStateException> {
            buildConveyGrammar {
                meaning("a") { tween(200, easing = FastOutSlowInEasing) }
                meaning("b") { tween(200, easing = FastOutSlowInEasing) }
            }
        }
    }

    @Test
    fun aSecondSnapIsASecondCopyOfTheSameSignature() {
        assertFailsWith<IllegalStateException> {
            buildConveyGrammar {
                meaning("error") { snap() }
                meaning("refuse") { snap() }
            }
        }
    }

    @Test
    fun meaningsThatDifferInAnyParameterAreAccepted() {
        val grammar = buildConveyGrammar {
            meaning("a") { spring(stiffness = 380f, dampingRatio = 0.8f) }
            meaning("b") { spring(stiffness = 380f, dampingRatio = 0.81f) }
            meaning("c") { spring(stiffness = 381f, dampingRatio = 0.8f) }
            meaning("d") { tween(180) }
            meaning("e") { tween(181) }
        }
        assertEquals(5, grammar.vocabulary.size)
    }

    @Test
    fun theDefaultGrammarHasNoTwins() {
        val specs = ConveyGrammar.Default.vocabulary.map { ConveyGrammar.Default[it] }
        assertEquals(specs.size, specs.toSet().size)
    }

    @Test
    fun extendRejectsAMeaningThatDuplicatesAnExistingSignature() {
        assertFailsWith<IllegalStateException> {
            ConveyGrammar.Default.extend { meaning("tap") { spring(stiffness = 600f, dampingRatio = 0.72f) } }
        }
    }

    @Test
    fun extendKeepsTheExistingMeaningsAndAddsTheNewOne() {
        val extended = ConveyGrammar.Default.extend { meaning("reorder") { tween(77) } }

        assertEquals(ConveyGrammar.Default.vocabulary + "reorder", extended.vocabulary)
        assertTrue(extended["confirm"] is SpringSpec<*>)
        assertTrue(extended["reorder"] is TweenSpec<*>)
    }

    @Test
    fun aReducedGrammarCanBeExtended() {
        // Re-declaring the reduced entries through Builder.meaning refused the second snap.
        val extended = ConveyGrammar.Default.reduced().extend { meaning("reorder") { tween(77) } }

        assertEquals(ConveyGrammar.Default.vocabulary + "reorder", extended.vocabulary)
        assertTrue(ConveyGrammar.Default.vocabulary.all { extended[it] == snap<Float>() })
        assertEquals(tween<Float>(77), extended["reorder"])
    }

    @Test
    fun reducingMotionStillWorksWhenEveryMeaningBecomesASnap() {
        val reduced = ConveyGrammar.Default.reduced()

        assertEquals(ConveyGrammar.Default.vocabulary, reduced.vocabulary)
        assertTrue(reduced.vocabulary.all { reduced[it] == snap<Float>() })
    }
}
