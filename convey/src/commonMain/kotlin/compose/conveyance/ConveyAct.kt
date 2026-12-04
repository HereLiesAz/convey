package compose.conveyance

import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.ActEmphasis
import com.hereliesaz.conveyance.Gate
import com.hereliesaz.conveyance.Verb
import compose.conveyance.foundation.ConveyGate

/*
 * The Act-first bridge: where this library meets conveyance-core's model
 * (com.hereliesaz.conveyance, from HereLiesAz/Conveyance).
 *
 * Core owns the Act and everything it derives: its verb, signature, inertia weight, reversibility,
 * gates and reversal window. Nothing here copies those. Where this library already had its own
 * name for one of core's ideas, this file maps between the two and nothing more:
 *
 * - core's ActEmphasis is this library's ConveyWeight (same five levels, same ladder);
 * - core's Gate is an escort destination here: its `livesAt` element is the identity a
 *   ConveyEscortRegistry escorts to;
 * - core's Verb maps onto a grammar meaning only where a meaning already says the same thing.
 *
 * The composables that take an Act are ConveyOffer(act = ...) and ConveyReversal(act = ...).
 */

/** This emphasis as this library's [ConveyWeight]. The two ladders have the same five rungs in the same order. */
fun ActEmphasis.toConveyWeight(): ConveyWeight = when (this) {
    ActEmphasis.Heroic -> ConveyWeight.Heroic
    ActEmphasis.Primary -> ConveyWeight.Primary
    ActEmphasis.Secondary -> ConveyWeight.Secondary
    ActEmphasis.Tertiary -> ConveyWeight.Tertiary
    ActEmphasis.Supporting -> ConveyWeight.Supporting
}

/** This weight as conveyance-core's [ActEmphasis]. The inverse of [toConveyWeight]. */
fun ConveyWeight.toActEmphasis(): ActEmphasis = when (this) {
    ConveyWeight.Heroic -> ActEmphasis.Heroic
    ConveyWeight.Primary -> ActEmphasis.Primary
    ConveyWeight.Secondary -> ActEmphasis.Secondary
    ConveyWeight.Tertiary -> ActEmphasis.Tertiary
    ConveyWeight.Supporting -> ActEmphasis.Supporting
}

/**
 * The [ConveyGrammar] meaning that already says what this verb says, or null when none does.
 *
 * Only four verbs have one: Reveal is `reveal`, Enter and Return are `navigate` (the same motion
 * run forward and back), Refuse is `refuse`, Yield is `yield`. Create, Destroy, Alter and Send have
 * no meaning in this library's grammar and get null rather than the nearest-looking motion: a
 * borrowed signature would say something the verb does not.
 */
val Verb.conveyMeaning: String?
    get() = when (this) {
        Verb.Reveal -> "reveal"
        Verb.Enter, Verb.Return -> "navigate"
        Verb.Refuse -> "refuse"
        Verb.Yield -> "yield"
        Verb.Create, Verb.Destroy, Verb.Alter, Verb.Send -> null
    }

/** The grammar meaning of this act's [Act.verb]; see [Verb.conveyMeaning]. */
val Act.conveyMeaning: String? get() = verb.conveyMeaning

/**
 * The escort identity of this gate: the value of the element it [Gate.livesAt]. Mark that element
 * with `Modifier.conveyGateLocation(gate.livesAt)` and a refused act escorts there.
 */
val Gate.conveyEscortIdentity: String get() = livesAt.value

/**
 * This gate as a [ConveyGate], for the gate-taking APIs that predate core ([ConveyEscorted],
 * `ConveyOffer(gate = ...)`). Its identity is [conveyEscortIdentity] and it is satisfied exactly
 * when [Gate.satisfied] is (a condition that throws is unmet, as core says).
 */
fun Gate.toConveyGate(): ConveyGate = ConveyGate(identity = conveyEscortIdentity, isSatisfied = { satisfied })

/**
 * Whether [this] act is complete only once a remote party has it: true for a send, false for
 * every other verb. `ConveyTether` reads it and refuses an act for which it is false.
 *
 * This is the default convey-web's `ConveyAct.crossesNetwork` has, and the one conveyance-core is
 * gaining as `Act.crossesNetwork` (declared per act). Until convey depends on a core release that
 * carries it, this derives it from the verb; afterwards this returns core's value.
 */
internal val Act.conveyCrossesNetwork: Boolean get() = verb == Verb.Send
