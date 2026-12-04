package compose.conveyance.foundation

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.SubjectId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ConveyDogEar's rules without a clock or a screen: size, tearing, the act's words and the drafts' states. */
class ConveyDogEarTest {

    private val send = Act.send("note.send", SubjectId("n1"), ElementId("outbox"))
    private val create = Act.create("note.create", SubjectId("n1"), ElementId("notes"))
    private val erase = Act.destroyIrreversibly("note.erase", SubjectId("n1"), ElementId("notes"))
    private val reveal = Act.reveal(id = "note.show", target = ElementId("details"))

    @Test
    fun theFoldIsAThirdOfTheShorterSideFromTwelveToTwentyEightDp() {
        assertEquals(28f, conveyDogEarSize(400f, 100f))
        assertEquals(18f, conveyDogEarSize(400f, 60f))
        assertEquals(12f, conveyDogEarSize(400f, 20f))
        assertEquals(12f, conveyDogEarSize(0f, 0f))
        assertEquals(12f, conveyDogEarSize(30f, 30f))
    }

    @Test
    fun aFoldTearsOnlyAtTheMarkOrPast() {
        assertFalse(conveyDogEarTears(30f, 20f, 40f))
        assertTrue(conveyDogEarTears(40f, 0f, 40f))
        assertTrue(conveyDogEarTears(-30f, -30f, 40f))
    }

    @Test
    fun pressingFlatSavesCreatesOrSendsAndNothingElse() {
        assertNull(conveyDogEarActProblem(send))
        assertNull(conveyDogEarActProblem(create))
        assertNotNull(conveyDogEarActProblem(erase))
        assertNotNull(conveyDogEarActProblem(reveal))
        assertEquals("sent", conveyDogEarDoneWord(send))
        assertEquals("created", conveyDogEarDoneWord(create))
        assertEquals("saved", conveyDogEarDoneWord(null))
    }

    @Test
    fun theWordsNameTheDraftAndTheRow() {
        assertEquals("Draft", conveyDogEarNoun(null))
        assertEquals("Draft", conveyDogEarNoun("  "))
        assertEquals("Reply", conveyDogEarNoun("reply"))
        assertEquals("“Letter to Ada”", conveyDogEarQuoted("  Letter   to Ada ", "n2"))
        assertEquals("n2", conveyDogEarQuoted(null, "n2"))
        assertEquals(
            "Draft kept for “Groceries”. Press to save it, Delete to discard it",
            conveyDogEarFoldLabel("Draft", "“Groceries”", torn = false),
        )
        assertEquals(
            "Draft for “Groceries” discarded. Press to undo",
            conveyDogEarFoldLabel("Draft", "“Groceries”", torn = true),
        )
    }

    @Test
    fun aFoldedDraftIsKeptAndResumingHandsItBack() {
        val changes = mutableListOf<Map<String, String>>()
        val state = ConveyDogEarState<String>(onChange = { changes += it })
        assertEquals(ConveyDogEarPhase.Flat, state.stateOf("n1"))
        state.fold("n1", "milk, eggs")
        assertEquals(ConveyDogEarPhase.Folded, state.stateOf("n1"))
        assertEquals("milk, eggs", state.draftOf("n1"))
        assertEquals("Draft kept for n1", state.announcement)
        assertEquals(mapOf("n1" to "milk, eggs"), state.drafts)
        assertEquals("milk, eggs and bread", state.run { fold("n1", "milk, eggs and bread"); resume("n1") })
        assertEquals(ConveyDogEarPhase.Flat, state.stateOf("n1"))
        assertNull(state.resume("n1"))
        assertEquals(emptyMap(), changes.last())
    }

    @Test
    fun pressingFlatCommitsOnceAndForgetsTheDraft() {
        val commits = mutableListOf<Triple<String, String, Act?>>()
        val state = ConveyDogEarState<String>(onCommit = { id, draft, act -> commits += Triple(id, draft, act) })
        state.fold("n1", "hello", act = send)
        state.commit("n1")
        state.commit("n1")
        assertEquals(listOf(Triple("n1", "hello", send as Act?)), commits)
        assertEquals("Draft sent", state.announcement)
        assertEquals(ConveyDogEarPhase.Flat, state.stateOf("n1"))
    }

    @Test
    fun aTornCornerIsAGhostThatRestoresOrLetsTheDiscardStand() {
        val discards = mutableListOf<String>()
        val state = ConveyDogEarState<String>(onDiscard = { id, _, _ -> discards += id })
        state.fold("n1", "a")
        state.tear("n1")
        assertEquals(ConveyDogEarPhase.Torn, state.stateOf("n1"))
        assertEquals("Draft discarded", state.announcement)
        assertEquals(emptyMap(), state.drafts)
        assertEquals("a", state.draftOf("n1"))
        state.restore("n1")
        assertEquals(ConveyDogEarPhase.Folded, state.stateOf("n1"))
        assertEquals("Draft back", state.announcement)
        state.tear("n1")
        assertNull(state.resume("n1"))
        assertEquals(listOf("n1"), discards)
        state.fold("n2", "b")
        state.tear("n2")
        state.discardTorn()
        assertEquals(listOf("n1", "n2"), discards)
    }

    @Test
    fun aCommitCannotTearAndATornDraftCannotCommit() {
        val commits = mutableListOf<String>()
        val state = ConveyDogEarState<String>(onCommit = { id, _, _ -> commits += id })
        state.fold("n1", "a")
        state.tear("n1")
        state.commit("n1")
        assertTrue(commits.isEmpty())
        state.restore("n1")
        state.restore("n1")
        state.commit("n1")
        assertEquals(listOf("n1"), commits)
    }

    @Test
    fun quietFoldsDoNotAnnounceAndSavedDraftsComeBack() {
        val state = ConveyDogEarState<String>()
        state.setDrafts(mapOf("a" to "1", "b" to "2"))
        assertEquals("", state.announcement)
        assertEquals(mapOf("a" to "1", "b" to "2"), state.drafts)
    }

    @Test
    fun aBlankIdAndAnActThatDestroysAreRefused() {
        val state = ConveyDogEarState<String>()
        assertFailsWith<IllegalArgumentException> { state.fold(" ", "x") }
        assertFailsWith<IllegalArgumentException> { state.fold("n1", "x", act = erase) }
        assertFailsWith<IllegalArgumentException> { state.fold("n1", "x", act = reveal) }
        assertEquals(ConveyDogEarPhase.Flat, state.stateOf("n1"))
    }

    @Test
    fun theWindowIsTheItemWindowUnlessSaidOtherwise() {
        assertEquals(10_000L, ConveyDogEarState<String>().windowMillis)
        assertEquals(2_000L, ConveyDogEarState<String>(windowMillis = 2_000L).windowMillis)
        assertEquals(10_000L, ConveyDogEarState<String>(windowMillis = 0L).windowMillis)
    }
}
