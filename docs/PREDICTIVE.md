# The Score: predictive Conveyance

**Status: design proposal. Nothing here is built.**

A musician reads a score and hears it. An agent should read one and see it.

## The idea

An agent cannot check what it places by eye. So it places nothing. It declares what exists
and what can be done; position, component, motion and type are **derived**
(`foundation.derive`). What is derived can be computed. What can be computed can be read
back before a pixel exists.

One model, four forecasts:

| Forecast | Question |
|---|---|
| Sight | What will it look like? |
| Reading | What will a stranger think each thing does? |
| Next | What will the person do now? |
| Change | What does this edit break? |

## Certainty

Every forecast value carries one tag. A forecast that hides its doubt is a lie with decimals.

| Tag | Meaning | Examples |
|---|---|---|
| `Proven` | follows from the declaration | verbs, signatures, weight, resolved emphasis, reachability, state coverage, reading order |
| `Bounded` | computed, with a stated error | bounds, wrapping, contrast, durations, dominance |
| `Guessed` | a model's opinion | stranger's reading, next act |

Beauty gets no tag. It is not predicted.

Only `Proven` findings block (`conscience.tiers`).

## 1. The Score

Serializable. No coordinates, colours, sizes, durations or component names.

~~~kotlin
score("quicloc") {
    thesis("Location is a secret you lend, and the loan visibly runs out.")

    subject("loan", noun = "location", many = true)
    subject("friend", noun = "friend", many = true)

    place("here", root = true) {
        holds("friend")
        act("lend") { send("loan", to = "friend"); heroic(); crossesNetwork()
                      requires("fix", livesAt = "permission") }
        act("revoke") { destroy("loan", inverse = "lend") }
    }

    situation("offline")
    situation("denied", gate = "fix")
}
~~~

An extension of core's `Surface`/`Product`, adding the subjects, acts-in-places and situations
they lack. JSON is the wire form; the Kotlin and TypeScript builders emit it. Behaviour is
bound by name (`perform`, gate conditions), so the description holds no lambdas. One namespace
of ids replaces today's five.

## 2. Completeness

A screenshot shows one moment. A Score enumerates all of them:

~~~
situations = places × act states × collection sizes (0, 1, few, many, huge)
           × conditions (offline, denied, refused, conflict, interrupted, abandoned edit)
           × settings (viewport, font scale, reduced motion, RTL, pointer)
~~~

The compiler refuses a Score with a hole, and names the filler:

| Hole | Filled by |
|---|---|
| empty collection | `ConveyMigration`, `ConveyUnderstudy` |
| permission not granted | `ConveyAperture` |
| network act while offline | `ConveyTether` |
| unmet gate | `ConveyEscort` |
| destruction | `ConveyReversal`; irreversible: `ConveyFuse`, `ConveySeal` |
| abandoned edit | `ConveyDogEar` |
| sync conflict | `ConveyPalimpsest` |
| duration | `ConveyYield`; durable: `ConveyBaton` |
| huge collection | `ConveySieve`, `ConveyHorizonLine`, `ConveySummons`, `ConveyBurn` |

"Well planned" stops being a virtue and becomes a type check.

## 3. Derivation

### Cast: which mechanism

A catalog entry per element states what it accepts (verb, scope, reversibility, network,
cardinality, value type), what jobs it does, which states it can show, and its size model.
Casting filters, then ranks. The agent may override with a candidate from the list and a reason.

| Need | Candidates |
|---|---|
| act | Offer, Fab, MorphControl, Orb, Chemistry, Prose |
| commit | Fuse, Hold, Seal, Staging, Checkpoint, Ledger, Receipt, Tug |
| value | Field, FieldMask, Slider, ScrubField, Stepper, Choice, Switch, SegmentedControl, Chip |
| one subject | Card, ListItem, Avatar, Badge, Pleat, Disclosure, Sheet |
| many subjects | Shoal, Sieve, HorizonLine, Sweep, Burn, AttentionGrid |
| compare | Bench, Lens, Delta, Tradeoff, Shortlist |
| relate, move | Thread, Graft, Strata, Margin, Fidelity, Scope, Nucleation |
| go | Enter, TopBar, NavigationBar, Tabs, Menu, Rail, ReturnPin, Summons, ScrollParallax |
| speak | Design, Body, KineticText, SvoScene, TopographicalLayout, Tell, Notice |

