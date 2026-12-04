package compose.conveyance.foundation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyResolvedWeightKey
import compose.conveyance.ConveySystem
import compose.conveyance.ConveyWeight
import compose.conveyance.ConveyWeightRegistry
import compose.conveyance.LocalConveyResolvedWeight
import compose.conveyance.conveyWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `emphasis.declared-vs-resolved`: a component presents the level the outline resolved, never the
 * declaration. Presentation here is what the component hands on about emphasis: the
 * [LocalConveyResolvedWeight] its content reads and the [ConveyResolvedWeightKey] it publishes.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyResolvedEmphasisTest {

    @Composable
    private fun Contender() {
        Box(Modifier.size(40.dp).conveyWeight(ConveyWeight.Heroic))
    }

    @Test
    fun aDemotedOfferPresentsTheDemotedLevelAndIsRestoredWhenTheContenderLeaves() = runComposeUiTest {
        val findings = mutableListOf<String>()
        var contender by mutableStateOf(false)
        var seenByContent: ConveyWeight? = null
        setContent {
            ConveySystem(onViolation = { findings += it }) {
                Column {
                    ConveyOffer(
                        purpose = "Complete the purchase",
                        phase = ConveyOfferPhase.Invite,
                        onInvoke = {},
                        weight = ConveyWeight.Heroic,
                        modifier = Modifier.testTag("offer"),
                    ) {
                        seenByContent = LocalConveyResolvedWeight.current
                        Text("Buy")
                    }
                    if (contender) Contender()
                }
            }
        }

        fun published() = onNodeWithTag("offer").fetchSemanticsNode().config.getOrNull(ConveyResolvedWeightKey)

        waitForIdle()
        assertEquals(ConveyWeight.Heroic, published(), "alone, the offer presents its declaration")
        assertEquals(ConveyWeight.Heroic, seenByContent)

        contender = true
        waitForIdle()
        assertEquals(ConveyWeight.Primary, published(), "a second visible Heroic demotes the offer one rung")
        assertEquals(ConveyWeight.Primary, seenByContent, "content must read the resolved level")
        // Let the contest outlast the settling window so it is reported.
        mainClock.advanceTimeBy(ConveyWeightRegistry.SETTLE_MILLIS * 2)
        assertEquals(ConveyWeight.Primary, published(), "still demoted while the contest lasts")

        contender = false
        waitForIdle()
        assertEquals(ConveyWeight.Heroic, published(), "the declaration is restored when the contender leaves")
        assertEquals(ConveyWeight.Heroic, seenByContent)
        // Reporting is unchanged: the offer's own claim is one of the two Heroics in that contest.
        val contests = findings.filter { "HeroOfTheHill" in it }
        assertEquals(1, contests.size, "$findings")
        assertTrue("2 Heroic elements" in contests[0], contests[0])
    }

    @Test
    fun anOfferOutsideAnySystemPresentsItsDeclaration() = runComposeUiTest {
        var seenByContent: ConveyWeight? = null
        setContent {
            ConveyOffer(
                purpose = "Send the invoice",
                phase = ConveyOfferPhase.Invite,
                onInvoke = {},
                weight = ConveyWeight.Primary,
                modifier = Modifier.testTag("offer"),
            ) {
                seenByContent = LocalConveyResolvedWeight.current
                Text("Send")
            }
        }

        waitForIdle()
        assertEquals(ConveyWeight.Primary, onNodeWithTag("offer").fetchSemanticsNode().config.getOrNull(ConveyResolvedWeightKey))
        assertEquals(ConveyWeight.Primary, seenByContent)
    }

    @Test
    fun aCardPresentsTheResolvedLevelNotItsDeclaration() = runComposeUiTest {
        var contender by mutableStateOf(false)
        var seenByContent: ConveyWeight? = null
        setContent {
            ConveySystem(onViolation = {}) {
                Column {
                    ConveyCard(
                        modifier = Modifier.testTag("card"),
                        weight = ConveyWeight.Secondary,
                    ) {
                        seenByContent = LocalConveyResolvedWeight.current
                        Text("Studio notes")
                    }
                    Contender()
                    if (contender) Contender()
                }
            }
        }

        fun published() = onNodeWithTag("card").fetchSemanticsNode().config.getOrNull(ConveyResolvedWeightKey)

        waitForIdle()
        assertEquals(ConveyWeight.Secondary, published())
        assertEquals(ConveyWeight.Secondary, seenByContent)

        contender = true
        waitForIdle()
        assertEquals(ConveyWeight.Tertiary, published(), "every level resolves one rung lower during a contest")
        assertEquals(ConveyWeight.Tertiary, seenByContent)

        contender = false
        waitForIdle()
        assertEquals(ConveyWeight.Secondary, published())
        assertEquals(ConveyWeight.Secondary, seenByContent)
    }

    @Test
    fun anExpressiveBadgePresentsTheResolvedLevelAndIsRestoredWhenTheContenderLeaves() = runComposeUiTest {
        var contender by mutableStateOf(false)
        setContent {
            ConveySystem(onViolation = {}) {
                Column {
                    ConveyExpressiveBadge(
                        label = "New",
                        shapeName = "circle",
                        weight = ConveyWeight.Heroic,
                        modifier = Modifier.testTag("badge"),
                    )
                    if (contender) Contender()
                }
            }
        }

        fun published() = onNodeWithTag("badge").fetchSemanticsNode().config.getOrNull(ConveyResolvedWeightKey)

        waitForIdle()
        assertEquals(ConveyWeight.Heroic, published())
        contender = true
        waitForIdle()
        assertEquals(ConveyWeight.Primary, published(), "a second visible Heroic demotes the badge one rung")
        contender = false
        waitForIdle()
        assertEquals(ConveyWeight.Heroic, published(), "restored when the contender leaves")
    }
}
