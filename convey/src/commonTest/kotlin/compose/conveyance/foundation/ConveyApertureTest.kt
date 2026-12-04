package compose.conveyance.foundation

import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** ConveyAperture's rules without a screen: the iris geometry, the words and the state machine. */
class ConveyApertureTest {

    private fun near(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 0.001f, "expected $expected, was $actual")

    private fun state(
        permission: String? = "camera",
        request: (suspend () -> Any?)? = null,
        reason: String? = null,
        opened: MutableList<Any?> = mutableListOf(),
        refused: MutableList<String> = mutableListOf(),
        released: MutableList<Any?> = mutableListOf(),
        escort: (String) -> Boolean = { true },
    ) = ConveyApertureState(
        permission, null, reason, null, request,
        { opened += it }, { why, _ -> refused += why }, {}, escort, { released += it },
    )

    @Test
    fun theBladesLeaveNoOpeningClosedAndAHexagonOfInradiusPinTimesSineWhenTurned() {
        near(0f, conveyApertureOpening(ConveyApertureAngles.Closed))
        near(0f, conveyApertureOpening(-10f))
        near(1.5f * 0.06975647f, conveyApertureOpening(4f))
        assertTrue(conveyApertureOpening(ConveyApertureAngles.Open) > 1.4f, "open clears the box")
    }

    @Test
    fun theAnglesAreTheWebOnes() {
        assertEquals(listOf(0f, 4f, 9f, 92f), listOf(ConveyApertureAngles.Closed, ConveyApertureAngles.Tell, ConveyApertureAngles.Asking, ConveyApertureAngles.Open))
        assertEquals(1.5f, ConveyAperturePin)
    }

    @Test
    fun anApertureIsNamedFromItsPermission() {
        assertEquals("Camera", conveyApertureLabel("camera"))
        assertEquals("Microphone", conveyApertureLabel("microphone"))
        assertEquals("Location", conveyApertureLabel("geolocation"))
        assertEquals("Notifications", conveyApertureLabel("notifications"))
        assertEquals("Access", conveyApertureLabel(null))
        assertEquals("Access", conveyApertureLabel("nfc"))
    }

    @Test
    fun aRefusalSaysWhy() {
        assertEquals("Camera blocked. Allow it in this device's settings", conveyApertureReason("Camera", ConveyPermissionDenied()))
        assertEquals("No camera found", conveyApertureReason("Camera", ConveyPermissionMissing()))
        assertEquals("Camera unavailable", conveyApertureReason("Camera", IllegalStateException("boom")))
    }

    @Test
    fun pressingAClosedApertureAsksAndOpensOnAGrant() = runTest {
        val opened = mutableListOf<Any?>()
        val s = state(request = { "stream" }, opened = opened)
        assertEquals(ConveyAperturePhase.Closed, s.phase)
        s.engage()
        assertEquals(ConveyAperturePhase.Open, s.phase)
        assertEquals("stream", s.value)
        assertEquals(listOf<Any?>("stream"), opened)
        assertEquals("Camera open", s.announcement)
        assertEquals(ConveyApertureAngles.Open, s.pose.angle)
        assertTrue(s.gate.isSatisfied(), "open satisfies the gate")
        assertEquals("camera", s.gate.identity)
    }

    @Test
    fun withNothingToAskPressingJustOpens() = runTest {
        val s = state(request = null)
        s.engage()
        assertEquals(ConveyAperturePhase.Open, s.phase)
    }

    @Test
    fun aDenialShutsItAgainAndSaysWhyWithOneShake() = runTest {
        val refused = mutableListOf<String>()
        val s = state(request = { throw ConveyPermissionDenied() }, refused = refused)
        s.engage()
        assertEquals(ConveyAperturePhase.Refused, s.phase)
        assertEquals("Camera blocked. Allow it in this device's settings", s.reason)
        assertEquals(s.reason, s.announcement)
        assertEquals(1, s.shakes)
        assertEquals(listOf(s.reason), refused)
        assertEquals(ConveyApertureAngles.Closed, s.pose.angle)
        assertFalse(s.gate.isSatisfied())
    }