Style systems (`-expressive`, `-h2g2`, `-liquid`, `-space`, `-bacterium`) enter as skins: each
`.azp` element adds the same catalog entry. They have none today.

### Arrange: where

Constraints, solved in order:

1. Result sits on its element (`one-element.identity`).
2. A gate's location is reachable from the act it blocks.
3. Acts sit with their subject.
4. Reading order follows resolved emphasis, then `Route` order.
5. Heavy or irreversible acts sit outside the easy reach arc.
6. Each element keeps its position across situations.

`ConveyDesignSolver` sets text. A container solver above it sets everything else, in dp,
deterministically.

### Measure: exactly

Generate advance widths and variation deltas from the pinned Azrienoch font into a
pure-Kotlin table, as the lexicon blobs are generated. The solver then measures real glyphs
on every target without a renderer. Error bound: kerning and shaping.

## 4. Sight, in text

`forecast` returns, per situation:

**Narration** (reading and focus order, as a screen reader and a stranger would meet it)

**Plan**, a character grid per viewport:

~~~
here · 360×780 · offline
┌────────────────────────┐
│ friends                │
│ ◯ Mo      ╌╌╌ 12m      │
│ ◯ Ines                 │
│                        │
│   ▓▓ lend ▓▓ ~ hanging │
└────────────────────────┘
~~~

**Squint**: what survives blur.

~~~
salience(e) = area × contrast × weight × isolation × (1 + motion)
1. lend      0.61   heroic   Bounded
2. friends   0.17   title
dominance 3.6× — passes (heroic must rank first, ≥1.5×)
~~~

The factors and threshold are a starting hypothesis, fitted in §8.

**Flipbook**: each transition as verb, from, to, traversal, residue (`Signature`), and settle
time (`springSettleMillis`). No motion from nowhere; checked, not hoped.

**Perceptibility**: for each act, the channel that shows its verb, weight, reversibility and
gate. None is a `test.necessary-detail` failure.

**Change**: `diff(a, b)` lists what moved, who lost dominance, which situations broke.

## 5. Reading

`test.prediction` today needs a PNG and a vision model. Add a blind pass: a fresh model gets
only the narration and plan, truth stripped, and says what each thing will do. The existing
grader scores it. Wrong is worse than no idea. `Guessed`, and weaker than the render audit,
which stays the check before release.

## 6. Next

On device. No telemetry.

**Model**: `Route` gives the necessary next act. Transition counts (previous act, place) with
backoff to `Practice` frequency give the habitual one. Sparse data says nothing.

**Anticipation** is bounded by reversibility, not only confidence:

| Rung | Effect | Allowed for |
|---|---|---|
| 0 | nothing | everything |
| 1 | prepare unseen: load, parse, warm | acts without outside effect |
| 2 | shorten ceremony, retire the Tell (`practice.decay`) | reversible acts |
| 3 | pre-fill as residue: visible, one touch to refuse | reversible local alterations |

New clauses:

- `predict.prepare-never-presume`: a forecast never performs.
- `predict.still-targets`: nothing moves under a hand. Rearrangement happens on arrival, with continuity.
- `predict.no-promotion`: likelihood never raises emphasis.
- `predict.hides-nothing`: the unlikely stays where it was.
- `predict.legible`: what was guessed shows that it was, and why.
- `predict.irreversible-blind`: irreversible acts get rung 0, always.
- `predict.earns-its-place`: if hit rate falls below "most frequent act", anticipation turns itself off.

The envelope: an interface that anticipates and can be caught doing it.

