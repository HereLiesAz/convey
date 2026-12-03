package compose.conveyance

import androidx.compose.animation.core.SnapSpec
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The grammar [ConveySystem] provides follows the effective [ConveyMotionPolicy], not only [ConveyStyle]. */
@OptIn(ExperimentalTestApi::class)
class ConveySystemMotionTest {

    private fun assertAllSnaps(grammar: ConveyGrammar?) {
        val provided = assertNotNull(grammar, "the content never composed")
        provided.vocabulary.forEach { assertTrue(provided[it] is SnapSpec<Float>, "$it is not a snap") }
    }

    @Test
    fun anExplicitRestPolicyReducesTheProvidedGrammar() = runComposeUiTest {
        var seen: ConveyGrammar? = null
        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Rest) { seen = LocalConveyGrammar.current }
        }
        waitForIdle()

        assertAllSnaps(seen)
    }

    @Test
    fun anEnclosingRestPolicyReachesASystemThatLeavesItUnset() = runComposeUiTest {
        var seen: ConveyGrammar? = null
        setContent {
            ConveyMotionPolicyProvider(ConveyMotionPolicy.Rest) {
                ConveySystem { seen = LocalConveyGrammar.current }
            }
        }
        waitForIdle()

        assertAllSnaps(seen)
    }

    @Test
    fun aFullPolicyLeavesTheGrammarAlone() = runComposeUiTest {
        var seen: ConveyGrammar? = null
        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Full) { seen = LocalConveyGrammar.current }
        }
        waitForIdle()

        assertSame(ConveyGrammar.Default, seen)
    }
}
