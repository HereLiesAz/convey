package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyPracticeRegistry
import compose.conveyance.ConveySystem
import compose.conveyance.LocalConveyPracticeRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What an act did, shown between the offer that did it and the element it names. */
@OptIn(ExperimentalTestApi::class)
class ConveyActStageDesktopTest {

    private val outbox = ElementId("outbox")
    private val send = Act.send("mail.send", SubjectId("m"), outbox)
    private var phase by mutableStateOf(ConveyOfferPhase.Invite)
    private lateinit var stage: ConveyActStageState
    private lateinit var practice: ConveyPracticeRegistry

    @Composable
    private fun Screen(policy: ConveyMotionPolicy, staged: Boolean = true, targeted: Boolean = true) {
        ConveySystem(motionPolicy = policy) {
            stage = assertNotNull(LocalConveyActStage.current)
            practice = LocalConveyPracticeRegistry.current
            val body: @Composable () -> Unit = {
                Box(Modifier.size(400.dp)) {
                    if (targeted) Box(Modifier.align(Alignment.TopEnd).size(40.dp).conveyActTarget(outbox))
                    ConveyOffer(
                        act = send,
                        purpose = "Send",
                        phase = phase,
                        onInvoke = { phase = ConveyOfferPhase.Progress },
                        modifier = Modifier.align(Alignment.BottomStart).testTag("offer"),
                    ) { Text("Send") }
                }
            }
            if (staged) ConveyActStage { body() } else body()
        }
    }

    @Test
    fun nothingFliesUntilTheActHasSucceededThenItLands() = runComposeUiTest {
        setContent { Screen(ConveyMotionPolicy.Full) }
        onNodeWithTag("offer").performClick()
        waitForIdle()
        assertEquals(1, practice.operationCount(send.id))
        assertTrue(!stage.inFlight && stage.landings.isEmpty(), "still working: nothing has been sent")

        mainClock.autoAdvance = false
        phase = ConveyOfferPhase.Success
        mainClock.advanceTimeBy(64)
        assertTrue(stage.inFlight)
        assertTrue(stage.landings.isEmpty(), "on its way")
        mainClock.autoAdvance = true
        waitForIdle()
        assertTrue(!stage.inFlight)
        assertEquals(setOf("outbox"), stage.landings.keys.toSet())
    }

    @Test
    fun underRestItIsShownWhereItWentWithoutTravelling() = runComposeUiTest {
        setContent { Screen(ConveyMotionPolicy.Rest) }
        mainClock.autoAdvance = false
        phase = ConveyOfferPhase.Success
        mainClock.advanceTimeBy(64)
        assertTrue(!stage.inFlight)
        assertEquals(setOf("outbox"), stage.landings.keys.toSet())
    }

    @Test
    fun withoutAStageTheTargetStillShowsIt() = runComposeUiTest {
        setContent { Screen(ConveyMotionPolicy.Full, staged = false) }
        phase = ConveyOfferPhase.Success
        waitForIdle()
        assertEquals(setOf("outbox"), stage.landings.keys.toSet())
    }

    @Test
    fun anActWithNowhereOnScreenToGoPointsNowhere() = runComposeUiTest {
        setContent { Screen(ConveyMotionPolicy.Full, targeted = false) }
        phase = ConveyOfferPhase.Success
        waitForIdle()
        assertTrue(!stage.inFlight && stage.landings.isEmpty())
    }

    @Test
    fun whatAnActOpensGrowsOutOfItsOffer() = runComposeUiTest {
        val reveal = Act.reveal("mail.details", ElementId("details"))
        var origins: ConveyOriginRegistry? = null
        var open by mutableStateOf(false)
        setContent {
            ConveySystem {
                origins = LocalConveyOriginRegistry.current
                Box(Modifier.size(300.dp)) {
                    ConveyOffer(act = reveal, purpose = "Show details", phase = ConveyOfferPhase.Invite, onInvoke = { open = true }, modifier = Modifier.testTag("offer")) { Text("Details") }
                    ConveyOffer(act = send, purpose = "Send", phase = ConveyOfferPhase.Invite, onInvoke = {}, modifier = Modifier.align(Alignment.BottomEnd)) { Text("Send") }
                    if (open) ConveyEnter(act = reveal) { Box(Modifier.size(200.dp).testTag("details")) }
                }
            }
        }
        onNodeWithTag("offer").performClick()
        waitForIdle()
        onNodeWithTag("details").assertExists()
        assertNotNull(origins?.boundsFor(reveal.id))
        assertNull(origins?.boundsFor(send.id), "a send opens nothing")
    }

    @Test
    fun onlyAnActThatOpensSomethingCanBeEntered() = runComposeUiTest {
        assertFailsWith<IllegalArgumentException> {
            setContent { ConveyEnter(act = send) { Text("x") } }
            waitForIdle()
        }
    }

    @Test
    fun aTargetHandedOverInACrossfadeIsNotForgotten() {
        val state = ConveyActStageState()
        val old = Any()
        val new = Any()
        state.placeTarget("outbox", old, Rect(0f, 0f, 10f, 10f))
        state.placeTarget("outbox", new, Rect(0f, 0f, 20f, 20f))
        state.removeTarget("outbox", old)
        assertEquals(20f, state.boundsOf(outbox)?.width)
        state.removeTarget("outbox", new)
        assertNull(state.boundsOf(outbox))
    }

    @Test
    fun aTargetCarriedTwiceStaysWithWhoeverIsLeft() {
        val state = ConveyActStageState()
        val old = Any()
        val new = Any()
        val id = com.hereliesaz.conveyance.ElementId("outbox")
        state.placeTarget("outbox", old, Rect(0f, 0f, 10f, 10f))
        state.placeTarget("outbox", new, Rect(0f, 0f, 20f, 20f))
        state.placeTarget("outbox", old, Rect(0f, 0f, 11f, 11f))
        assertEquals(20f, state.boundsOf(id)?.width, "being laid out again does not take the name back")
        state.removeTarget("outbox", new)
        assertEquals(11f, state.boundsOf(id)?.width)
        state.removeTarget("outbox", old)
        assertEquals(null, state.boundsOf(id))
    }

    @Test
    fun aTargetScrolledOutOfSightIsNotFlownTo() {
        val state = ConveyActStageState().apply { stages = 1 }
        state.placeTarget("outbox", Any(), Rect.Zero)
        state.play(send, Rect(0f, 0f, 10f, 10f), RectangleShape, Color.Red, ConveyMotionPolicy.Full)
        assertTrue(!state.inFlight && state.landings.isEmpty())
    }
}