    @Test
    fun theReasonCanBeOverridden() = runTest {
        val s = state(request = { throw ConveyPermissionDenied() }, reason = "Ask Ada")
        s.engage()
        assertEquals("Ask Ada", s.reason)
    }

    @Test
    fun pressingARefusedApertureSaysTheReasonAgainAndEscorts() = runTest {
        val s = state(request = { throw ConveyPermissionDenied() })
        s.engage()
        val before = s.escorts
        s.engage()
        assertEquals(before + 1, s.escorts)
        assertEquals(s.reason, s.announcement)
        assertEquals(ConveyAperturePhase.Refused, s.phase)
    }

    @Test
    fun theAppCanKeepARefusedPressFromEscorting() {
        val s = state(escort = { false })
        assertFalse(s.mayEscort())
        assertTrue(state().mayEscort())
    }

    @Test
    fun allowingItWhereItLivesAsksAgainAndOpens() = runTest {
        var allowed = false
        val s = state(request = { if (allowed) "stream" else throw ConveyPermissionDenied() })
        s.engage()
        assertEquals(ConveyAperturePhase.Refused, s.phase)
        allowed = true
        s.granted()
        assertEquals(ConveyAperturePhase.Open, s.phase)
        assertEquals("stream", s.value)
    }

    @Test
    fun grantedIsIgnoredWhenNotRefused() = runTest {
        val s = state(request = { "stream" })
        s.granted()
        assertEquals(ConveyAperturePhase.Closed, s.phase)
    }

    @Test
    fun revokingWhileOpenReleasesTheGrantAndRefuses() = runTest {
        val released = mutableListOf<Any?>()
        val s = state(request = { "stream" }, released = released)
        s.engage()
        s.denied()
        assertEquals(ConveyAperturePhase.Refused, s.phase)
        assertEquals(listOf<Any?>("stream"), released)
        assertNotNull(s.reason.takeIf { it.isNotEmpty() })
    }

    @Test
    fun startingDeniedIsRefusedQuietly() {
        val s = state()
        s.startDenied()
        assertEquals(ConveyAperturePhase.Refused, s.phase)
        assertEquals(0, s.shakes)
        assertEquals("", s.announcement)
    }

    @Test
    fun aRefusedApertureGoesBackToClosedWhenThePlatformWillAskAgain() {
        val s = state()
        s.startDenied()
        s.promptable()
        assertEquals(ConveyAperturePhase.Closed, s.phase)
        assertEquals("", s.reason)
    }

    @Test
    fun closingAnOpenApertureMeetsTheBladesAgain() = runTest {
        val s = state(request = { "stream" })
        s.engage()
        s.close()
        assertEquals(ConveyAperturePhase.Closed, s.phase)
        assertEquals(null, s.value)
        assertEquals("Camera closed", s.announcement)
        assertEquals(ConveyApertureAngles.Closed, s.pose.angle)
    }

    @Test
    fun theHoverTellPartsTheBladesAHairOnlyWhileClosedAndNotUnderRest() {
        val s = state()
        s.hover(true, rest = false)
        assertEquals(ConveyApertureAngles.Tell, s.pose.angle)
        assertEquals("tell", s.pose.meaning)
        s.hover(false, rest = false)
        assertEquals(ConveyApertureAngles.Closed, s.pose.angle)
        val resting = state()
        resting.hover(true, rest = true)
        assertEquals(0, resting.pose.serial, "under rest the hover part is skipped")
    }

    @Test
    fun theWordsDescribeWhatPressingDoes() = runTest {
        val s = state(request = { throw ConveyPermissionDenied() })
        assertEquals("Camera. Press to open", s.description())
        s.engage()
        assertEquals("${s.reason}. Press for where to allow it", s.description())
    }
}