## 7. Voice: unique and coherent

Grammar is fixed; signatures never vary (`grammar.exclusivity`). Everything canon leaves free
(§14: no aesthetic is prescribed) derives from one **Voice** per product.

- **Source**: the thesis, nouns and verbs, read by the WordNet/VerbNet lexicons. Animacy, mass
  and verb class set shape family, motion character, density, type axes (`wght`, `wdth`,
  `SERF`, `GRAD`), palette seed and life.
- **One signature move**: the agent names one mechanism or typographic act that carries the
  thesis, used where the thesis is true and nowhere else.
- **Coherence**: one Voice; a local override is a finding.
- **Uniqueness**: the Voice and layout form a fingerprint. Too near a previous product in the
  local corpus is a warning with the axes to move.

Same Score, same result. Different nouns, different creature.

## 8. Falsification

A forecast is a claim. CI renders sampled situations headlessly (`ImageComposeScene`;
Playwright for web), dumps semantics and bounds, and compares. The error table is published;
a `Bounded` value outside its bound fails the build. Salience weights are fitted against the
auditor's verdicts, or deleted.

## 9. The agent's loop

CLI and MCP, text in and text out:

~~~
catalog  <need>          candidates, with why
check    <score>         holes and findings, each with `instead`
forecast <score> [where] narration, plan, squint, flipbook, perceptibility
read     <score>         blind prediction test
diff     <a> <b>         consequences of an edit
build    <score>         Compose and web source, plus forecast tests
prove    <score>         render and compare
~~~

Order: thesis → subjects → acts → places → `check` → `forecast` → `read` → signature move →
`diff` → `build` → `prove`.

## 10. Where it lives

| Piece | Home |
|---|---|
| Score, situations, checks, arrangement, forecast, next-act model, `predict.*` clauses | `Conveyance`: new `conveyance-score`, pure KMP, on `conveyance-core` |
| Catalog entries, size models, renderer, dumper | `convey`, `convey-web`, style sets |
| Font metrics generator | with the font pin |
| CLI/MCP, blind reader | `conveyance-auditor`'s neighbour |

Reused: `Act`, `Signature`, `Route`, `Practice`, `Conscience`, `Census`, `AuditFrame`,
`ConsolidationAdvisor`, design solver, lexicons, spring math, registries, the auditor.

Fix first:

- `ConveyConscienceBridge` credits every act the same four jobs and sees only Offers, so its audit can't fail where it should.
- Practice is memory-only: no export, no sequences.
- `ConveyConstructRegistry` is not provided by `ConveySystem`.
- `AuditElement` carries no contrast, state or channel.
- Kotlin and web diverge (contest timing, act order, resolver); the Score needs one conformance suite.

## 11. Phases

| # | Delivers | Done when |
|---|---|---|
| 1 | Score schema, situations, `check` | a QuicLoc Score with a removed offline case fails |
| 2 | catalog for Offer, the value elements, the hole fillers | every hole in §2 casts |
| 3 | font metrics, arrangement, narration, plan | dumped desktop bounds within 4 dp |
| 4 | squint, flipbook, perceptibility, diff, blind reader | agrees with the render audit on a fixture set; threshold set from the first run |
| 5 | Voice | three Scores, three fingerprints, zero hand styling |
| 6 | web renderer | same forecast, same conformance suite |
| 7 | next-act model and ladder | beats the frequency baseline on replayed traces |

Phases 1–4 make the blind agent sighted. 7 makes the interface sighted. It is last because
it is worthless on a screen nobody checked.

## Limits

- Canon's `limits.where-hard` stands: density-first tools and long prose forecast poorly.
- Custom-drawn content (maps, canvases, AR) is an opaque region with a declared size and label.
- A passing forecast is not a predictable interface. People remain the instrument.

## Open decisions

1. Home: `conveyance-score` in `Conveyance` (proposed) or inside `convey`.
2. Name.
3. Whether agents may override derived arrangement at all. Proposed: order hints only.
