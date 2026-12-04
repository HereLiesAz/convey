package compose.conveyance.foundation

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyEmploymentRegistry
import compose.conveyance.ConveyGrammar
import compose.conveyance.ConveyJob
import compose.conveyance.ConveyMotionPolicy
import compose.conveyance.ConveyMotionPolicyProvider
import compose.conveyance.ConveySystem
import compose.conveyance.LocalConveyEmploymentRegistry
import compose.conveyance.frame
import compose.conveyance.ConveyWeight
import compose.conveyance.conveyWeight
import compose.conveyance.settled
import compose.conveyance.tokens.ConveyColor
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Composed regression checks for the known bugs cleared together (see `ConveyKnownBugsTest`). */
@OptIn(ExperimentalTestApi::class)
class ConveyKnownBugsDesktopTest {

    @Test
    fun theNavigationBarIsAGroupOfTabsThatSaysWhichIsSelected() = runComposeUiTest {
        setContent {
            ConveyNavigationBar(
                destinations = listOf("Inbox", "Sent"),
                selected = "Sent",
                onSelect = {},
                icon = { _, _ -> },
                label = { dest, _ -> Text(dest) },
            )
        }
        val tabs = onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
        assertEquals(2, tabs.fetchSemanticsNodes().size, "every destination is a tab")
        onNodeWithText("Sent", useUnmergedTree = false).assertIsSelected()
        onNodeWithText("Inbox", useUnmergedTree = false).assertIsNotSelected()
    }

    /** The centre pixel of a 96dp heroic expressive offer, with or without a second Heroic on screen. */
    private fun offerFill(contender: Boolean): Int {
        val scene = ImageComposeScene(width = 200, height = 200, density = Density(1f)) {
            ConveySystem(onViolation = {}) {
                Column {
                    ConveyExpressiveOffer(
                        purpose = "Send",
                        phase = ConveyOfferPhase.Invite,
                        onInvoke = {},
                        weight = ConveyWeight.Heroic,
                        modifier = Modifier.size(96.dp),
                    ) { }
                    if (contender) Box(Modifier.size(40.dp).conveyWeight(ConveyWeight.Heroic))
                }
            }
        }
        try {
            return scene.settled().getRGB(48, 48)
        } finally {
            scene.close()
        }
    }

    private fun near(argb: Int, color: Color): Boolean {
        val want = color.toArgb()
        return listOf(16, 8, 0).all { shift -> abs(((argb shr shift) and 0xFF) - ((want shr shift) and 0xFF)) <= 6 }
    }

    @Test
    fun anExpressiveOfferPaintsTheWeightItResolvesToNotTheOneItDeclared() {
        val alone = offerFill(contender = false)
        assertTrue(near(alone, ConveyColor.containerFor(ConveyWeight.Heroic)), "alone it paints Heroic: ${Integer.toHexString(alone)}")
        val demoted = offerFill(contender = true)
        assertTrue(
            near(demoted, ConveyColor.containerFor(ConveyWeight.Primary)),
            "a second Heroic demotes it, and it repaints one rung down: ${Integer.toHexString(demoted)}",
        )
    }

    /** The centre pixel of a 96dp heroic expressive badge, with or without a second Heroic on screen. */
    private fun badgeFill(contender: Boolean, system: Boolean = true): Int {
        val scene = ImageComposeScene(width = 200, height = 200, density = Density(1f)) {
            val body = @androidx.compose.runtime.Composable {
                Column {
                    ConveyExpressiveBadge(label = "", shapeName = "circle", weight = ConveyWeight.Heroic, size = 96.dp)
                    if (contender) Box(Modifier.size(40.dp).conveyWeight(ConveyWeight.Heroic))
                }
            }
            if (system) ConveySystem(onViolation = {}) { body() } else body()
        }
        try {
            return scene.settled().getRGB(48, 48)
        } finally {
            scene.close()
        }
    }

