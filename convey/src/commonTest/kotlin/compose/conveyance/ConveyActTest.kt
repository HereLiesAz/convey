package compose.conveyance

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ActEmphasis
import com.hereliesaz.conveyance.ElementId
import com.hereliesaz.conveyance.Gate
import com.hereliesaz.conveyance.Place
import com.hereliesaz.conveyance.SubjectId
import com.hereliesaz.conveyance.Verb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Act-first bridge's mappings (ConveyAct.kt) against conveyance-core's real types. */
class ConveyActTest {

    @Test
    fun everyEmphasisMapsToTheWeightOfTheSameNameAndBack() {
        assertEquals(ActEmphasis.entries.size, ConveyWeight.entries.size)
        for (emphasis in ActEmphasis.entries) {
            val weight = emphasis.toConveyWeight()
            assertEquals(emphasis.name, weight.name)
            assertEquals(emphasis, weight.toActEmphasis())
        }
    }

    @Test
    fun theTwoLaddersDemoteInStep() {
        for (emphasis in ActEmphasis.entries) {
            assertEquals(emphasis.demoted().toConveyWeight(), emphasis.toConveyWeight().demoted(), "$emphasis")
        }
    }

    @Test
    fun onlyVerbsTheGrammarAlreadySaysHaveAMeaning() {
        val expected = mapOf(
            Verb.Reveal to "reveal",
            Verb.Enter to "navigate",
            Verb.Return to "navigate",
            Verb.Refuse to "refuse",
            Verb.Yield to "yield",
            Verb.Create to null,
            Verb.Destroy to null,
            Verb.Alter to null,
            Verb.Send to null,
        )
        assertEquals(Verb.entries.toSet(), expected.keys)
        for ((verb, meaning) in expected) assertEquals(meaning, verb.conveyMeaning, "$verb")
    }

    @Test
    fun everyMappedMeaningIsDeclaredByTheDefaultGrammar() {
        for (verb in Verb.entries) {
            val meaning = verb.conveyMeaning ?: continue
            assertTrue(meaning in ConveyGrammar.Default.vocabulary, "$verb -> $meaning is not in the default grammar")
        }
    }

    @Test
    fun anActsMeaningIsItsVerbs() {
        val reveal = Act.reveal(id = "details.show", target = ElementId("details"))
        assertEquals("reveal", reveal.conveyMeaning)
        val enter = Act.enter(id = "album.open", place = Place.from("album", origin = ElementId("album.cover")))
        assertEquals("navigate", enter.conveyMeaning)
        val send = Act.send(id = "invoice.send", subject = SubjectId("invoice"), to = ElementId("client"))
        assertNull(send.conveyMeaning)
    }

    @Test
    fun aGateBecomesAConveyGateAddressedAtTheElementItLivesAt() {
        var met = false
        val gate = Gate(id = "recipient.chosen", livesAt = ElementId("recipient.field")) { met }
        val convey = gate.toConveyGate()
        assertEquals("recipient.field", gate.conveyEscortIdentity)
        assertEquals("recipient.field", convey.identity)
        assertFalse(convey.isSatisfied())
        met = true
        assertTrue(convey.isSatisfied(), "the condition is read live, not captured")
    }

    @Test
    fun aGateWhoseConditionThrowsIsUnmetThroughTheBridgeToo() {
        val gate = Gate(id = "broken", livesAt = ElementId("settings")) { error("cannot read the world") }
        assertFalse(gate.toConveyGate().isSatisfied())
    }
}
