package compose.conveyance

import androidx.compose.animation.core.AnimationSpec
import com.hereliesaz.conveyance.Act
import com.hereliesaz.conveyance.Signature
import com.hereliesaz.conveyance.Verb
import com.hereliesaz.conveyance.Weight

/*
 * Motion derived from the act.
 *
 * Two things decide how an act moves, and neither is chosen where it is offered:
 *
 * - its Signature (conveyance-core: Act.signature), which says WHAT moves: from where to where,
 *   whether it changes form, whether it leaves something behind. This is what tells one verb from
 *   another, and it is geometry, so it survives reduced motion;
 * - its stakes (Act.weight, Act.reversible) and how practised it is, which say HOW it moves: the same
 *   grammar meanings, heavier or lighter, quicker with use as far as the stakes allow.
 */

/**
 * The meanings an act's stakes never touch. A refusal belongs to the gate, a yield to the work, a tell
 * to the lesson, and `load` and `error` to the system: each has to look the same whichever act it is seen on.
 */
private val StakelessMeanings = setOf("refuse", "yield", "tell", "load", "error")

/**
 * This grammar as an act of [weight] speaks it: every meaning that carries the act is
 * [weightedBy] its weight and then [decayed] by practice, down to the floor the stakes allow
 * ([conveyPracticeFloorFor]: an irreversible heavy act never gets quicker). `refuse`, `yield`, `tell`,
 * `load` and `error` are the same for every act. A reduced grammar stays reduced.
 *
 * `ConveyOffer(act = ...)`, [compose.conveyance.foundation.ConveySeal],
 * [compose.conveyance.foundation.ConveyReversal], [compose.conveyance.foundation.ConveyFuse] and
 * [compose.conveyance.foundation.ConveyTether] apply it themselves. Use it for your own elements that carry an act.
 *
 * @param operationCount How many times this act has been operated: see [ConveyPracticeRegistry].
 */
fun ConveyGrammar.forAct(act: Act, operationCount: Int = 0): ConveyGrammar =
    forStakes(act.weight, conveyPracticeDecay(operationCount, act))

internal fun ConveyGrammar.forStakes(weight: Weight, decay: Float): ConveyGrammar =
    remap { meaning, spec -> if (meaning in StakelessMeanings) spec else spec.weightedBy(weight).decayed(decay) }

/**
 * How long [verb]'s own movement takes and how it settles.
 *
 * A grammar that declares the verb by name (`"send"`, `"create"`, `"destroy"`, ...) is taken at its
 * word. One that does not, like the default, gets the meaning that already says it
 * ([conveyMeaning]), or else the timing its [Signature] calls for: what travels is timed as
 * `navigate`, what leaves is timed as `dismiss`, and what changes in place as `morph`. The verbs stay
 * distinct all the same, because what differs between them is where the thing goes and not how long it takes.
 */
fun ConveyGrammar.timingOf(verb: Verb): AnimationSpec<Float> {
    val own = verb.name.lowercase()
    if (own in vocabulary) return this[own]
    verb.conveyMeaning?.let { return this[it] }
    val signature = com.hereliesaz.conveyance.Grammar[verb]
    return this[
        when {
            signature.translates -> "navigate"
            signature.leavesResidue -> "dismiss"
            else -> "morph"
        },
    ]
}

/** [act]'s signature under [policy]: whole, or with its travel removed when nothing may move. */
fun Act.signatureUnder(policy: ConveyMotionPolicy): Signature =
    if (policy.allowsMotion) signature else signature.reduced()
