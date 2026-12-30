package compose.conveyance

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Verb
import compose.conveyance.foundation.ConveyActEntry
import compose.conveyance.foundation.ConveyActRegistry
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConveyActWordsTest {
    private val note = SubjectId("note")
    private val send = Act.send("note.send", note, ElementId("outbox"))
    private val delete = Act.destroyIrreversibly("note.delete", note, ElementId("notes"))
    private val create = Act.create("note.create", note, ElementId("notes"))
    private val open = Act.reveal("note.open", ElementId("note.panel"))

    @Test
    fun aPromiseIsReadFromTheLeadingVerb() {
        for (word in listOf("Delete", "Remove", "Erase", "Discard", "Trash", "Scrap")) {
            assertContains(conveyPromiseOf("$word the note"), Verb.Destroy, word)
        }
        for (word in listOf("Send", "Mail", "Publish", "Submit", "Forward")) {
            assertContains(conveyPromiseOf("$word the note"), Verb.Send, word)
        }
        assertContains(conveyPromiseOf("Adding a note"), Verb.Create)
        assertContains(conveyPromiseOf("Show the note"), Verb.Reveal)
    }

    @Test
    fun wordsThatPromiseNothingInParticularAreNotJudged() {
        for (words in listOf("", "New note", "Make a payment", "Go", "Continue", "Envoyer", "Don't send")) {
            assertEquals(emptySet(), conveyPromiseOf(words), words)
            assertNull(conveyWordsFinding(delete, words), words)
        }
    }

    @Test
    fun honestWordsPass() {
        assertNull(conveyWordsFinding(send, "Send the note"))
        assertNull(conveyWordsFinding(send, "Submit"))
        assertNull(conveyWordsFinding(delete, "Remove the note"))
        assertNull(conveyWordsFinding(create, "Add a note"))
        assertNull(conveyWordsFinding(create, "Post a comment"))
        assertNull(conveyWordsFinding(open, "View the note"))
        assertNull(conveyWordsFinding(open, "Open the note"))
    }

    @Test
    fun aLossOrADepartureMayNotHideBehindOtherWords() {
        assertNotNull(conveyWordsFinding(delete, "Edit the note"))
        assertNotNull(conveyWordsFinding(delete, "Show the note"))
        assertNotNull(conveyWordsFinding(send, "Add a note"))
        assertNotNull(conveyWordsFinding(open, "Delete the note"))
        val finding = assertNotNull(conveyWordsFinding(send, "Delete the note"))
        assertContains(finding, "note.send")
        assertContains(finding, "destroy")
    }

    @Test
    fun aSurfaceIsHeldToItsWords() {
        val acts = ConveyActRegistry()
        acts.register(ConveyActEntry(send, "Send the note"))
        acts.assertWordsMatchActs()
        acts.register(ConveyActEntry(delete, "Edit the note"))
        assertEquals(1, acts.wordsFindings().size)
        assertTrue("note.delete" in assertFailsWith<AssertionError> { acts.assertWordsMatchActs() }.message.orEmpty())
    }
}
