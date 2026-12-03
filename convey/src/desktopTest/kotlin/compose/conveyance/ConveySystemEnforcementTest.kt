package compose.conveyance

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * [ConveySystem]'s enforcement through a real composition. The frame clock is driven by hand
 * (`autoAdvance = false`) so the settling window is exact rather than wall-clock.
 */
@OptIn(ExperimentalTestApi::class)
class ConveySystemEnforcementTest {

    private val settleMillis = ConveyWeightRegistry.SETTLE_MILLIS

    @androidx.compose.runtime.Composable
    private fun HeroicBox() {
        Box(Modifier.size(40.dp).conveyWeight(ConveyWeight.Heroic))
    }

    @Test
    fun aContestThatOutlastsTheSettlingWindowIsReportedOnce() = runComposeUiTest {
        mainClock.autoAdvance = false
        val findings = mutableListOf<String>()
        setContent {
            ConveySystem(onViolation = { findings += it }) {
                Column { HeroicBox(); HeroicBox(); HeroicBox() }
            }
        }
        mainClock.advanceTimeByFrame()

        mainClock.advanceTimeBy(settleMillis / 2)
        assertTrue(findings.isEmpty(), "reported inside the settling window: $findings")

        mainClock.advanceTimeBy(settleMillis)
        assertEquals(1, findings.size, "$findings")
        assertTrue("3 Heroic elements" in findings[0], findings[0])

        mainClock.advanceTimeBy(settleMillis * 3)
        assertEquals(1, findings.size, "one contest must not be reported repeatedly")
    }

    @Test
    fun twoScreensOverlappingForATransitionAreNotReported() = runComposeUiTest {
        mainClock.autoAdvance = false
        val findings = mutableListOf<String>()
        var showSecond by mutableStateOf(true)
        setContent {
            ConveySystem(onViolation = { findings += it }) {
                Column {
                    HeroicBox()
                    if (showSecond) HeroicBox()
                }
            }
        }
        mainClock.advanceTimeByFrame()

        mainClock.advanceTimeBy(300)
        showSecond = false
        mainClock.advanceTimeBy(settleMillis * 3)

        assertTrue(findings.isEmpty(), "a transient overlap is not a finding: $findings")
    }

    @Test
    fun theRegistryAndItsClaimsSurviveTogglingEnforcement() = runComposeUiTest {
        mainClock.autoAdvance = false
        val findings = mutableListOf<String>()
        var enforce by mutableStateOf(false)
        var seen: ConveyWeightRegistry? = null
        var later: ConveyWeightRegistry? = null
        setContent {
            ConveySystem(enforceHierarchy = enforce, onViolation = { findings += it }) {
                val registry = LocalConveyWeightRegistry.current
                if (!enforce) seen = registry else later = registry
                Column { HeroicBox(); HeroicBox() }
            }
        }
        mainClock.advanceTimeByFrame()
        mainClock.advanceTimeBy(settleMillis * 2)
        assertTrue(findings.isEmpty(), "enforcement is off: $findings")

        enforce = true
        mainClock.advanceTimeBy(settleMillis)

        assertSame(assertNotNull(seen), later, "toggling enforcement must keep the same registry")
        assertEquals(2, seen!!.heroicCount, "the claims must still be counted")
    }

    @Test
    fun theDefaultSystemNeverThrowsOnAContest() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent { ConveySystem { Column { HeroicBox(); HeroicBox() } } }
        mainClock.advanceTimeByFrame()

        mainClock.advanceTimeBy(settleMillis * 2)
    }

    @Test
    fun employmentFindingsReachTheSystemsHandler() = runComposeUiTest {
        mainClock.autoAdvance = false
        val findings = mutableListOf<String>()
        setContent {
            ConveySystem(onViolation = { findings += it }) {
                Box(Modifier.size(10.dp).conveyEmployment(ConveyJob.Report))
                Box(Modifier.size(10.dp).conveyEmployment(ambient = true))
            }
        }
        mainClock.advanceTimeByFrame()

        assertEquals(1, findings.size, "$findings")
        assertTrue("earns only 1 job(s)" in findings[0], findings[0])
    }

    @Test
    fun aSurfaceOutsideAnySystemTracksNothingAndSaysNothing() = runComposeUiTest {
        mainClock.autoAdvance = false
        setContent { Column { HeroicBox(); HeroicBox(); Box(Modifier.conveyEmployment()) } }
        mainClock.advanceTimeByFrame()

        mainClock.advanceTimeBy(settleMillis * 2)
    }
}
