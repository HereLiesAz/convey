package compose.conveyance

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Rect
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Grammar
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Verb
import com.hereliesaz.conveyance.Weight
import compose.conveyance.foundation.conveyFlies
import compose.conveyance.foundation.conveyFlightAlpha
import compose.conveyance.foundation.conveyFlightRect
import compose.conveyance.foundation.conveyLands
import compose.conveyance.foundation.conveyOpens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** How an act moves follows from its verb, its weight and whether it can be taken back. */
class ConveyActMotionTest {

    private val alter = Act.alter("t.rename", SubjectId("s"), property = "title", target = ElementId("title"))
    private val erase = Act.destroyIrreversibly("t.erase", SubjectId("s"), ElementId("list"))
    private val delete = Act.destroy(
        "t.delete", SubjectId("s"), ElementId("list"), inverse = Act.create("t.restore", SubjectId("s"), ElementId("list")),
    )

    private fun spring(grammar: ConveyGrammar, meaning: String) = grammar[meaning] as SpringSpec<Float>

    @Test
    fun aHeavierActIsSlowerAndNeverOvershoots() {
        assertEquals(Weight.Light, alter.weight)
        assertEquals(Weight.Heavy, erase.weight)
        val light = spring(ConveyGrammar.Default.forAct(alter), "confirm")
        val heavy = spring(ConveyGrammar.Default.forAct(erase), "confirm")
        assertTrue(light.stiffness > heavy.stiffness)
        assertTrue(light.dampingRatio < 1f)
        assertEquals(1f, heavy.dampingRatio)
    }

    @Test
    fun practiceQuickensAnActOnlyAsFarAsItsStakesAllow() {
        fun gain(act: Act): Float {
            val first = spring(ConveyGrammar.Default.forAct(act), "morph").stiffness
            return spring(ConveyGrammar.Default.forAct(act, operationCount = 1_000), "morph").stiffness / first
        }
        assertTrue(gain(alter) > gain(delete))
        assertTrue(gain(delete) > 1f)
        assertEquals(1f, gain(erase), "what cannot be taken back never gets quicker")
    }

    @Test
    fun whatBelongsToTheSystemLooksTheSameOnEveryAct() {
        for (meaning in listOf("refuse", "yield", "tell", "load", "error")) {
            assertSame(ConveyGrammar.Default[meaning], ConveyGrammar.Default.forAct(erase, 50)[meaning], meaning)
        }
    }

    @Test
    fun aReducedGrammarStaysReduced() {
        val reduced = ConveyGrammar.Default.reduced().forAct(erase, 3)
        for (meaning in reduced.vocabulary) assertIs<SnapSpec<Float>>(reduced[meaning], meaning)
    }

    @Test
    fun aVerbIsTimedByItsOwnWordElseByItsSignature() {
        val grammar = ConveyGrammar.Default
        assertSame(grammar["navigate"], grammar.timingOf(Verb.Send))
        assertSame(grammar["navigate"], grammar.timingOf(Verb.Create))
        assertSame(grammar["dismiss"], grammar.timingOf(Verb.Destroy))
        assertSame(grammar["morph"], grammar.timingOf(Verb.Alter))
        assertSame(grammar["reveal"], grammar.timingOf(Verb.Reveal))
        val own = grammar.extend { meaning("send") { tween(640) } }
        assertEquals(640, (own.timingOf(Verb.Send) as TweenSpec<Float>).durationMillis)
    }

    @Test
    fun eachVerbIsPlayedAsItsSignatureSays() {
        assertEquals(setOf(Verb.Send, Verb.Create), Verb.entries.filter { conveyFlies(Grammar[it]) }.toSet())
        assertEquals(setOf(Verb.Enter, Verb.Reveal), Verb.entries.filter(::conveyOpens).toSet())
        assertEquals(setOf(Verb.Send, Verb.Create, Verb.Alter), Verb.entries.filter(::conveyLands).toSet())
        val send = Act.send("t.send", SubjectId("s"), ElementId("d"))
        assertTrue(conveyFlies(send.signatureUnder(ConveyMotionPolicy.Economy)))
        assertFalse(conveyFlies(send.signatureUnder(ConveyMotionPolicy.Rest)), "nothing travels under Rest")
        assertEquals(Verb.Send, send.signatureUnder(ConveyMotionPolicy.Rest).verb, "and it is still a send")
    }

    @Test
    fun aFlightGoesFromTheOfferToTheTarget() {
        val from = Rect(0f, 0f, 100f, 40f)
        val to = Rect(300f, 300f, 340f, 340f)
        assertEquals(from, conveyFlightRect(from, to, 0f))
        val landed = conveyFlightRect(from, to, 1f)
        assertEquals(to.center, landed.center)
        assertTrue(landed.width <= to.width + 0.01f && landed.height <= to.height + 0.01f)
        assertEquals(0f, conveyFlightAlpha(Verb.Send, 1f), "sent: gone from here")
        assertEquals(1f, conveyFlightAlpha(Verb.Create, 1f), "created: there")
    }
}
