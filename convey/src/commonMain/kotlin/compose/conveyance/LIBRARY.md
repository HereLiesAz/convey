# Convey — Compose Multiplatform

> "A well-placed construction vehicle can do more than miles of traffic cones."
> — The Conveyance Manifesto

A Compose Multiplatform design system built on the [Conveyance Manifesto](https://github.com/HereLiesAz/Conveyance/).

This is not a component kit. It is a philosophy, encoded as a type system.

---

## What makes this different

Every design library gives you tokens and components. Convey gives you constraints.

The constraints enforce what the Manifesto demands:

**1. Motion carries meaning, or it carries nothing.**

```kotlin
// Wrong — a raw spec that means nothing to anyone reading the code:
animateFloatAsState(target, spring(stiffness = 380f, dampingRatio = 0.8f))

// Right — a declared meaning that can be audited, changed in one place, and read:
animateFloatAsState(target, grammar["navigate"])
```

`ConveyGrammar` is the motion vocabulary for your surface. Every animation must use a declared meaning. Unknown meanings throw at the call site, immediately — unconditionally, on every platform and in every build type (`ConveyGrammar.get` calls Kotlin's own `error(...)`; there is no debug guard and no violation-handler indirection). Not at render time. Not silently.

**2. One element is one thing across all its states.**

```kotlin
// Wrong — three components for three states:
if (loading) Spinner() else if (success) Checkmark() else SubmitButton()

// Right — one element that becomes its states:
ConveyStateHost(
    state = submitState,
    targetShape = if (loading || success) ConveyShape.Circle else ConveyShape.Large,
    targetWidth = if (loading || success) 52.dp else 160.dp,
    targetColor = when { success -> ConveyColor.Success; else -> ConveyColor.Primary },
) { state ->
    when (state) {
        Idle -> Text("Submit")
        Loading -> Spinner()
        Success -> Checkmark()
    }
}
```

The user never sees a new element appear. They see their action acknowledged by the same element they touched. That continuity is the information. The morph IS the message.

**3. Hierarchy is enforced, not suggested.**

```kotlin
// This reports a violation if another Hero exists on the same surface:
Modifier.conveyWeight(ConveyWeight.Hero)

// The registry tracks everything. The audit tells you what you have:
registry.snapshot()
// ConveyWeight Snapshot:
//   Hero:      1  (max 1)
//   Primary:   2  (max 3)
//   Secondary: 7
//   Ghost:     3
```

"When everything is primary, nothing is primary." `ConveyWeightRegistry` makes this structural.

A violation goes to `ConveySystem(onViolation = ...)` if you supplied one; otherwise to the platform default, which is **deliberately asymmetric**: Android has a runtime debug/release signal (the host app's `FLAG_DEBUGGABLE`, read at process start by `ConveyInitProvider`) and so throws `ConveyViolationException` in debug and logs in release, while JVM desktop, wasmJs and iOS have no equivalent flag and therefore always throw. If you want the logging behaviour on those targets, pass your own `onViolation`.

**4. Every element must declare its purpose.**

```kotlin
ConveyConstruct(
    purpose = "Advance the user to the next step in checkout",
    weight = ConveyWeight.Hero,
    produces = ConveyOutcome.Navigate("checkout/payment"),
) {
    Button(onClick = { goToPayment() }) { Text("Continue") }
}
```

`ConveyConstruct.audit()` produces a complete map of every declared element on the surface. If you cannot read that map and understand the screen, the screen is not finished.

**5. Elements teach themselves, once.**

```kotlin
FloatingActionButton(
    modifier = Modifier.conveyAffordance(
        ConveyAffordance.PressHint(delay = 800L)
    )
)
```

The FAB performs a subtle press animation 800ms after appearing. The user sees it move and understands: this can be pressed. Then it never does that again. One lesson. Trust.

---

## The grammar is the contract

Before any other API, define your grammar:

```kotlin
val grammar = rememberConveyGrammar {
    meaning("navigate", "User moved to a different place") {
        spring(stiffness = 380f, dampingRatio = 0.82f)
    }
    meaning("confirm", "System acknowledged user input") {
        spring(stiffness = 620f, dampingRatio = 0.74f)
    }
    meaning("dismiss", "Content left — its job is done") {
        tween(180, easing = FastOutLinearInEasing)
    }
    meaning("morph", "One element became another") {
        spring(stiffness = 280f, dampingRatio = 0.78f)
    }
    meaning("error", "Wrong. Stop. Attend to this.") {
        snap() // errors do not animate — they interrupt
    }
}

ConveySystem(grammar = grammar) {
    // Your UI
}
```

The default grammar declares eleven meanings: `navigate`, `reveal`, `confirm`, `dismiss`, `morph`, `load`, `error`, `delight`, plus `refuse` (a short shake in place), `yield` (one period of an element working in place) and `tell` (the single pulse that teaches a gesture). `ConveyGrammar.scaled(speed)` multiplies every motion's pace and `ConveyGrammar.reduced()` collapses every motion to a snap; `ConveySystem(style = ...)` applies whichever its `ConveyStyle` asks for.

Read the grammar out loud. If it does not sound like a description of what the user experiences, revise it. The grammar is documentation that the compiler enforces.

---

## Package structure

```
compose.conveyance
├── ConveyGrammar          — Motion vocabulary. The central contract.
├── ConveyStyle            — The customization levers as one value: tone (mono or accent), shape
│                            family, density, motion speed, reduce-motion. Read from
│                            `LocalConveyStyle`; provide via `ConveySystem(style = ...)`.
├── ConveyMorph            — Persistent identity morphing between shapes and colors.
├── ConveyWeight           — Visual hierarchy enforcement (Hero/Primary/Secondary/Ghost).
│                          (`ConveyWeight.Ghost` is a decorative/inert hierarchy tier -- NOT
│                          the manifesto's "Ghost" undo-residue concept, which this library
│                          implements separately as ConveyReversal.)
├── ConveyEmployment       — Law 4 enforcement: every element declares >=4 of the 11 ConveyJobs
│                            (Invite/Locate/Progress/Report/Identify/Group/Separate/Warn/Confirm/
│                            Navigate/Interrupt) or is explicitly ambient, budgeted per surface.
│                            Same registry pattern as ConveyWeight.
├── ConveyAffordance       — Self-revealing interactivity. Teaches once, then trusts.
├── ConveyInteraction      — Ripple, press, long-press, swipe.
├── ConveyTransform        — Scale, lift, rotate, slide — with grammar-driven specs.
├── ConveyLife             — Continuous idle motion for chrome that reports "alive now."
├── ConveyKineticText      — Text as a composable, not a label: per-glyph life and burst.
│                            (also: ConveyKineticSentence — per-word motion from ConveyVerbClass,
│                            disambiguated per-sentence)
├── ConveyVerb             — Deterministic verb → ConveyLife classification over real Princeton
│                            WordNet + VerbNet data (ConveyVerbClass, ConveyVerbLexicon), incl.
│                            Simplified Lesk WSD; see docs/kinetic-text-verb-classification.md
│                            and internal/ConveyVerbData.kt (generated, do not hand-edit). Also:
│                            ConveyVerbClass.toEventTimeline() reduces a classified verb onto a
│                            ConveyVerbEventTimeline (approaches/contactAtEnd/continuousNoContact/
│                            possessionTransfer) — the physical-event decomposition ConveySvoScene's
│                            force simulator drives from; see the "Implementation status" section
│                            of docs/Procedural Animation of Subject-Verb-Object Typography.md for
│                            exactly which of those four booleans the simulator actually reads.
├── ConveyNoun             — Deterministic noun → (animacy, count/mass) classification over the
│                            same Princeton WordNet 3.0 data and Simplified Lesk WSD shape as
│                            ConveyVerb (ConveyNounProperties, ConveyNounLexicon), backed by
│                            internal/ConveyNounData.kt (generated, do not hand-edit). See docs/
│                            Procedural Animation of Subject-Verb-Object Typography.md.
├── ConveySvoScene         — Orchestrating composable: parseSvoHeuristic splits a sentence into
│                            subject/verb/object, ConveyNounLexicon classifies the nouns,
│                            ConveyVerbClass.toEventTimeline drives foundation/ConveyForceDynamics'
│                            pure-Kotlin simulator to move the subject toward the object, collide,
│                            squash/stretch, and (for an animate subject) bob/tilt in a gait
│                            approximation. Falls back to ConveyKineticSentence when the heuristic
│                            can't confidently split the sentence.
├── ConveyPractice         — Practice-decay (§6.3): ConveyPracticeRegistry counts an element's
│                            genuine operations; conveyPracticeDecay() turns that count into a
│                            1f->floor multiplier; AnimationSpec.decayed() spends it shortening a
│                            tween or stiffening a spring, and conveyPracticedAffordance() spends
│                            it silencing a Tell after the first real operation. In-memory/
│                            session-scoped by default, like every other registry here --
│                            ConveyPracticeRegistry.seed() is the hook for your own persistence.
├── ConveyProvider         — ConveySystem root. Activates all enforcement.
│
├── foundation/
│   ├── ConveyState        — The nine states every element speaks (Rest, Pressed, Focused,
│   │                        Selected, Blocked, Yielding, Settled, Refused, Residue), ConveyLabels
│   │                        (words per state) and ConveyStateController (drives the transient ones).
│   ├── ConveyStateMotion  — Modifier.conveyStateMotion / conveyFocusRing: the engine that moves an
│   │                        element the way its state says, using only grammar meanings.
│   ├── ConveyStateHost    — Single element across multiple states.
│   ├── ConveyFab          — The morphing FAB. The canonical Conveyance hero.
│   ├── ConveyConstruct    — Purpose declaration and surface auditing.
│   ├── ConveyAttentionGrid — A grid where the attended tile IS Primary, and escalates to Hero.
│   ├── ConveyMorphControl — A control that becomes a structurally different control on demand.
│   ├── ConveyEscort       — Replaces disabled controls: a ConveyGate knows where its blocking
│   │                        condition lives, and a blocked ConveyEscorted performs a Refuse
│   │                        shake then carries the surface to that location instead of doing
│   │                        nothing or greying out.
│   ├── ConveyReversal     — Replaces confirm dialogs/undo snackbars: a destroyed item collapses
│   │                        in place into a reversible residue for a window, instead of a modal
│   │                        or a bottom-of-screen undo bar. (Not ConveyGhost -- that name is
│   │                        already ConveyWeight.Ghost, a different, unrelated concept.)
│   ├── ConveyYield        — Replaces spinners/progress bars/skeletons: the engaged element
│   │                        deforms (fills + compresses) proportionally or rhythmically in
│   │                        place via Modifier.conveyYield, rather than a separate progress
│   │                        object appearing beside it.
│   ├── ConveyEnter        — Law 2 (Continuity) for navigation: a destination grows from the
│   │                        Modifier.conveyOrigin-marked element that led to it (a scale/
│   │                        translate approximation of a shared-element transition) instead of
│   │                        appearing via cross-fade or teleport. Not visually verified against
│   │                        a real display -- see the doc comment.
│   ├── ConveyOffer        — The framework's Act, offered: composes ConveyConstruct (purpose/
│   │                        weight/outcome) + ConveyEscort (gate) + ConveyStateHost
│   │                        (Invite/Progress/Success/Failure/Interrupted, all one element) into
│   │                        the single declaration the framework's Act model calls for. A
│   │                        destructive act's inverse is ConveyReversal wrapping this, not a
│   │                        parameter on it -- see the doc comment's two worked examples.
│   │                        Publishes Role.Button, an onClick action labelled with the purpose
│   │                        (`onClickLabel` overrides), the phase as stateDescription via the
│   │                        overridable `phaseDescription` (default tokens from
│   │                        `defaultConveyOfferPhaseDescription`: ready / in progress /
│   │                        succeeded / failed / interrupted) and a polite live region. Never
│   │                        marked disabled: a gated act still escorts, a settled one no-ops.
│   │                        Optional `contentDescription` names an icon-only act.
│   ├── ConveyMigration    — Replaces empty-state illustrations and their explanatory paragraphs:
│   │                        an empty collection's creation control sits full-size, centered, in
│   │                        the space the collection will occupy; on first use it relocates to
│   │                        its permanent corner and shrinks -- one element, no instructions.
│   ├── ConveyForceDynamics — Pure-Kotlin 2D force-dynamics primitives with no external physics
│   │                        engine dependency: Vec2, attraction/repulsion, circle-circle collision
│   │                        (ConveyForceDynamics), a symplectic-Euler rigid body (ConveyRigidBody),
│   │                        a scalar damped-harmonic "soft body" wobble (ConveySpringMassBody), and
│   │                        a periodic bob/tilt gait approximation (ConveyGaitOscillator). Built
│   │                        for, and consumed by, ConveySvoScene.
│   ├── ConveyTopographicalLayout — Static (non-animated) procedural layout (staircase, spiral,
│   │                        ring...) that picks its own shape from a sentence's own verb via
│   │                        ConveyVerbLexicon.topographicalCategory.
│   ├── ConveyListItem     — A row: leading/trailing slots, title/subtitle, weight-aware,
│   │                        ripple + press feedback when clickable. The most common visual object.
│   ├── ConveyCard         — A weight-aware surface. Elevation follows the channel table's
│   │                        meaning (reversibility), not decoration -- see the doc comment.
│   ├── ConveyAvatar       — Circular identity representation: caller-supplied content (typically
│   │                        an image), falling back to a name's initials when there's none yet.
│   ├── ConveyBadge        — A dot or count anchored to another element's corner. Appearing/
│   │                        disappearing morphs; a genuine count change gets a confirm bounce.
│   ├── ConveyChip         — A compact selectable tag. Selected/unselected is a color morph, not
│   │                        a swapped background. Removal is a plain callback -- compose inside
│   │                        ConveyReversal yourself if a given chip's removal should be undoable.
│   │                        An interactive chip (onClick/onRemove set) is one merged, focusable
│   │                        node: `role` (default Role.Checkbox with On/Off from `selected`;
│   │                        Role.RadioButton exposes `selected`; Role.Button has no state), a
│   │                        2dp on-surface focus ring, Enter/Space to activate, Delete/Backspace
│   │                        and a `removeLabel` custom action to remove, and `minTouchTarget`
│   │                        (default 48dp, Dp.Unspecified opts out). A chip with no callbacks is
│   │                        decorative and publishes no semantics.
│   ├── ConveySwitch       — A toggle whose thumb is one persistent element that slides and morphs
│   │                        color between states, never swapped for a different drawable.
│   ├── ConveySegmentedControl — Selection among fixed equal-width options via one persistent
│   │                        sliding indicator, not separate per-option highlighting.
│   ├── ConveyTopBar       — Structural chrome: leading slot, weight-declared title, action row.
│   └── ConveyNavigationBar — Bottom/rail navigation with the same sliding-indicator principle as
│                            ConveySegmentedControl: a pill moves to sit behind the selected
│                            destination's icon, rather than recoloring each in place.
│
└── tokens/
    ├── ConveyMotion       — Spring presets named for what they communicate.
    ├── ConveyShape        — Corner radius tokens named for what they signal.
    ├── ConveyColor        — Semantic role-based color system.
    └── ConveySize         — Proportional spacing and component sizes.
```

---

## What this library will not do

- Provide a pre-built color palette. Your brand colors are not ours to choose.
- Replace your typography system. Typography belongs to your product.
- Work correctly if you bypass the grammar. That is the point.
- Make bad UX beautiful. Convey encodes good UX principles. Beauty is yours.

---

## Compliance

A Convey surface is compliant with the Conveyance Manifesto when:

- [ ] Every animation uses a declared grammar meaning
- [ ] Exactly one element carries `ConveyWeight.Hero`
- [ ] No more than `maxPrimary` elements carry `ConveyWeight.Primary`
- [ ] Every Primary and Hero element has a declared `ConveyOutcome`
- [ ] Every interactive element has either a `ConveyAffordance` or `conveyInert()`
- [ ] `ConveyConstruct.audit()` can be read and understood in under 60 seconds
- [ ] The grammar has 11 or fewer meanings (`ConveyGrammar.MAX_RECOMMENDED_MEANINGS`; `audit()` warns past it)

If any of these are false, the surface is not finished.
