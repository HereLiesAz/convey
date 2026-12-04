package compose.conveyance.foundation

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import kotlin.test.Test
import kotlin.test.assertEquals

/** ConveySummons's pure rules: words, an act's terms, matching and the words it announces. */
class ConveySummonsTest {

    private val deleteDraft = Act.destroyIrreversibly("draft.delete", SubjectId("draft"), ElementId("composer"))
    private val send = Act.send("message.send", SubjectId("message"), ElementId("thread"))

    @Test
    fun wordsAreLowerCasedRunsOfLettersAndDigits() {
        assertEquals(listOf("send", "the", "q3", "report"), conveySummonsWords("Send the Q3-report!"))
        assertEquals(emptyList(), conveySummonsWords("  ,; "))
        assertEquals(listOf("café"), conveySummonsWords("Café"))
    }

    @Test
    fun anActIsFoundByItsVerbIdConsequenceAndPurpose() {
        assertEquals(
            listOf("destroy", "draft", "delete", "composer", "discard", "this"),
            conveySummonsTermsOf(deleteDraft, "Discard this draft"),
        )
        assertEquals(listOf("send", "message", "thread"), conveySummonsTermsOf(send))
    }

    @Test
    fun everyWordMustBeginATerm() {
        val candidates = listOf(conveySummonsTermsOf(deleteDraft, "Delete draft"), conveySummonsTermsOf(send, "Send"))
        assertEquals(listOf(0), conveySummonsMatch("del dra", candidates).matches)
        assertEquals(listOf(1), conveySummonsMatch("SEND", candidates).matches)
        assertEquals(emptyList(), conveySummonsMatch("delete message", candidates).matches)
        assertEquals(emptyList(), conveySummonsMatch("", candidates).matches)
        val unknown = conveySummonsMatch("erase draft", candidates)
        assertEquals(emptyList(), unknown.matches)
        assertEquals(listOf("erase"), unknown.unknown)
        assertEquals(listOf(0), conveySummonsMatch("erase draft", candidates, mapOf("erase" to "delete")).matches)
    }

    @Test
    fun theLiveRegionNamesTheFirstThreeAndCountsTheRest() {
        assertEquals("", conveySummonsReport("  ", emptyList(), emptyList()))
        assertEquals("No act matches “zzz”", conveySummonsReport(" zzz ", emptyList(), emptyList()))
        assertEquals("1 act: Delete draft", conveySummonsReport("del", listOf("Delete draft"), emptyList()))
        assertEquals(
            "4 acts: A, B, C, and 1 more",
            conveySummonsReport("x", listOf("A", "B", "C", "D"), emptyList()),
        )
        assertEquals(
            "“erase” as delete. 1 act: Delete draft",
            conveySummonsReport("erase", listOf("Delete draft"), listOf("erase" to "delete")),
        )
    }

    @Test
    fun theTellPeaksAtThirtyPercent() {
        assertEquals(0f, conveyTellBump(0f))
        assertEquals(1f, conveyTellBump(0.3f))
        assertEquals(0f, conveyTellBump(1f))
    }
}
