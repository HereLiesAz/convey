package compose.conveyance.orb

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OrbIconDesktopTest {
    /** A red bar down one side of a 40 dp box, or down the other. */
    private fun bar(atStart: Boolean) = OrbIcon.Draw.keyed(atStart) {
        Canvas(Modifier.size(40.dp)) {
            drawRect(Color.Red, Offset(if (atStart) 0f else size.width * 0.8f, 0f), Size(size.width * 0.2f, size.height))
        }
    }

    /** How much of the icon box is red, and the mean x of the red, as fractions. */
    private fun ComposeUiTest.red(): Pair<Float, Float> {
        val map = onNodeWithTag("icon").captureToImage().toPixelMap()
        var count = 0
        var sum = 0f
        for (y in 0 until map.height) for (x in 0 until map.width) {
            val c = map[x, y]
            if (c.red > 0.6f && c.green < 0.4f) {
                count++
                sum += x
            }
        }
        return count.toFloat() / (map.width * map.height) to (if (count == 0) -1f else sum / count / map.width)
    }

    @Test
    fun oneIconFlowsIntoAnotherWithoutVanishing() = runComposeUiTest {
        var atStart by mutableStateOf(true)
        setContent {
            ConveySystem(motionPolicy = ConveyMotionPolicy.Full) {
                Box(Modifier.testTag("icon").background(Color.Black)) { OrbMorphIcon(bar(atStart), Color.Red, 40.dp) }
            }
        }
        waitForIdle()
        val before = red()
        assertTrue(before.first > 0.15f && before.second < 0.2f, "start $before")

        mainClock.autoAdvance = false
        atStart = false
        val seen = mutableListOf<Pair<Float, Float>>()
        repeat(60) {
            mainClock.advanceTimeByFrame()
            seen += red()
        }
        mainClock.autoAdvance = true
        waitForIdle()

        assertTrue(seen.all { it.first > 0.08f }, "vanished: $seen")
        assertTrue(seen.any { it.second > 0.3f && it.second < 0.7f }, "never in between: $seen")
        val after = red()
        assertTrue(after.first > 0.15f && after.second > 0.8f, "end $after")
    }

    @Test
    fun theOrbWearsTheIconOfWhatItIsOver() = runComposeUiTest {
        val state = OrbState()
        var drawn = ""
        fun named(name: String) = OrbIcon.Draw.keyed(name) { drawn = name; Box(Modifier.size(8.dp)) }
        var under by mutableStateOf(true)
        setContent {
            ConveySystem {
                Box(Modifier.fillMaxSize()) {
                    // The orb's home is the bottom end corner.
                    if (under) Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.5f).orbBackdrop(state, named("map")))
                    OrbShell(
                        state, sheetClearance = 0.dp, atFullHeight = false,
                        actions = listOf(OrbButton("a", "A", ConveyWeight.Heroic, OrbIcon.Draw { })),
                        onAction = {}, onSubmitPrompt = {}, icon = named("home"),
                    )
                }
            }
        }
        waitForIdle()
        assertEquals("map", drawn)

        under = false
        waitForIdle()
        assertEquals("home", drawn)
    }

    @Test
    fun theFillCanBeThinnedWithoutTheRim() = runComposeUiTest {
        var opacity by mutableStateOf(1f)
        setContent {
            ConveySystem {
                Box(Modifier.size(200.dp).background(Color.Blue).testTag("screen")) {
                    OrbShell(
                        OrbState(), sheetClearance = 0.dp, atFullHeight = false,
                        actions = listOf(OrbButton("a", "A", ConveyWeight.Heroic, OrbIcon.Draw { })),
                        onAction = {}, onSubmitPrompt = {}, fillOpacity = opacity,
                        colors = orbColors().copy(face = Color.Red, rim = Color.White),
                    )
                }
            }
        }
        // The orb's home: 16 dp in from the bottom end corner, 56 dp across. Sample inside it, above the dots.
        fun sample(): Pair<Color, Color> {
            val map = onNodeWithTag("screen").captureToImage().toPixelMap()
            val k = map.width / 200f
            return map[(156 * k).toInt(), (140 * k).toInt()] to map[(156 * k).toInt(), (128.8f * k).toInt()]
        }
        waitForIdle()
        assertEquals(Color.Red, sample().first)
        opacity = 0f
        waitForIdle()
        assertEquals(Color.Blue, sample().first)
        assertTrue(sample().second.green > 0.5f, "the rim went too: ${sample().second}")
    }

    @Test
    fun theOrbCanBeMovedWithoutADrag() = runComposeUiTest {
        val state = OrbState()
        setContent {
            ConveySystem {
                OrbShell(
                    state, sheetClearance = 0.dp, atFullHeight = false,
                    actions = listOf(OrbButton("a", "A", ConveyWeight.Heroic, OrbIcon.Draw { })),
                    onAction = {}, onSubmitPrompt = {},
                )
            }
        }
        val actions = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            .fetchSemanticsNode().config[SemanticsActions.CustomActions]
        runOnIdle { actions.single { it.label == "Move left" }.action() }
        waitForIdle()
        assertNotNull(state.dropPoint)
    }
}
