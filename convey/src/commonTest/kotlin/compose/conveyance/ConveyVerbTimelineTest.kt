package compose.conveyance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConveyVerbTimelineTest {

    @Test
    fun contactVerbsApproachAndCollide() {
        val timeline = ConveyVerbClass.Contact.toEventTimeline()
        assertTrue(timeline.approaches)
        assertTrue(timeline.contactAtEnd)
        assertFalse(timeline.continuousNoContact)
    }

    @Test
    fun locomotionVerbsMoveWithoutContact() {
        val timeline = ConveyVerbClass.MannerAgent.toEventTimeline()
        assertTrue(timeline.approaches)
        assertFalse(timeline.contactAtEnd)
        assertTrue(timeline.continuousNoContact)
    }

    @Test
    fun stativeAndEmotionVerbsHaveNoPhysicalMotion() {
        assertEquals(
            ConveyVerbEventTimeline(approaches = false, contactAtEnd = false, continuousNoContact = false, possessionTransfer = false),
            ConveyVerbClass.Stative.toEventTimeline(),
        )
        assertEquals(
            ConveyVerbEventTimeline(approaches = false, contactAtEnd = false, continuousNoContact = false, possessionTransfer = false),
            ConveyVerbClass.Emotion.toEventTimeline(),
        )
    }

    @Test
    fun possessionApproximatesAsAttractionWithContact() {
        val timeline = ConveyVerbClass.Possession.toEventTimeline()
        assertTrue(timeline.possessionTransfer)
        assertTrue(timeline.contactAtEnd)
    }

    @Test
    fun realWordNetVerbsResolveExpectedTimelines() {
        // "hunt" resolves to Competition: approach and collide.
        val hunt = ConveyVerbLexicon.classify("hunts", "The cheetah hunts the gazelle").toEventTimeline()
        assertTrue(hunt.approaches)
        assertTrue(hunt.contactAtEnd)
        assertFalse(hunt.continuousNoContact)

        // "run" resolves to a manner-of-motion class: it approaches continuously and never makes
        // contact. Asserting only `approaches` would also pass for a Contact verb.
        for (sentence in listOf("The cheetah runs across the field", "")) {
            val run = ConveyVerbLexicon.classify("runs", sentence).toEventTimeline()
            assertTrue(run.approaches, sentence)
            assertTrue(run.continuousNoContact, sentence)
            assertFalse(run.contactAtEnd, sentence)
        }

        // A cognition-sense verb stays put.
        val think = ConveyVerbLexicon.classify("thinks", "She thinks about the problem").toEventTimeline()
        assertFalse(think.approaches)
    }

    @Test
    fun everyClassHasATimelineAndOnlyTheDocumentedOnesApproach() {
        val approaching = ConveyVerbClass.entries.filter { it.toEventTimeline().approaches }.toSet()
        assertEquals(
            setOf(
                ConveyVerbClass.Contact, ConveyVerbClass.Punctual, ConveyVerbClass.Competition,
                ConveyVerbClass.Motion, ConveyVerbClass.PurePath, ConveyVerbClass.MannerAgent,
                ConveyVerbClass.SubtleBody, ConveyVerbClass.Possession, ConveyVerbClass.Consumption,
                ConveyVerbClass.Creation, ConveyVerbClass.Change, ConveyVerbClass.StateMetaphor,
                ConveyVerbClass.Scalar,
            ),
            approaching,
        )
        // Contact and continuous-no-contact are mutually exclusive in every timeline.
        for (c in ConveyVerbClass.entries) {
            val t = c.toEventTimeline()
            assertFalse(t.contactAtEnd && t.continuousNoContact, c.name)
        }
    }
}
