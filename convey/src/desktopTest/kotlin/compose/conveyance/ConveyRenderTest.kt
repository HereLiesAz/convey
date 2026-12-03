package compose.conveyance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import compose.conveyance.foundation.ConveyBody
import compose.conveyance.foundation.ConveyBodyLine
import compose.conveyance.foundation.ConveyDesign
import compose.conveyance.foundation.ConveyDesignAlignment
import compose.conveyance.foundation.ConveyDesignLevel
import compose.conveyance.foundation.ConveyDesignLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Pixel-level checks on the composables whose layout the pure tests cannot see: where a design
 * line is placed, that body prose wraps inside its width, and that the SVO scene leaves the
 * sentence it started with. Headless, through [ImageComposeScene], at density 1 so a pixel is a dp.
 *
 * These need the compiled font and the lexicons, both of which load off the composition thread,
 * so each test renders until the frame settles before it measures.
 */
class ConveyRenderTest {

    private val background = Color.Black.toArgb()
    private val sceneWidth = 320
    private val sceneHeight = 360

    private fun scene(width: Int = sceneWidth, height: Int = sceneHeight, content: @Composable () -> Unit) =
        ImageComposeScene(width = width, height = height, density = Density(1f)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                ConveySystem { content() }
            }
        }

    @Test
    fun aLineInheritingTheLeftoverColumnIsPlacedBesideTheDefiningLineNotUnderIt() {
        val s = scene {
            ConveyDesign(
                lines = listOf(
                    ConveyDesignLine("Hello", ConveyDesignLevel.Title, ConveyDesignAlignment.Left),
                    ConveyDesignLine("beside", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
                ),
                fullWidth = sceneWidth.dp,
                color = Color.White,
            )
        }
        try {
            val image = s.settled()
            val groups = Pixels.rowGroups(image, background)
            assertTrue(groups.size >= 2, "expected a title and a body line, found ${groups.size} row groups")
            val title = assertNotNull(Pixels.inkBounds(image, background, groups.first()))
            val body = assertNotNull(Pixels.inkBounds(image, background, groups.last()))
            // The old renderer ignored the solved column and drew the body flush left, under the title.
            assertTrue(
                body.left >= title.right - 12,
                "body starts at ${body.left} but the title ends at ${title.right}: the solved column was ignored",
            )
        } finally {
            s.close()
        }
    }

    @Test
    fun aMirroredLineSitsAtTheOppositeEdgeAtItsOwnSmallSize() {
        val s = scene {
            ConveyDesign(
                lines = listOf(
                    ConveyDesignLine("A rather long title that spans the whole width", ConveyDesignLevel.Title, ConveyDesignAlignment.Left),
                    ConveyDesignLine("Short body", ConveyDesignLevel.Body, ConveyDesignAlignment.Left),
                ),
                fullWidth = sceneWidth.dp,
                color = Color.White,
            )
        }
        try {
            val image = s.settled()
            val groups = Pixels.rowGroups(image, background)
            val title = assertNotNull(Pixels.inkBounds(image, background, groups.first()))
            val bodyRows = groups.last()
            val body = assertNotNull(Pixels.inkBounds(image, background, bodyRows))
            assertTrue(body.left > sceneWidth / 2, "mirrored body should hug the right edge, starts at ${body.left}")
            assertTrue(body.right >= sceneWidth - 8, "mirrored body should reach the right edge, ends at ${body.right}")
            // The old renderer reused the Title's axes for it: a Body line is a fraction of Title height.
            assertTrue(
                bodyRows.last - bodyRows.first < (groups.first().last - groups.first().first) * 0.8,
                "the mirrored Body line is as tall as the Title line: it reused the defining line's axes",
            )
            assertTrue(title.left < 16, "the defining line stays at the left edge")
        } finally {
            s.close()
        }
    }

    @Test
    fun bodyProseWrapsInsideItsWidthInsteadOfRunningOffTheEdge() {
        val narrow = 200
        val s = scene(width = narrow, height = 400) {
            ConveyBody(
                lines = listOf(
                    ConveyBodyLine("The old dog considered the long road home and then sprinted across the open field toward the barn."),
                ),
                color = Color.White,
                baseSizeSp = 16f,
                motion = ConveyMotionPolicy.Rest,
            )
        }
        try {
            // Wait for the lexicons: lines render as plain text until they load, then per word.
            var nanos = 0L
            kotlinx.coroutines.runBlocking { ConveyLexicons.warmUp() }
            assertTrue(ConveyLexicons.isLoaded, "lexicons never finished loading")
            val image = s.settled(startNanos = nanos)
            val groups = Pixels.rowGroups(image, background)
            val profile = (0 until image.height).joinToString("") { y ->
                val n = (0 until image.width).count { Pixels.isInk(image.getRGB(it, y), background) }
                if (n == 0) "." else if (n < 10) n.toString() else "#"
            }
            assertTrue(groups.size >= 3, "a 100-character line in 200dp must wrap onto at least 3 lines, found ${groups.size}: $groups bounds=${Pixels.inkBounds(image, background)} rows=$profile")
            val bounds = assertNotNull(Pixels.inkBounds(image, background))
            assertTrue(bounds.right <= narrow, "ink reaches x=${bounds.right}, past the ${narrow}px width")
            assertTrue(bounds.left >= 0)
        } finally {
            s.close()
        }
    }

    @Test
    fun theSvoSceneStartsAndEndsWithTheWholeSentenceInPlace() {
        val s = scene(height = 160) {
            ConveySvoScene(
                sentence = "The cheetah hunts the gazelle",
                style = TextStyle(color = Color.White, fontSize = 20.sp),
                sceneWidth = sceneWidth.dp,
            )
        }
        try {
            var nanos = 0L
            kotlinx.coroutines.runBlocking { ConveyLexicons.warmUp() }
            assertTrue(ConveyLexicons.isLoaded, "lexicons never finished loading")
            // Let layout report the word boxes, then take the resting picture.
            repeat(10) { nanos += 16_000_000L; s.frame(nanos); Thread.sleep(10) }
            val first = s.frame(nanos + 1_000_000L)
            nanos += 1_000_000L
            val before = assertNotNull(Pixels.inkBounds(first, background), "the sentence is not on screen at the start")
            assertEquals(1, Pixels.rowGroups(first, background).size, "the whole sentence should be one line at the start")

            var moved = false
            var last = first
            repeat(900) {
                nanos += 33_000_000L
                last = s.frame(nanos)
                if (!Pixels.identical(first, last)) moved = true
            }
            assertTrue(moved, "nothing moved: the subject never travelled toward the object")
            val after = assertNotNull(Pixels.inkBounds(last, background), "the sentence vanished by the end")
            assertTrue(kotlin.math.abs(after.left - before.left) <= 3, "left edge moved ${before.left} -> ${after.left}")
            assertTrue(kotlin.math.abs(after.right - before.right) <= 3, "right edge moved ${before.right} -> ${after.right}")
            assertTrue(kotlin.math.abs(after.top - before.top) <= 3, "top moved ${before.top} -> ${after.top}")
        } finally {
            s.close()
        }
    }

    @Test
    fun theSvoSceneStaysStillUnderRest() {
        val s = scene(height = 160) {
            ConveySvoScene(
                sentence = "The cheetah hunts the gazelle",
                style = TextStyle(color = Color.White, fontSize = 20.sp),
                sceneWidth = sceneWidth.dp,
                motion = ConveyMotionPolicy.Rest,
            )
        }
        try {
            val settled = s.settled()
            assertNotNull(Pixels.inkBounds(settled, background))
            var nanos = 5_000_000_000L
            repeat(120) {
                nanos += 33_000_000L
                assertTrue(Pixels.identical(settled, s.frame(nanos)), "a frame differs from the settled one under Rest")
            }
        } finally {
            s.close()
        }
    }
}
