package compose.conveyance.foundation

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Verb
import compose.conveyance.ConveyHabitState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ConveyChemistryHabitProseTest {

    @Test
    fun chemistryTriggersReactionOnCompatibleContactAndRepelsIncompatible() {
        var reactedPair: Pair<String, String>? = null
        val sendPhoto = ConveyReaction(
            sourceKind = "photo",
            targetKind = "person",
            verb = Verb.Send,
            label = "Send",
        ) { s, t -> reactedPair = s.label to t.label }

        val state = ConveyChemistryState(listOf(sendPhoto))
        val photo = ConveyValence(SubjectId("photo.1"), "photo", "Sunset")
        val maya = ConveyValence(SubjectId("person.maya"), "person", "Maya")
        val trash = ConveyValence(SubjectId("bin.1"), "archive", "Archive")

        state.valenceBySubject[photo.subjectId] = photo
        state.valenceBySubject[maya.subjectId] = maya
        state.valenceBySubject[trash.subjectId] = trash
        state.boundsBySubject[photo.subjectId] = Rect(0f, 0f, 50f, 50f)
        state.boundsBySubject[maya.subjectId] = Rect(100f, 0f, 150f, 50f)
        state.boundsBySubject[trash.subjectId] = Rect(200f, 0f, 250f, 50f)

        // Compatible drag onto Maya -> Send
        state.beginDrag(photo, Offset(25f, 25f))
        state.updateDrag(Offset(125f, 25f))
        assertEquals("Release to send Sunset with Maya", conveyChemistryAnnouncement(photo, maya, state.activeReaction))
        assertIs<ConveyDropOutcome.Reacted>(state.drop())
        assertEquals("Sunset" to "Maya", reactedPair)

        // Incompatible drag onto Archive -> Repelled
        state.beginDrag(photo, Offset(25f, 25f))
        state.updateDrag(Offset(225f, 25f))
        assertEquals("Sunset cannot combine with Archive", conveyChemistryAnnouncement(photo, trash, state.activeReaction))
        assertIs<ConveyDropOutcome.Repelled>(state.drop())
        assertEquals(trash.subjectId, state.lastRepelledTargetId)
    }

    @Test
    fun habitAdaptsAfterThresholdAndBacksOffOnReversal() {
        val habit = ConveyHabitState(key = "newsletter", initialDefault = "Keep", initialThreshold = 3)
        assertEquals("Keep", habit.effectiveDefault)
        assertFalse(habit.record("Archive"))
        assertFalse(habit.record("Archive"))
        assertTrue(habit.record("Archive"))
        assertEquals("Archive", habit.effectiveDefault)
        assertTrue(habit.justAdapted)

        // Reversing restores previous default and raises threshold (backoff).
        habit.reverseAdaptation()
        assertEquals("Keep", habit.effectiveDefault)
        assertFalse(habit.justAdapted)
        assertEquals(5, habit.threshold)
    }

    @Test
    fun proseRendersPlainTextAndStepsQuantitiesCleanly() {
        var amount = 450f
        val tokens = listOf(
            ConveyProseToken.Action("send", "Send") {},
            ConveyProseToken.Quantity(
                id = "amt",
                value = amount,
                range = 50f..1000f,
                step = 50f,
                format = { "\$${it.toInt()}" },
                onChange = { amount = it },
            ),
            ConveyProseToken.Literal("to"),
            ConveyProseToken.Choice("who", listOf("Maya", "Devon"), 0) {},
            ConveyProseToken.Literal("every"),
            ConveyProseToken.Choice("when", listOf("Friday", "Monday"), 0) {},
        )
        assertEquals("Send \$450 to Maya every Friday", conveyProsePlainText(tokens))
        assertEquals(550f, conveyProseStepQuantity(450f, deltaSteps = 2, range = 50f..1000f, step = 50f))
        assertEquals(1000f, conveyProseStepQuantity(950f, deltaSteps = 5, range = 50f..1000f, step = 50f))
    }
}
