package compose.conveyance

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConveyMorphRenderTest {

    private fun inkOnContainer(container: Color, content: Color = Color.Unspecified): Int {
        val scene = ImageComposeScene(width = 160, height = 100, density = Density(1f)) {
            Box(Modifier.fillMaxSize()) {
                ConveyMorph(
                    shape = RectangleShape,
                    color = container,
                    contentColor = content,
                    modifier = Modifier.size(120.dp, 60.dp),
                ) { Text("MMMM") }
            }
        }
        try {
            val image = scene.settled().getSubimage(0, 0, 120, 60)
            return Pixels.inkCount(image, container.toArgb())
        } finally {
            scene.close()
        }
    }

    @Test
    fun defaultContentIsVisibleOnALightContainer() {
        assertTrue(inkOnContainer(Color.White) > 30, "content took the container's own color and vanished")
    }

    @Test
    fun defaultContentIsVisibleOnADarkContainer() {
        assertTrue(inkOnContainer(Color.Black) > 30, "content took the container's own color and vanished")
    }

    @Test
    fun anExplicitContentColorStillWins() {
        assertTrue(inkOnContainer(Color.White, content = Color.Red) > 30)
        assertEquals(0, inkOnContainer(Color.White, content = Color.White), "same color as the container is invisible by request")
    }
}
