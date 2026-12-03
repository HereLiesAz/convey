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
// If a second Heroic element is visible on the same surface, the outline demotes one rung
// and the contest is reported once:
Modifier.conveyWeight(ConveyWeight.Heroic)

// The registry tracks everything. The audit tells you what you have:
registry.snapshot()
// ConveyWeight Snapshot:
//   Heroic:     1  (at most 1)
//   Primary:    2
//   Secondary:  7
//   Tertiary:   1
//   Supporting: 3
```

A title is only a title when it is singular, so only `Heroic` is limited, to one visible element.
There is no quota on the other levels. A contest resolves through the demotion ladder
(`Heroic -> Primary -> Secondary -> Tertiary -> Supporting`): `resolvedWeight(id)` is what the
outline can present, `declaredWeight(id)` is what you said, and nothing is rewritten.

A finding goes to `ConveySystem(onViolation = ...)` if you supplied one, otherwise to the platform log; it never throws unless you pass `ConveySystem(strict = true)`, which throws `ConveyViolationException` after reporting. Nothing is inferred from the build type. Only elements that are on screen count, each `ConveySystem` has its own registry, and a contest must outlast about a second (a screen transition overlaps two Heroics briefly) before it is reported.

**4. Every element must declare its purpose.**

```kotlin
ConveyConstruct(
    purpose = "Advance the user to the next step in checkout",
    weight = ConveyWeight.Heroic,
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
├── ConveyWeight           — The five-level emphasis outline (Heroic/Primary/Secondary/Tertiary/
│                            Supporting). Only Heroic is limited, to one visible element; a
│                            contest demotes the outline one rung and is reported once.
│                            ("Ghost" now means only the undo-residue concept, ConveyReversal.)
├── ConveyEmployment       — `employment.four-jobs`: every element earns >=4 of the 12 ConveyJobs
│                            or is explicitly ambient (no budget). Invite/Locate/Identify/Receive are
│                            derived by components and cannot be declared by hand. Per ConveySystem.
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
├── ConveySvoScene         — Orchestrating composable: parseSvo (ConveySvoParser.kt, a scored
│                            chunker that declines rather than guess) picks the subject, verb and
│                            object out of a sentence that stays on screen as ordinary text;
│                            ConveyNounLexicon classifies the nouns and ConveyVerbClass
│                            .toEventTimeline drives ConveySvoSimulation (fixed-step, pure, on
│                            foundation/ConveyForceDynamics) to move the subject toward the object,
│                            collide, squash/stretch, bob/tilt in a gait approximation for an
│                            animate subject, and return home. Falls back to ConveyKineticSentence
│                            when the chunker declines.
├── ConveyLexicons         — warmUp()/isLoaded: parses the verb and noun data once, off the main
│                            thread. About 0.2 s / 6 MB (verbs) and 0.4-0.5 s / 45-50 MB (nouns) on
│                            a cold desktop JVM; kinetic composables show plain text until done.
├── ConveyMotionPolicy     — Full / Economy / Rest: how much unprompted motion the kinetic layer
│                            may make, defaulting to the platform's reduced-motion setting
│                            (rememberConveyMotionPolicy, ConveyMotionPolicyProvider). Consulted by
│                            ConveyLife, ConveyKineticText, ConveySvoScene and ConveyBody.
├── ConveyLifeMotion / ConveyGraphemes — the pure frame math behind Modifier.conveyLife, and
│                            grapheme-cluster splitting so emoji and combining marks animate whole.
├── SteppedUnits           — Number.pw/ph/psp: window-relative dp/sp snapped to steps, configured
│                            through ConveySteppedConfig / LocalConveySteppedConfig.
├── AzrienochFont / AzrienochKineticText — azrienochFontFamily (variable-font axes as a FontFamily)
│                            and AzrienochKineticText. Package compose.conveyance; they used to be
│                            in a stray package. See CONVEY_KINETIC_SETUP.md.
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
│   │                        or a bottom-of-screen undo bar. (Not ConveyGhost -- "Ghost" is
│   │                        this concept's name in the manifesto, kept off the type to avoid a clash.)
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
│   ├── ConveyDesign / ConveyDesignPage — "The Design Block": ConveyDesignLine lists (title/
│   │                        header1-3/body) are solved so the block's (or page's) silhouette
│   │                        reads as balanced, adjusting size, weight, condensation and tracking
│   │                        through Azrienoch's wght/wdth axes. ConveyDesignSolver is pure
│   │                        (widths in dp, optional ConveyDesignMeasure); the composables size to
│   │                        the width they are given and take a `measure`.
│   ├── ConveyActText / ConveyDecoratedText — Text as an Act: a persistent underline marker plus
│   │                        a one-time kinetic Tell for an unpracticed instance, gated by
│   │                        ConveyPracticeRegistry. A DESIGN line with isAct renders through it.
│   ├── ConveyBody         — "The Body Block": Paragraph/Quote lines classified word by word,
│   │                        driving idle motion and per-word Azrienoch weight, with a scroll-linked
│   │                        entrance. The classification always applies; the motion is bounded by
│   │                        ConveyMotionPolicy (maxMotion defaults to Economy), and nothing moves
│   │                        under Rest.
│   ├── ConveyScrollParallax — Scroll position -> transform: Modifier.conveyScrollParallax with a
│   │                        ConveyParallaxViewport, read in the draw phase so a scroll recomposes
│   │                        nothing. The LayoutCoordinates overload is deprecated.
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
    ├── ConveySize         — Proportional spacing and component sizes.
    ├── ConveyType         — The library's own typeface, Azrienoch (a variable font with wght/
    │                        wdth/SERF/GRAD axes): conveyTypeFontFamily(ConveyTypeVariation) bakes
    │                        one axis point into a FontFamily. wght/wdth work everywhere; see the
    │                        file for the per-platform caveat on SERF/GRAD.
    └── ConveyExpressiveType — The M3 15-step type scale with named aliases.
```

---

## What this library will not do

- Provide a pre-built color palette. Your brand colors are not ours to choose.
- Replace your typography system wholesale. Everything that draws text takes your own
  `TextStyle`, with two exceptions that do choose a face: `ConveyDesign`/`ConveyDesignPage` and
  `ConveyBody` render in Azrienoch (`ConveyType`), because their weight and condensation come
  from its axes. Use them or don't.
- Work correctly if you bypass the grammar. That is the point.
- Make bad UX beautiful. Convey encodes good UX principles. Beauty is yours.

---

## Compliance

A Convey surface is compliant with the Conveyance Manifesto when:

- [ ] Every animation uses a declared grammar meaning
- [ ] At most one visible element carries `ConveyWeight.Heroic`
- [ ] Every Primary and Heroic element has a declared `ConveyOutcome`
- [ ] Every interactive element has either a `ConveyAffordance` or is declared ambient (`conveyInert()`)
- [ ] `ConveyConstruct.audit()` can be read and understood in under 60 seconds
- [ ] The grammar has 11 or fewer meanings (`ConveyGrammar.MAX_RECOMMENDED_MEANINGS`; `audit()` warns past it)

If any of these are false, the surface is not finished.
