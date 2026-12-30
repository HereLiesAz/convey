package compose.conveyance.foundation

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import compose.conveyance.ConveyEmploymentRegistry
import compose.conveyance.ConveyJob
import compose.conveyance.LocalConveyEmploymentRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `employment.four-jobs`: Invite, Locate, Identify and Receive are derived, so a component credits
 * them through `conveyEmploymentOf(declared, derived, ambient)` and never in its declared set,
 * where they would credit nothing and be reported.
 */
@OptIn(ExperimentalTestApi::class)
class ConveyDerivedJobsDesktopTest {

    @Test
    fun tellNoticeAndTabsCreditDerivedJobsAndReportNothing() = runComposeUiTest {
        val findings = mutableListOf<String>()
        val registry = ConveyEmploymentRegistry(onViolation = { findings += it })
        setContent {
            CompositionLocalProvider(LocalConveyEmploymentRegistry provides registry) {
                Column {
                    ConveyTell(practiceKey = "tell") { Text("Swipe") }
                    ConveyNotice(state = ConveyState.Blocked, labels = ConveyLabels(blocked = "Offline"))
                    ConveyTabs(
                        tabs = listOf(ConveyTabItem("One"), ConveyTabItem("Two")),
                        selectedIndex = 0,
                        onSelect = {},
                    ) { Text("Panel") }
                }
            }
        }
        waitForIdle()

        assertEquals(emptyList(), findings, "declaring only what the library cannot see reports nothing")
        val credited = registry.creditedByElement().values.toList()
        val tell = setOf(ConveyJob.Confirm, ConveyJob.Report, ConveyJob.Invite, ConveyJob.Locate)
        val notice = setOf(ConveyJob.Report, ConveyJob.Warn, ConveyJob.Confirm, ConveyJob.Invite)
        val tabs = setOf(ConveyJob.Navigate, ConveyJob.Group, ConveyJob.Report, ConveyJob.Locate, ConveyJob.Invite)
        for (expected in listOf(tell, notice, tabs)) {
            assertTrue(expected in credited, "expected exactly $expected among $credited")
            assertTrue(expected.size >= 4)
        }
    }
}
