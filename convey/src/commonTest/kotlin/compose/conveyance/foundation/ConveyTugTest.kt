package compose.conveyance.foundation

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals

class ConveyTugTest {

    @Test
    fun tugOffsetPullsDependentTowardSourceAndCapsDisplacement() {
        val dep = Offset(0f, 0f)
        val src = Offset(100f, 0f)

        assertEquals(Offset.Zero, conveyTugOffset(dep, src, tension = 0f, maxDisplacementPx = 16f))
        val half = conveyTugOffset(dep, src, tension = 0.5f, maxDisplacementPx = 16f)
        assertEquals(8f, half.x, 0.01f)
        assertEquals(0f, half.y, 0.01f)

        val close = conveyTugOffset(Offset(0f, 0f), Offset(20f, 0f), tension = 1f, maxDisplacementPx = 16f)
        assertEquals(5f, close.x, 0.01f)
    }

    @Test
    fun tugImportsThreadLinksAsSingleRelationalGraph() {
        val threadLinks = listOf(
            ConveyThreadLink("proj.1", "hook.1", "owns"),
            ConveyThreadLink("proj.1", "key.1", "owns"),
        )
        val tug = ConveyTugState()
        tug.importThreadLinks(threadLinks) { id ->
            if (id == "hook.1") "Billing webhook" else "Auth key"
        }

        val deps = tug.dependentsOf("proj.1").sortedBy { it.label }
        assertEquals(2, deps.size)
        assertEquals(
            "Affects 2 items (1 off screen): Auth key, Billing webhook",
            conveyTugAnnouncement(deps.take(1), deps.drop(1)),
        )
    }
}
