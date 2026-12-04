package compose.conveyance.foundation

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Scope
import com.hereliesaz.conveyance.SubjectId
import compose.conveyance.ConveyMotionPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** ConveyFuse's rules without a clock: lengths, the state machine, the stepped edge and the words. */
class ConveyFuseTest {

    private val send = Act.send("message.send", SubjectId("m42"), ElementId("thread"))
    private val wipe = Act.destroyIrreversibly("account.delete", SubjectId("account"), ElementId("settings"), scope = Scope.Everything)
    private val reversible = Act.destroy(
        "message.delete", SubjectId("m42"), ElementId("thread"),
        inverse = Act.create("message.restore", SubjectId("m42"), ElementId("thread")),
    )

    @Test
    fun aFuseIsAsLongAsTheResidueWindowForTheActsScope() {
        assertEquals(10_000L, conveyFuseLengthMillis(send))
        assertEquals(60_000L, conveyFuseLengthMillis(wipe))
        assertEquals(4_000L, conveyFuseLengthMillis(Act.send("s", SubjectId("x"), ElementId("y"), scope = Scope.Detail)))
    }

    @Test
    fun aReversibleDestructionBelongsInAReversalNotAFuse() {
        assertFailsWith<IllegalArgumentException> { conveyFuseLengthMillis(reversible) }
        assertFailsWith<IllegalArgumentException> { ConveyFuseState().start(reversible) }
    }

    @Test
    fun aPositiveLengthOverridesTheDerivedOneAndNoActBurnsTheItemWindow() {
        assertEquals(2_500L, ConveyFuseState(lengthMillis = 2_500L).lengthFor(wipe))
        assertEquals(60_000L, ConveyFuseState(lengthMillis = 0L).lengthFor(wipe))
        assertEquals(10_000L, ConveyFuseState().lengthFor(null))
    }

    @Test
    fun burningOutCommitsOnceAndThenTheFuseIsDead() {
        val commits = mutableListOf<Act?>()
        val state = ConveyFuseState(onCommit = { commits += it })
        state.start(send)
        assertEquals(ConveyFusePhase.Burning, state.phase)
        assertEquals(10_000L, state.remainingMillis)
        state.burn(4_000L)
        assertEquals(6_000L, state.remainingMillis)
        assertEquals(0.4f, state.burntFraction)
        state.burn(6_000L)
        assertEquals(ConveyFusePhase.Committed, state.phase)
        assertEquals(listOf<Act?>(send), commits)
        assertEquals(0L, state.remainingMillis)
        state.start(send)
        state.revert()
        assertEquals(ConveyFusePhase.Committed, state.phase)
        assertEquals(1, commits.size)
    }

    @Test
    fun revertingStopsTheCommitAndAReversedFuseCanBeLitAgain() {
        val reverts = mutableListOf<Act?>()
        var commits = 0
        val state = ConveyFuseState(onCommit = { commits++ }, onRevert = { reverts += it })
        state.start(send)
        state.burn(2_500L)
        state.revert()
        assertEquals(ConveyFusePhase.Reverted, state.phase)
        assertEquals(0.25f, state.revertedAtFraction)
        assertEquals(listOf<Act?>(send), reverts)
        state.burn(20_000L)
        assertEquals(0, commits)
        state.start()
        assertEquals(ConveyFusePhase.Burning, state.phase)
        assertEquals(10_000L, state.remainingMillis)
    }

    @Test
    fun startingABurningFuseDoesNotRestartIt() {
        val state = ConveyFuseState()
        state.start(send)
        state.burn(3_000L)
        state.start(send)
        assertEquals(7_000L, state.remainingMillis)
    }

    @Test
    fun theBurnMovesByTheFrameOnlyUnderFullMotionWithoutAStyleThatReducesIt() {
        assertEquals(true, conveyFuseSmooth(ConveyMotionPolicy.Full, reduceMotion = false))
        // ConveyStyle(reduceMotion = true) steps the edge even when the platform allows full motion.
        assertEquals(false, conveyFuseSmooth(ConveyMotionPolicy.Full, reduceMotion = true))
        assertEquals(false, conveyFuseSmooth(ConveyMotionPolicy.Economy, reduceMotion = false))
        assertEquals(false, conveyFuseSmooth(ConveyMotionPolicy.Rest, reduceMotion = false))
    }

    @Test
    fun aSteppedEdgeShowsTheLastWholeSecondAndTicksOnTheSecond() {
        assertEquals(0f, conveyFuseSteppedFraction(0L, 10_000L))
        assertEquals(0.1f, conveyFuseSteppedFraction(1_500L, 10_000L))
        assertEquals(0.1f, conveyFuseSteppedFraction(1_000L, 10_000L))
        assertEquals(1f, conveyFuseSteppedFraction(10_000L, 10_000L))
        assertEquals(1_000L, conveyFuseNextStepMillis(0L, 10_000L))
        assertEquals(500L, conveyFuseNextStepMillis(1_500L, 10_000L))
        assertEquals(500L, conveyFuseNextStepMillis(0L, 2_500L))
    }

    @Test
    fun theWordsFollowTheVerbAndTheLabel() {
        assertEquals("Sending message in 10 seconds", conveyFuseStatus(ConveyFusePhase.Burning, send, "Message", 10_000L))
        assertEquals("Message sent", conveyFuseStatus(ConveyFusePhase.Committed, send, "Message", 10_000L))
        assertEquals("Message not sent", conveyFuseStatus(ConveyFusePhase.Reverted, send, "message", 10_000L))
        assertEquals("Deleting in 60 seconds", conveyFuseStatus(ConveyFusePhase.Burning, wipe, null, 60_000L))
        assertEquals("Action done", conveyFuseStatus(ConveyFusePhase.Committed, null, " ", 0L))
        assertEquals("Cancel sending message", conveyFuseCancelLabel(send, "Message"))
        assertEquals("Cancel committing", conveyFuseCancelLabel(null, null))
        assertEquals("1 second", conveySecondsText(1L))
        assertEquals("0 seconds", conveySecondsText(-5L))
    }

    @Test
    fun aFreshStateHoldsNoAct() {
        assertNull(ConveyFuseState().act)
        assertEquals(ConveyFusePhase.Idle, ConveyFuseState().phase)
    }
}
