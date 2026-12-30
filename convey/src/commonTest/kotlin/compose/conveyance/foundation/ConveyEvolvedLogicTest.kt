package compose.conveyance.foundation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import compose.conveyance.ConveyDensity
import compose.conveyance.ConveyShapeSet
import compose.conveyance.ConveyStyle
import compose.conveyance.ConveyTone
import compose.conveyance.tokens.ConveyColor
import compose.conveyance.tokens.ConveyShape
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pure decisions behind the eight evolved elements (Offer, Chip, Switch, Segmented, Badge, Card, ListItem, Avatar). */
class ConveyEvolvedLogicTest {

    private val hue = ConveyTone.Accent(Color(0xFF00AA88), Color(0xFF001111))

    // ── shared ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun aPressActsRefusesOrIsIgnoredByState() {
        for (s in listOf(ConveyState.Rest, ConveyState.Focused, ConveyState.Selected, ConveyState.Pressed)) {
            assertEquals(EvolvedPress.Act, evolvedPress(s), "$s")
        }
        assertEquals(EvolvedPress.Refuse, evolvedPress(ConveyState.Blocked))
        for (s in listOf(ConveyState.Yielding, ConveyState.Settled, ConveyState.Refused, ConveyState.Residue)) {
            assertEquals(EvolvedPress.Ignore, evolvedPress(s), "$s")
        }
    }

    @Test
    fun stateLabelsAreReasonsNeverTheRestLabel() {
        val labels = ConveyLabels(rest = "Send", blocked = "Add a recipient", yielding = "Sending", settled = "Sent", residue = "Archived")
        assertNull(evolvedStateLabel(ConveyState.Rest, labels))
        assertNull(evolvedStateLabel(ConveyState.Selected, labels))
        assertEquals("Add a recipient", evolvedStateLabel(ConveyState.Blocked, labels))
        assertEquals("Add a recipient", evolvedStateLabel(ConveyState.Refused, labels), "refused falls back to blocked")
        assertEquals("Sending", evolvedStateLabel(ConveyState.Yielding, labels))
        assertEquals("Sent", evolvedStateLabel(ConveyState.Settled, labels))
        assertEquals("Archived", evolvedStateLabel(ConveyState.Residue, labels))
        assertNull(evolvedStateLabel(ConveyState.Blocked, ConveyLabels(rest = "Send")), "no blocked label: absent, not the rest label")
    }

    @Test
    fun theDescriptionAppendsTheReasonOnlyWhenThereIsOne() {
        val labels = ConveyLabels(blocked = "Add a recipient")
        assertEquals("ready", describeEvolvedState("ready", ConveyState.Rest, labels))
        assertEquals("ready, Add a recipient", describeEvolvedState("ready", ConveyState.Blocked, labels))
        assertEquals("ready", describeEvolvedState("ready", ConveyState.Yielding, labels))
        assertEquals("Add a recipient", describeEvolvedState("", ConveyState.Blocked, labels))
    }

    @Test
    fun anExplicitColourAlwaysWinsAndTheLegacyDefaultFollowsTheToneOnlyWhenAHue() {
        val legacy = ConveyColor.SecondaryContainer
        val mono = ConveyStyle()
        val hued = ConveyStyle(tone = hue)
        val explicit = Color.Red
        assertEquals(explicit, resolveToneColor(explicit, legacy, hued) { it.accent })
        assertEquals(legacy, resolveToneColor(legacy, legacy, mono) { it.accent }, "default style changes nothing")
        assertEquals(hue.accent, resolveToneColor(legacy, legacy, hued) { it.accent })
        assertEquals(hue.onAccent, resolveToneColor(legacy, legacy, hued) { it.onAccent })
    }

    @Test
    fun forcingTheToneUsesMonoInversionToo() {
        val legacy = ConveyColor.SecondaryContainer
        assertEquals(ConveyTone.Mono.accent, resolveToneColor(legacy, legacy, ConveyStyle(), forceTone = true) { it.accent })
        assertEquals(Color.Red, resolveToneColor(Color.Red, legacy, ConveyStyle(), forceTone = true) { it.accent })
    }

    @Test
    fun aShapeFollowsTheFamilyOnlyWhenLeftAtItsLegacyDefaultAndTheFamilyIsNotPill() {
        val legacy = ConveyShape.Medium
        assertEquals(legacy, resolveShape(legacy, legacy, ConveyStyle()) { it.surface })
        assertEquals(ConveyShape.Large, resolveShape(legacy, legacy, ConveyStyle(shape = ConveyShapeSet.Soft)) { it.surface })
        assertEquals(ConveyShape.Squircle, resolveShape(legacy, legacy, ConveyStyle(shape = ConveyShapeSet.Organic)) { it.control })
        assertEquals(ConveyShape.Small, resolveShape(ConveyShape.Small, legacy, ConveyStyle(shape = ConveyShapeSet.Soft)) { it.surface })
        assertEquals(ConveyShape.None, resolveShape(legacy, legacy, ConveyStyle(shape = ConveyShapeSet.Rectangle)) { it.surface })
        assertEquals(ConveyShape.None, resolveShape(legacy, legacy, ConveyStyle(shape = ConveyShapeSet.Rectangle)) { it.control })
    }

    @Test
    fun theDrawnHeightIsNaturalAtComfortableAndNeverBelowTheTouchTarget() {
        assertNull(evolvedControlHeight(ConveyStyle(), null))
        assertEquals(30.dp, evolvedControlHeight(ConveyStyle(density = ConveyDensity.Compact), 30.dp))
        assertEquals(48.dp, evolvedControlHeight(ConveyStyle(density = ConveyDensity.Compact), null), "44 is raised to 48")
        assertEquals(64.dp, evolvedControlHeight(ConveyStyle(density = ConveyDensity.Spacious), null))
    }

    // ── Offer ────────────────────────────────────────────────────────────────────────────────

    private fun press(
        phase: ConveyOfferPhase,
        state: ConveyState = ConveyState.Rest,
        canInterrupt: Boolean = false,
        gate: Boolean = true,
    ) = offerPress(phase, state, canInterrupt, gate)

    @Test
    fun anOfferKeepsItsPhaseRules() {
        assertEquals(OfferPress.Invoke, press(ConveyOfferPhase.Invite))
        assertEquals(OfferPress.Invoke, press(ConveyOfferPhase.Failure))
        assertEquals(OfferPress.Refuse, press(ConveyOfferPhase.Invite, gate = false))
        assertEquals(OfferPress.Interrupt, press(ConveyOfferPhase.Progress, canInterrupt = true))
        assertEquals(OfferPress.Ignore, press(ConveyOfferPhase.Progress))
        assertEquals(OfferPress.Ignore, press(ConveyOfferPhase.Success))
        assertEquals(OfferPress.Invoke, press(ConveyOfferPhase.Interrupted), "an interrupted act can be started again")
        assertEquals(OfferPress.Refuse, press(ConveyOfferPhase.Interrupted, gate = false))
    }

    @Test
    fun aBlockedOfferRefusesEvenWithASatisfiedGate() {
        assertEquals(OfferPress.Refuse, press(ConveyOfferPhase.Invite, ConveyState.Blocked))
        assertEquals(OfferPress.Refuse, press(ConveyOfferPhase.Failure, ConveyState.Blocked))
    }

    @Test
    fun aYieldingOfferIsWorkingWhateverItsPhaseSays() {
        assertEquals(OfferPress.Interrupt, press(ConveyOfferPhase.Invite, ConveyState.Yielding, canInterrupt = true))
        assertEquals(OfferPress.Ignore, press(ConveyOfferPhase.Invite, ConveyState.Yielding))
    }

    @Test
    fun aTransientStateIgnoresPresses() {
        assertEquals(OfferPress.Ignore, press(ConveyOfferPhase.Invite, ConveyState.Refused))
        assertEquals(OfferPress.Ignore, press(ConveyOfferPhase.Invite, ConveyState.Settled))
    }

    // ── Switch ───────────────────────────────────────────────────────────────────────────────

    private val switchLabels = ConveyLabels(rest = "Off", selected = "On", yielding = "Saving", blocked = "Owners only")

    @Test
    fun aSwitchSaysOffOnAndTheStateWords() {
        assertEquals("Off", switchLabel(false, ConveyState.Rest, switchLabels))
        assertEquals("On", switchLabel(true, ConveyState.Rest, switchLabels))
        assertEquals("Saving", switchLabel(false, ConveyState.Yielding, switchLabels))
        assertEquals("Owners only", switchLabel(false, ConveyState.Blocked, switchLabels))
        assertEquals("Owners only", switchLabel(true, ConveyState.Refused, switchLabels))
        assertEquals("On", switchLabel(true, ConveyState.Settled, switchLabels), "no settled label: the resting side")
    }

    @Test
    fun aSwitchWithNoLabelsDrawsNoText() {
        for (s in ConveyState.entries) {
            assertNull(switchLabel(true, s, ConveyLabels()), "$s")
            assertNull(switchLabel(false, s, ConveyLabels()), "$s")
        }
    }

    @Test
    fun theThumbStretchesOnlyWhileYielding() {
        assertTrue(switchThumbStretch(ConveyState.Yielding) > 0f)
        for (s in ConveyState.entries.filter { it != ConveyState.Yielding }) assertEquals(0f, switchThumbStretch(s), "$s")
    }

    // ── Segmented ────────────────────────────────────────────────────────────────────────────

    @Test
    fun theIndicatorLeansTowardTheNearestLockedOption() {
        assertEquals(1, segmentedLeanDirection(1, emptyList()))
        assertEquals(1, segmentedLeanDirection(1, listOf(3)))
        assertEquals(-1, segmentedLeanDirection(2, listOf(0)))
        assertEquals(1, segmentedLeanDirection(1, listOf(0, 2)), "a tie goes to the end")
        assertEquals(-1, segmentedLeanDirection(3, listOf(0, 2)), "the nearer one wins")
    }

    @Test
    fun aLockedOptionRefusesWhereAnUnlockedOneSelects() {
        assertEquals(EvolvedPress.Act, segmentedPress(ConveyState.Rest, optionLocked = false))
        assertEquals(EvolvedPress.Refuse, segmentedPress(ConveyState.Rest, optionLocked = true))
        assertEquals(EvolvedPress.Refuse, segmentedPress(ConveyState.Blocked, optionLocked = true))
        assertEquals(EvolvedPress.Refuse, segmentedPress(ConveyState.Blocked, optionLocked = false))
        assertEquals(EvolvedPress.Ignore, segmentedPress(ConveyState.Refused, optionLocked = true))
        assertEquals(EvolvedPress.Ignore, segmentedPress(ConveyState.Yielding, optionLocked = true))
    }

    @Test
    fun aSegmentCellKeepsTheTouchTargetAtEveryDensity() {
        assertNull(segmentedCellMinHeight(ConveyStyle()))
        assertEquals(48.dp, segmentedCellMinHeight(ConveyStyle(density = ConveyDensity.Compact)))
        assertEquals(56.dp, segmentedCellMinHeight(ConveyStyle(density = ConveyDensity.Spacious)))
    }

    // ── Badge ────────────────────────────────────────────────────────────────────────────────

    @Test
    fun aBadgeIsNamedDotCountOverflowOrNone() {
        assertEquals(ConveyBadgeKind.Dot, badgeKind(null, 99))
        assertEquals(ConveyBadgeKind.None, badgeKind(0, 99))
        assertEquals(ConveyBadgeKind.None, badgeKind(-4, 99))
        assertEquals(ConveyBadgeKind.Count, badgeKind(99, 99))
        assertEquals(ConveyBadgeKind.Overflow, badgeKind(100, 99))
        assertEquals(ConveyBadgeKind.Overflow, badgeKind(10, 9))
    }

    @Test
    fun aBadgeNeverDrawsMoreThanTheCap() {
        assertNull(badgeText(null, 99))
        assertNull(badgeText(0, 99))
        assertEquals("3", badgeText(3, 99))
        assertEquals("99", badgeText(99, 99))
        assertEquals("99+", badgeText(100, 99))
        assertEquals("9+", badgeText(10, 9))
    }

    @Test
    fun aBadgeAnnouncesTheRealCountOrStaysSilent() {
        val unread = ConveyLabels(rest = "unread")
        assertEquals("3 unread", badgeDescription(3, 99, unread))
        assertEquals("120 unread", badgeDescription(120, 99, unread))
        assertEquals("unread", badgeDescription(null, 99, unread))
        assertNull(badgeDescription(0, 99, unread))
        assertNull(badgeDescription(3, 99, ConveyLabels()))
    }

    // ── Card and ListItem ────────────────────────────────────────────────────────────────────

    @Test
    fun aCardShowsItsReasonLineOnlyWhileBlockedOrRefused() {
        val labels = ConveyLabels(blocked = "Needs Pro to archive", residue = "Archived")
        assertEquals("Needs Pro to archive", cardGateText(ConveyState.Blocked, labels))
        assertEquals("Needs Pro to archive", cardGateText(ConveyState.Refused, labels))
        assertNull(cardGateText(ConveyState.Rest, labels))
        assertNull(cardGateText(ConveyState.Residue, labels))
        assertNull(cardGateText(ConveyState.Blocked, ConveyLabels()))
    }

    @Test
    fun aRowActsRefusesUndoesOrIsIgnored() {
        assertEquals(RowPress.Act, listItemPress(ConveyState.Rest))
        assertEquals(RowPress.Act, listItemPress(ConveyState.Selected))
        assertEquals(RowPress.Refuse, listItemPress(ConveyState.Blocked))
        assertEquals(RowPress.Undo, listItemPress(ConveyState.Residue))
        assertEquals(RowPress.Ignore, listItemPress(ConveyState.Yielding))
        assertEquals(RowPress.Ignore, listItemPress(ConveyState.Settled))
    }

    // ── Avatar ───────────────────────────────────────────────────────────────────────────────

    @Test
    fun presenceIsAShapeNotJustAColour() {
        val shapes = ConveyPresence.entries.map { presenceGeometry(it) }
        assertEquals(shapes.size, shapes.toSet().size, "every presence has its own geometry")
        assertTrue(presenceGeometry(ConveyPresence.Busy).breathes)
        assertEquals(1f, presenceGeometry(ConveyPresence.Offline).hollow)
        assertEquals(1f, presenceGeometry(ConveyPresence.Away).bite)
        assertTrue(presenceGeometry(ConveyPresence.Busy).heightFraction < presenceGeometry(ConveyPresence.Busy).widthFraction)
        assertFalse(ConveyPresence.entries.filter { it != ConveyPresence.Busy }.any { presenceGeometry(it).breathes })
    }

    @Test
    fun theDotScalesWithTheAvatarWithinLimits() {
        assertEquals(10.dp, presenceDotSize(20.dp))
        assertEquals(20.dp, presenceDotSize(200.dp))
        assertTrue(presenceDotSize(64.dp) in 10.dp..20.dp)
    }

    @Test
    fun anAvatarDescriptionJoinsNameAndPresence() {
        assertEquals("Ada, online", avatarDescription("Ada", "online"))
        assertEquals("online", avatarDescription(null, "online"))
        assertEquals("online", avatarDescription("  ", "online"))
        assertEquals("Ada", avatarDescription("Ada", null))
        assertNull(avatarDescription(null, null))
        assertEquals("online", defaultConveyPresenceLabel(ConveyPresence.Online))
        assertEquals("offline", defaultConveyPresenceLabel(ConveyPresence.Offline))
    }
}