    @Test
    fun anExpressiveBadgePaintsTheWeightItResolvesToNotTheOneItDeclared() {
        val alone = badgeFill(contender = false)
        assertTrue(near(alone, ConveyColor.containerFor(ConveyWeight.Heroic)), "alone it paints Heroic: ${Integer.toHexString(alone)}")
        val demoted = badgeFill(contender = true)
        assertTrue(
            near(demoted, ConveyColor.containerFor(ConveyWeight.Primary)),
            "a second Heroic demotes it, and it repaints one rung down: ${Integer.toHexString(demoted)}",
        )
        val outside = badgeFill(contender = false, system = false)
        assertTrue(near(outside, ConveyColor.containerFor(ConveyWeight.Heroic)), "outside a system it paints its declaration")
    }

    @Test
    fun aSelectedDestinationThatIsNotListedFallsBackToTheFirstForTheIndicatorAndForAssistiveTechnology() = runComposeUiTest {
        setContent {
            ConveyNavigationBar(
                destinations = listOf("Inbox", "Sent"),
                selected = "Drafts",
                onSelect = {},
                icon = { _, _ -> },
                label = { dest, _ -> Text(dest) },
            )
        }
        onNodeWithText("Inbox", useUnmergedTree = false).assertIsSelected()
        onNodeWithText("Sent", useUnmergedTree = false).assertIsNotSelected()
    }

