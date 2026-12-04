package compose.conveyance.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** ConveyPalimpsest's rules without a clock or a screen: the diff, the offsets, the register test and the words. */
class ConveyPalimpsestTest {

    @Test
    fun onlyWhatDiffersOnceWhitespaceIsCollapsedDoubles() {
        val ours = mapOf("title" to "Dinner", "time" to "7 pm", "place" to "Cafe  Lune")
        val theirs = mapOf("title" to " Dinner ", "time" to "8 pm", "place" to "Cafe Lune", "note" to "bring wine")
        assertEquals(listOf("time", "note"), conveyPalimpsestDiff(ours, theirs))
    }

    @Test
    fun aKeyMissingOnOneSideCountsAsEmpty() {
        assertEquals(listOf("a"), conveyPalimpsestDiff(mapOf("a" to "x"), emptyMap()))
        assertEquals(emptyList(), conveyPalimpsestDiff(mapOf("a" to " "), emptyMap()))
    }

    @Test
    fun restingImpressionsAreOutOfRegisterByTwelveAndEightHundredthsOfAnEm() {
        val o = conveyPalimpsestOffsets(20f, 28f, separated = false)
        assertEquals(ConveyPalimpsestOffset(-2.4f, -1.6f), o.ours)
        assertEquals(ConveyPalimpsestOffset(2.4f, 1.6f), o.theirs)
        assertEquals(o.ours, o[ConveyPalimpsestSide.Ours])
    }

    @Test
    fun separatedImpressionsAreOneLineApartHalfALineEachWay() {
        val o = conveyPalimpsestOffsets(20f, 28f, separated = true)
        assertEquals(ConveyPalimpsestOffset(0f, -14f), o.ours)
        assertEquals(ConveyPalimpsestOffset(0f, 14f), o.theirs)
    }

    @Test
    fun aDragKeepsAnImpressionOnlyThreeQuartersOfTheWayBackToRegister() {
        // Ours sits 14 px above register when separated: dragging it down is dragging it home.
        assertEquals(0f, conveyPalimpsestProgress(0f, 0f, 0f, -14f))
        assertEquals(0.5f, conveyPalimpsestProgress(0f, 7f, 0f, -14f))
        assertEquals(1f, conveyPalimpsestProgress(0f, 14f, 0f, -14f))
        assertEquals(0f, conveyPalimpsestProgress(30f, 0f, 0f, -14f))
        assertTrue(conveyPalimpsestRegisters(0.75f))
        assertFalse(conveyPalimpsestRegisters(0.7f))
        assertEquals(1f, conveyPalimpsestProgress(5f, 5f, 0f, 0f))
    }

    @Test
    fun theWordsCountTheDifferencesAndNameWhoseEachIs() {
        assertEquals("No fields differ", conveyPalimpsestCompareText(emptyList()))
        assertEquals("1 field differs: Time", conveyPalimpsestCompareText(listOf("Time")))
        assertEquals("2 fields differ: Time, Place", conveyPalimpsestCompareText(listOf("Time", "Place")))
        assertEquals("Yours: 7 pm. Press to keep", conveyPalimpsestImpressionLabel("Yours", "7 pm", ghost = false))
        assertEquals(
            "Ada’s: 8 pm, not kept. Press to show both again",
            conveyPalimpsestImpressionLabel("Ada’s", "8 pm", ghost = true),
        )
    }

    @Test
    fun comparingNeedsFieldsAndAChoiceLeavesAGhostThatRestoresOrCommits() {
        val chosen = mutableListOf<Triple<String, ConveyPalimpsestSide, String>>()
        val commits = mutableListOf<Triple<String, ConveyPalimpsestSide, String>>()
        val state = ConveyPalimpsestState(
            onChoose = { f, s, v -> chosen += Triple(f, s, v) },
            onCommit = { f, s, v -> commits += Triple(f, s, v) },
        )
        val yours = ConveyPalimpsestVersion("Yours", mapOf("time" to "7 pm", "title" to "Dinner"))
        val adas = ConveyPalimpsestVersion("Ada’s", mapOf("time" to "8 pm", "title" to "Dinner"))
        assertEquals(emptyList(), state.compare(yours, adas))
        assertEquals("No fields differ", state.announcement)

        state.register("time", "7 pm", "7 pm", "Time")
        state.register("title", "Dinner", "Dinner", null)
        assertEquals(listOf("time"), state.compare(yours, adas))
        assertEquals("1 field differs: Time", state.announcement)
        assertEquals(ConveyPalimpsestPhase.Doubled, state.stateOf("time"))
        assertEquals(ConveyPalimpsestPhase.Clear, state.stateOf("title"))
        assertEquals(listOf("time"), state.conflictKeys)

        state.choose("time", ConveyPalimpsestSide.Theirs)
        assertEquals(ConveyPalimpsestPhase.Chosen, state.stateOf("time"))
        assertEquals("Time: Ada’s kept", state.announcement)
        assertEquals(listOf(Triple("time", ConveyPalimpsestSide.Theirs, "8 pm")), chosen)
        assertEquals(emptyList(), state.conflictKeys)

        state.restore("time")
        assertEquals(ConveyPalimpsestPhase.Doubled, state.stateOf("time"))
        assertEquals("Time: both versions shown", state.announcement)
        assertTrue(commits.isEmpty())

        state.choose("time", ConveyPalimpsestSide.Ours)
        state.commitAll()
        assertEquals(listOf(Triple("time", ConveyPalimpsestSide.Ours, "7 pm")), commits)
        assertEquals(ConveyPalimpsestPhase.Clear, state.stateOf("time"))
        assertEquals("7 pm", state.effectiveText("time", "7 pm"))
    }

    @Test
    fun aCommittedValueStandsInForTheFieldsOwnTextUntilItChanges() {
        val state = ConveyPalimpsestState()
        state.register("time", "7 pm", "7 pm", null)
        state.compare(
            ConveyPalimpsestVersion("Yours", mapOf("time" to "7 pm")),
            ConveyPalimpsestVersion("Theirs", mapOf("time" to "8 pm")),
        )
        state.choose("time", ConveyPalimpsestSide.Theirs)
        state.commitAll()
        assertEquals("8 pm", state.effectiveText("time", "7 pm"))
        assertEquals("9 pm", state.effectiveText("time", "9 pm"))
    }

    @Test
    fun comparingAgainCommitsAPendingGhostAndClearsTheRest() {
        val commits = mutableListOf<String>()
        val state = ConveyPalimpsestState(onCommit = { f, _, _ -> commits += f })
        state.register("a", "1", "1", null)
        state.register("b", "x", "x", null)
        val v1 = ConveyPalimpsestVersion("", mapOf("a" to "1", "b" to "x"))
        val v2 = ConveyPalimpsestVersion("", mapOf("a" to "2", "b" to "y"))
        assertEquals(listOf("a", "b"), state.compare(v1, v2))
        state.choose("a", ConveyPalimpsestSide.Ours)
        assertEquals(emptyList(), state.compare(v1, v1))
        assertEquals(listOf("a"), commits)
        assertEquals(ConveyPalimpsestPhase.Clear, state.stateOf("b"))
    }
}