    /** Runs [playRefuseShake] for real on the frame clock and reports whether it has finished after [millis]. */
    private fun shakeDoneAfter(grammar: ConveyGrammar, millis: Long): Boolean {
        var done = false
        runComposeUiTest {
            mainClock.autoAdvance = false
            setContent {
                val shake = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    shake.playRefuseShake(grammar, 6f)
                    done = true
                }
            }
            mainClock.advanceTimeBy(millis)
        }
        return done
    }

    @Test
    fun aRefusalShakesForTheGrammarsRefuseDurationAndAReducedGrammarDoesNotShake() {
        // The old hand-timed shake lasted 160 ms; the default `refuse` is 260 ms.
        assertFalse(shakeDoneAfter(ConveyGrammar.Default, 220), "the shake ended before the grammar's 260 ms refuse")
        assertTrue(shakeDoneAfter(ConveyGrammar.Default, 360), "the shake outlasted the grammar's 260 ms refuse")
        assertTrue(shakeDoneAfter(ConveyGrammar.Default.reduced(), 48), "a reduced grammar's refuse is a snap: nothing to wait for")
    }

    /** Frames of a white box under an indeterminate [conveyYield] (400 ms period, red fill) on black, at [atMillis]. */
    private fun yieldFrames(policy: ConveyMotionPolicy, atMillis: List<Long>): List<BufferedImage> {
        val scene = ImageComposeScene(width = 100, height = 40, density = Density(1f)) {
            ConveyMotionPolicyProvider(policy) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .conveyYield(ConveyYield.Indeterminate(400), fillColor = Color.Red)
                            .background(Color.White),
                    )
                }
            }
        }
        try {
            val out = mutableListOf<BufferedImage>()
            var t = 0L
            for (at in atMillis.sorted()) {
                // Every frame in between, so each step of the effect gets its frames.
                while (t < at) {
                    t += 16
                    scene.render(t * 1_000_000L)
                }
                out += scene.frame(at * 1_000_000L)
            }
            return out
        } finally {
            scene.close()
        }
    }

    private fun isRestingTint(argb: Int): Boolean {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        return r > 200 && g in 90..170 // red at half strength over white
    }

    @Test
    fun anIndeterminateYieldDoesNotMoveUnderRest() {
        val (early, late) = yieldFrames(ConveyMotionPolicy.Rest, listOf(64, 1500))
        assertTrue(compose.conveyance.Pixels.identical(early, late), "nothing may move under Rest")
        assertTrue(isRestingTint(early.getRGB(50, 20)), "it rests on the working tint: ${Integer.toHexString(early.getRGB(50, 20))}")
        assertTrue(isRestingTint(early.getRGB(0, 0)), "no compression under Rest: the corner is the element, not the black behind it")
    }

    @Test
    fun anIndeterminateYieldPlaysOnePassUnderEconomyAndThenRests() {
        val (a, b) = yieldFrames(ConveyMotionPolicy.Economy, listOf(1200, 2400))
        assertTrue(compose.conveyance.Pixels.identical(a, b), "Economy plays one pass and then holds still")
        assertTrue(isRestingTint(a.getRGB(50, 20)), Integer.toHexString(a.getRGB(50, 20)))
    }

    @Test
    fun anIndeterminateYieldKeepsLoopingUnderFullMotion() {
        val frames = yieldFrames(ConveyMotionPolicy.Full, listOf(1200, 1300, 1400, 1500))
        assertTrue(frames.zipWithNext().any { (x, y) -> !compose.conveyance.Pixels.identical(x, y) }, "Full loops until the state changes")
    }

    @Test
    fun aComposedOfferCreditsItsOwnJobsAndNothingByHand() = runComposeUiTest {
        val findings = mutableListOf<String>()
        val registry = ConveyEmploymentRegistry(onViolation = { findings += it })
        setContent {
            CompositionLocalProvider(LocalConveyEmploymentRegistry provides registry) {
                Column {
                    ConveyOffer(purpose = "Send", phase = ConveyOfferPhase.Invite, onInvoke = {}) { }
                    ConveyOffer(purpose = "Upload", phase = ConveyOfferPhase.Invite, onInvoke = {}, onInterrupt = {}) { }
                }
            }
        }
        waitForIdle()
        val base = setOf(ConveyJob.Progress, ConveyJob.Report, ConveyJob.Confirm, ConveyJob.Warn, ConveyJob.Invite)
        val credited = registry.creditedByElement().values.toList()
        assertTrue(base in credited, "a plain offer earns exactly $base: $credited")
        assertTrue(base + ConveyJob.Interrupt in credited, "an interruptible offer also earns Interrupt: $credited")
        assertEquals(emptyList(), findings)
    }

    @Test
    fun anOriginOutlivesTheElementThatMarkedIt() = runComposeUiTest {
        val registry = ConveyOriginRegistry()
        val shown = mutableStateOf(true)
        setContent {
            if (shown.value) Box(Modifier.size(20.dp).conveyOrigin("row", registry))
        }
        waitForIdle()
        val bounds = assertNotNull(registry.boundsFor("row"), "a laid-out origin is recorded")
        shown.value = false
        waitForIdle()
        assertEquals<Rect?>(bounds, registry.boundsFor("row"), "the row a detail grew from is usually gone by then; its origin must stay")
    }

    @Test
    fun anEntranceUnderWayFinishesAtOnceWhenThePolicyTurnsToRest() {
        val registry = ConveyOriginRegistry()
        registry.register("detail", Rect(0f, 0f, 10f, 10f))
        val policy = mutableStateOf(ConveyMotionPolicy.Full)
        val scene = ImageComposeScene(width = 300, height = 300, density = Density(1f)) {
            ConveyMotionPolicyProvider(policy.value) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    ConveyEnter(key = "detail", registry = registry) {
                        Box(Modifier.size(200.dp).background(Color.White))
                    }
                }
            }
        }
        try {
            var t = 0L
            fun width(untilMillis: Long): Int {
                while (t < untilMillis) {
                    t += 16
                    scene.render(t * 1_000_000L)
                }
                val box = compose.conveyance.Pixels.inkBounds(scene.frame(t * 1_000_000L), Color.Black.toArgb())
                return box?.width ?: 0
            }
            val growing = width(64)
            assertTrue(growing in 1..195, "precondition: the entrance is still growing ($growing px)")

            policy.value = ConveyMotionPolicy.Rest
            val rested = width(t + 32)
            assertTrue(rested >= 199, "under Rest the destination is simply there ($rested px)")

            policy.value = ConveyMotionPolicy.Full
            val after = width(t + 48)
            assertTrue(after >= 199, "a policy change alone does not replay a finished entrance ($after px)")
        } finally {
            scene.close()
        }
    }
}
