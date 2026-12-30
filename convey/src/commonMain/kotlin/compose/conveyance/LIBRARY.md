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

~~~kotlin
// Wrong — a raw spec that means nothing to anyone reading the code:
animateFloatAsState(target, spring(stiffness = 380f, dampingRatio = 0.8f))

// Right — a declared meaning that can be audited, changed in one place, and read:
animateFloatAsState(target, grammar["navigate"])
~~~

`ConveyGrammar` is the motion vocabulary for your surface. Every animation must use a declared meaning. Unknown meanings throw at the call site, immediately — unconditionally, on every platform and in every build type (`ConveyGrammar.get` calls Kotlin's own `error(...)`; there is no debug guard and no violation-handler indirection). Not at render time. Not silently.

**2. One element is one thing across all its states.**

~~~kotlin
// Wrong — three components for three states:
if (loading) Spinner() else if (success) Checkmark() else SubmitButton()

// Right — one element that becomes its states, and works in place instead of spawning a spinner:
ConveyStateHost(
    state = submitState,
    targetShape = if (success) ConveyShape.Circle else ConveyShape.Large,
    targetWidth = if (success) 52.dp else 160.dp,
    targetColor = when { success -> ConveyColor.Success; else -> ConveyColor.Primary },
    modifier = Modifier.conveyYield(if (loading) ConveyYield.Indeterminate() else ConveyYield.Idle),
) { state ->
    when (state) {
        Idle -> Text("Submit")
        Loading -> Text("Submitting")
        Success -> Icon(Icons.Default.Check, contentDescription = null)
    }
}
~~~

The user never sees a new element appear. They see their action acknowledged by the same element they touched. That continuity is the information. The morph IS the message.

**3. Hierarchy is enforced, not suggested.**

~~~kotlin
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
~~~

A title is only a title when it is singular, so only `Heroic` is limited, to one visible element.
There is no quota on the other levels. A contest resolves through the demotion ladder
(`Heroic -> Primary -> Secondary -> Tertiary -> Supporting`): `resolvedWeight(id)` is what the
outline can present, `declaredWeight(id)` is what you said, and nothing is rewritten.

Emphasis belongs to Acts, so `ConveyOffer` claims its own `weight` and presents only the resolved
level: its content reads it from `LocalConveyResolvedWeight`, and the act publishes it as the
`ConveyResolvedWeightKey` semantics property. While a second Heroic is on screen that is one rung
lower; when the contender leaves it is the declaration again. Only the expressive badges, tile and
offer colour from it; nothing else in the library draws it (emphasis is not colour or size; how a level looks is the product's call). Do not also put
`Modifier.conveyWeight` on a `ConveyOffer`, or the one Act is counted twice. `ConveyCard`,
`ConveyListItem` and `ConveyTopBar` (`titleWeight`) still take and claim a weight for
compatibility; they are not Acts, and they present the resolved level the same way.

An Act declared in conveyance-core's model carries its emphasis itself: `ConveyOffer(act = ...)`
claims `act.emphasis.toConveyWeight()` (core's `ActEmphasis` and `ConveyWeight` are the same five
rungs), so there is no `weight` parameter on that overload. Core's default emphasis is
`Supporting`, not the `Secondary` the `weight` parameter defaults to.

~~~kotlin
val send = Act.send(
    id = "invoice.send",
    subject = SubjectId("invoice.41"),
    to = ElementId("client.avatar"),
    requires = listOf(Gate(id = "recipient.chosen", livesAt = ElementId("recipient")) { recipient != null }),
    emphasis = ActEmphasis.Primary,
)

OutlinedTextField(recipient.orEmpty(), { recipient = it }, Modifier.conveyGateLocation(ElementId("recipient")))
ConveyOffer(act = send, purpose = "Send the invoice", phase = phase, onInvoke = { act -> startSending(act) }) {
    Text("Send")
}
~~~

A finding goes to `ConveySystem(onViolation = ...)` if you supplied one, otherwise to the platform log; it never throws unless you pass `ConveySystem(strict = true)`, which throws `ConveyViolationException` after reporting. Nothing is inferred from the build type. Only elements that are on screen count, each `ConveySystem` has its own registry, and a contest must outlast about a second (a screen transition overlaps two Heroics briefly) before it is reported.

**4. Every element must declare its purpose.**

~~~kotlin
ConveyConstruct(
    purpose = "Advance the user to the next step in checkout",
    weight = ConveyWeight.Heroic,
    produces = ConveyOutcome.Navigate("checkout/payment"),
) {
    Button(onClick = { goToPayment() }) { Text("Continue") }
}
~~~

`ConveyConstruct.audit()` produces a complete map of every declared element on the surface. If you cannot read that map and understand the screen, the screen is not finished.

**5. Elements teach themselves, once.**

~~~kotlin
FloatingActionButton(
    modifier = Modifier.conveyAffordance(
        ConveyAffordance.PressHint(delay = 800L)
    )
)
~~~

The FAB performs a subtle press animation 800ms after appearing. The user sees it move and understands: this can be pressed. Then it never does that again. One lesson. Trust.

---

## The grammar is the contract

`ConveySystem` uses `ConveyGrammar.Default` unless you give it one. A grammar you write from
scratch must declare every meaning the library's own elements look up — `navigate`, `reveal`,
`confirm`, `dismiss`, `morph`, `delight`, `refuse`, `yield` and `tell` — or the first element that
needs a missing one throws:

~~~kotlin
val grammar = rememberConveyGrammar {
    meaning("navigate", "User moved to a different place") {
        spring(stiffness = 380f, dampingRatio = 0.82f)
    }
    meaning("reveal", "Content came to the user") {
        spring(stiffness = 200f, dampingRatio = 0.9f)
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
    meaning("delight", "A key achievement") {
        spring(stiffness = 260f, dampingRatio = 0.4f)
    }
    meaning("refuse", "Not now, and here is where to fix it") {
        tween(260, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
    }
    meaning("yield", "Busy, in place, for as long as it takes") {
        tween(1100, easing = FastOutSlowInEasing)
    }
    meaning("tell", "One pulse that teaches a gesture") {
        tween(1400, easing = FastOutSlowInEasing)
    }
    meaning("error", "Wrong. Stop. Attend to this.") {
        snap() // errors do not animate — they interrupt
    }
}

ConveySystem(grammar = grammar) {
    // Your UI
}
~~~

To keep the defaults and only add meanings, use `ConveyGrammar.Default.extend { ... }`; it refuses
to redeclare a meaning the grammar already has.

The default grammar declares eleven meanings: `navigate`, `reveal`, `confirm`, `dismiss`, `morph`, `load`, `error`, `delight`, plus `refuse` (a short shake in place), `yield` (one period of an element working in place) and `tell` (the single pulse that teaches a gesture). Nothing in the library looks up `load` or `error`; they are there for your own motion. `ConveyGrammar.scaled(speed)` multiplies every motion's pace and `ConveyGrammar.reduced()` collapses every motion to a snap; `ConveySystem(style = ...)` applies whichever its `ConveyStyle` asks for.

Read the grammar out loud. If it does not sound like a description of what the user experiences, revise it. The grammar is documentation that the compiler enforces.

---

## Package structure

~~~
compose.conveyance
├── ConveyGrammar          — Motion vocabulary. The central contract.
├── ConveyStyle            — The customization levers as one value: tone (mono or accent), shape
│                            family (`ConveyShapeSet`: a pair of any two shapes, control and
│                            surface; presets Pill, Soft, Organic and Rectangle; the small round
│                            affordances of Chip, NavigationBar, Notice, Rail and Tabs follow its
│                            control shape; detail in docs/SHAPES-AND-WIGGLE.md), fontFamily (the
│                            typeface ConveySystem provides to its text; null = ambient), density, motion speed, reduce-motion. Read from
│                            `LocalConveyStyle`; provide via `ConveySystem(style = ...)`. A `Rest`
│                            motion policy reduces the provided grammar as reduce-motion does.
├── ConveyPalette          — The colours the core elements draw with, one per ConveyColor
│                            role; ConveyStyle.palette; override with
│                            `copy`. Default = ConveyColor. Detail: docs/PALETTE.md.
├── ConveyMorph            — Persistent identity morphing between shapes and colors.
├── ConveyAct              — The Act-first bridge to conveyance-core (com.hereliesaz.conveyance,
│                            an `api` dependency): mapping functions only, no copies of core's
│                            types. ActEmphasis <-> ConveyWeight (toConveyWeight/toActEmphasis),
│                            Verb.conveyMeaning / Act.conveyMeaning (reveal -> "reveal",
│                            enter/return -> "navigate", refuse -> "refuse", yield -> "yield",
│                            create/destroy/alter/send -> null), Gate.conveyEscortIdentity
│                            (its livesAt value) and Gate.toConveyGate(). ConveyOffer(act = ...)
│                            and ConveyReversal(act = ...) take a core Act.
├── ConveyWeight           — The five-level emphasis outline (Heroic/Primary/Secondary/Tertiary/
│                            Supporting). Only Heroic is limited, to one visible element; a
│                            contest demotes the outline one rung and is reported once.
│                            ("Ghost" now means only the undo-residue concept, ConveyReversal.)
├── ConveyEmployment       — `employment.four-jobs`: every element earns >=4 of the 12 ConveyJobs
│                            or is explicitly ambient (no budget). Invite/Locate/Identify/Receive are
│                            derived by components and cannot be declared by hand. Per ConveySystem.
├── ConveyJobAudit         — Whether the claim is true: ConveyJobWitness reads a semantics tree and
│                            reports jobs an element claims and does not do (contradicted) or has
│                            not yet been seen doing (unproven). For tests: `assertEmployed()`.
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
├── ConveyPractice         — Practice-decay (`practice.decay`): ConveyPracticeRegistry counts an element's
│                            genuine operations; conveyPracticeDecay() turns that count into a
│                            1f->floor multiplier; AnimationSpec.decayed() spends it shortening a
│                            tween or stiffening a spring, and conveyPracticedAffordance() spends
│                            it silencing a Tell after the first real operation. In-memory/
│                            session-scoped by default, like every other registry here --
│                            ConveyPracticeRegistry.seed() is the hook for your own persistence.
├── ConveyWiggle           — Idle-wiggle turn-taking: ConveyWiggleRegistry lets one element wiggle
│                            at a time (`tryBegin`/`end`) and enforces a quiet gap (default 2 s)
│                            after each, so wiggles never coincide or follow immediately.
│                            Ambient via `LocalConveyWiggleRegistry`; ConveySlider is the first
│                            user. Detail: docs/SHAPES-AND-WIGGLE.md.
├── ConveyActMotion        — Motion derived from the act: `ConveyGrammar.forAct(act, operationCount)`
│                            and `timingOf(verb)`.
├── ConveyInertia          — Bridges conveyance-core's derived inertia Weight (`weight.inertia`),
│                            stake-preserving practice-decay (`conveyPracticeFloorFor`), two-voice
│                            haptics (`ConveyHaptics` / `HapticVoice`), and zero-reflow Azrienoch
│                            `GRAD` optical grade (`conveyOpticalGradeFor`).
├── ConveyHabit            — Behavioral plasticity (`ConveyHabitState`): promotes repeated choices
│                            to the new `effectiveDefault` in place, with single-step reversal and
│                            threshold backoff so preferences are learned from use, not Settings.
├── ConveyConscienceBridge — Bridges live convey registries into conveyance-core's `Conscience`
│                            and `Census` (`conveyAuditFrame`, `ConveyActRegistry.toAuditFrame`,
│                            `assertConveySurfaceClean`). With `escorts`, every act's gates are
│                            audited against the locations marked on the surface.
├── ConveyActWords         — The words on an act, held against what it does, with the verb lexicon:
│                            `conveyPromiseOf`, `conveyWordsFinding`,
│                            `ConveyActRegistry.assertWordsMatchActs`. A test tool.
├── ConveyProvider         — ConveySystem root. Activates all enforcement. Takes grammar,
│                            enforceHierarchy, strict, onViolation, motionPolicy and style. A
│                            deprecated overload still accepts maxPrimaryWeight and ignores it:
│                            there is no Primary quota (`emphasis.no-quota`).
├── ConveyViolationException — Thrown, after reporting, only under `ConveySystem(strict = true)`.
│
├── foundation/
│   ├── ConveyState        — The nine states every element speaks (Rest, Pressed, Focused,
│   │                        Selected, Blocked, Yielding, Settled, Refused, Residue), ConveyLabels
│   │                        (words per state) and ConveyStateController (drives the transient ones).
│   ├── ConveyStateMotion  — Modifier.conveyStateMotion / conveyFocusRing: the engine that moves an
│   │                        element the way its state says, using only grammar meanings.
│   ├── ConveyStateHost    — Single element across multiple states. The same file has
│   │                        ConveySubmitButton (idle/loading/success/error in one button).
│   ├── ConveyFab          — The morphing FAB: grows to contain its actions instead of spawning a
│   │                        sheet. The Manifesto's canonical one-element example.
│   ├── ConveyConstruct    — Purpose declaration and surface auditing.
│   ├── ConveyAttentionGrid — A grid where the attended tile is Primary (the caller's content
│   │                        declares the weight) and a selected tile grows in place to fill the
│   │                        surface.
│   ├── ConveyMorphControl — A control that becomes a structurally different control on demand.
│   ├── ConveyActStage     — Plays what an act did, from core's Signature: `Modifier.conveyActTarget`
│   │                        marks where an act names, and on success a send or a creation travels
│   │                        there from its offer (`ConveyEnter(act = ...)` grows what it opened).
│   ├── ConveyEscort       — Replaces disabled controls: a ConveyGate knows where its blocking
│   │                        condition lives, and a blocked ConveyEscorted performs a Refuse
│   │                        shake (timed by the grammar's `refuse`, none under reduced
│   │                        motion) then carries the surface to that location instead of doing
│   │                        nothing or greying out. Modifier.conveyGateLocation(ElementId)
│   │                        marks the element a core Gate livesAt.
│   ├── ConveyReversal     — Replaces confirm dialogs/undo snackbars: a destroyed item collapses
│   │                        in place into a reversible residue for a window, instead of a modal
│   │                        or a bottom-of-screen undo bar. (Not ConveyGhost -- "Ghost" is
│   │                        this concept's name in the manifesto (`behavior.ghost`), kept off the
│   │                        type because the deprecated ConveyWeight.Ghost alias still exists.)
│   │                        ConveyReversal(item, state, act = ...) takes a core Act.destroy
│   │                        and defaults its window to core's Reversal.windowMillis(act)
│   │                        (4/10/30/60 s by scope); an irreversible act is refused.
│   ├── ConveyYield        — Replaces spinners/progress bars/skeletons: the engaged element
│   │                        deforms (fills + compresses) proportionally or rhythmically in
│   │                        place via Modifier.conveyYield, rather than a separate progress
│   │                        object appearing beside it. The fill is anchored at the trailing
│   │                        edge and recedes toward the leading edge (drawYieldFill): a
│   │                        leading-edge fill that grows end-ward reads as a download.
│   │                        The indeterminate loop follows ConveyMotionPolicy (`maxMotion`
│   │                        caps it): it loops under Full, plays once under Economy, and
│   │                        under Rest rests on a half-strength full-width tint.
│   ├── ConveyEnter        — `continuity.antecedent` for navigation: a destination grows from the
│   │                        Modifier.conveyOrigin-marked element that led to it (a scale/
│   │                        translate approximation of a shared-element transition) instead of
│   │                        appearing via cross-fade or teleport. Not visually verified against
│   │                        a real display -- see the doc comment. ConveyOriginRegistry keeps
│   │                        the `capacity` (256) most recently laid-out origins.
│   ├── ConveyOffer        — The framework's Act, offered: composes ConveyConstruct (purpose/
│   │                        weight/outcome) + ConveyEscort (gate) + ConveyStateHost, and claims
│   │                        its weight (emphasis is the Act's), presenting the resolved level
│   │                        through LocalConveyResolvedWeight and ConveyResolvedWeightKey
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
│   │                        Credits its own jobs (employment.four-jobs): Progress, Report,
│   │                        Confirm, Warn, Interrupt when interruptible, and the derived Invite.
│   │                        ConveyOffer(act = ..., purpose, phase, onInvoke = { act -> })
│   │                        builds the same offer from a core Act: its emphasis is the
│   │                        declared weight, its requires gate the press and a refused press
│   │                        escorts to the first unmet gate's livesAt, onInvoke receives the
│   │                        act. A reversible destroy offered outside a ConveyReversal (or in
│   │                        another act's) is reported through the system's handler. Inside a
│   │                        ConveySystem it also registers itself, its act, purpose and bounds
│   │                        in LocalConveyActRegistry, which ConveySummons reads.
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
│   │                        under Rest. Wrapped lines sit on a 1.5x line pitch (the Body step's
│   │                        16sp/24sp), in the per-word layout and the plain-text fallback alike.
│   ├── ConveyScrollParallax — Scroll position -> transform: Modifier.conveyScrollParallax with a
│   │                        ConveyParallaxViewport, read in the draw phase so a scroll recomposes
│   │                        nothing. The LayoutCoordinates overload is deprecated.
│   ├── ConveyTopographicalLayout — Static (non-animated) procedural layout (staircase, spiral,
│   │                        ring...) that picks its own shape from a sentence's own verb via
│   │                        ConveyVerbLexicon.topographicalCategory.
│   ├── ConveyListItem     — A row: leading/trailing slots, title/subtitle, a weight claim kept
│   │                        for compatibility (presented resolved; emphasis is an Act property),
│   │                        ripple + press feedback when clickable. The most common visual object.
│   ├── ConveyCard         — A surface. Its weight claim is kept for compatibility and presented
│   │                        resolved (emphasis is an Act property). Elevation follows the channel table's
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
│   ├── ConveyTopBar       — Structural chrome: leading slot, title, action row. `titleWeight` is
│   │                        a compatibility claim, presented resolved to the title.
│   ├── ConveyNavigationBar — Bottom/rail navigation with the same sliding-indicator principle as
│   │                        ConveySegmentedControl: a pill moves to sit behind the selected
│   │                        destination's icon, rather than recoloring each in place. A
│   │                        selectable group of Role.Tab nodes, the current one `selected`.
│   ├── ConveyScrubField   — A number you drag. Dragging pulls a dot out of the field on a line,
│   │                        under the finger along `axis` (Horizontal/Vertical/Both), narrowed by
│   │                        `direction` (Bidirectional/Up/Down/Left/Right); right and up count up.
│   │                        On release the dot lingers 120 ms, springs home on `delight` and the
│   │                        field gulps it (`confirm`). A press is a drag only once it passes the
│   │                        slop along the field's axis; one that goes across first is left to a
│   │                        parent scroll. Tap or Enter types a number (the default format keeps
│   │                        the range start's decimals, so 0.5..10.5 by 1 shows 1.5, not 2); text
│   │                        it cannot take is refused in place. A blur commits without taking focus
│   │                        back. `ConveyScrubSize.Diameter` derives font, dot
│   │                        and line from the diameter; `ConveyScrubSize.Type` derives the diameter
│   │                        from font size and padding. Dot and line take the outline colour, or
│   │                        the fill colour when there is no outline, drawn or not.
│   │
│   │  Eight mechanisms first built in convey-web and ported here at parity (same rules, numbers
│   │  and words; differences named per entry):
│   ├── ConveyFuse         — Replaces confirm-before-send dialogs and undo snackbars for an
│   │                        irreversible act whose commit can wait (Act.send, destroyIrreversibly).
│   │                        `ConveyFuseState.start(act)` lights it: a fuse burns along the element's
│   │                        own edge (clockwise from the top-left, following `shape`) for
│   │                        `conveyFuseLengthMillis(act)` (the residue window by scope, 4/10/30/60 s)
│   │                        while the caller holds the commit. A tap, Enter, Space or Escape reverts
│   │                        (`navigate`); burning out calls `onCommit`, plays a Confirm haptic and
│   │                        seals the edge (`confirm`). Focus pauses it. Smooth under Full, stepped
│   │                        once a second under Economy and Rest and under a style with
│   │                        `reduceMotion`. Leaving composition while burning
│   │                        commits. A reversible destroy is refused (it belongs in ConveyReversal).
│   ├── ConveyShoal        — Replaces checkboxes and bulk-confirm dialogs. Long press (600 ms) or
│   │                        Ctrl/Cmd-click starts a selection; then a click toggles, Shift-click
│   │                        extends; Space, Shift+arrows, Home/End, Ctrl/Cmd+A, Escape on the keyboard.
│   │                        Controlled (`selected`/`onSelect`). Selected items lean toward the
│   │                        selection's centroid (`conveyShoalLean`, on `morph`) and carry a 1 dp
│   │                        outline; the `acts` slot appears under the mass (`reveal`/`dismiss`).
│   │                        `ConveyShoalActsScope.destroySelection()` collapses the batch into one
│   │                        Ghost (`conveyGhostThickness`: 40 dp + 4 dp per further item, at most 100)
│   │                        that restores on click and commits through `onCommit` at the window's end.
│   │                        The Ghost takes focus (which holds the window) only after a keyboard
│   │                        delete from the batch or the acts, not after a pointer press.
│   ├── ConveySummons      — Replaces the command palette, help centre and "No results". A search
│   │                        field over the system's ConveyActRegistry: every ConveyOffer(act = ...)
│   │                        inside a ConveySystem registers there, so the list of things to do is
│   │                        derived from the surface. Typing lifts each match where it lives
│   │                        (`reveal`) and recedes the rest (`dismiss`); arrows move between matches,
│   │                        Enter chooses: it escorts (scroll, focus, one `tell` pulse), or presses
│   │                        the real offer once the act has been practised `fluentAfter` times. No
│   │                        match changes nothing and shakes the field once. An optional suspend
│   │                        `resolver` maps unknown words to known terms. An act's words are its
│   │                        verb, id, consequence fields and the offer's purpose (convey-web also
│   │                        reads invite text). An offer not placed on screen is not matched.
│   │                        No document-wide shortcut, unlike convey-web's `/`.
│   ├── ConveyTether       — Replaces offline banners and retry toasts. `ConveyTetherState.send(id,
│   │                        act)` takes a network act (a send) online or not: online it flies at
│   │                        once (`onSend`); offline the item hangs 15 % of the gap (at most 16 dp)
│   │                        toward its destination on a slack line (`reveal`). Setting `online`
│   │                        back to true tightens every line (`morph`) and flies them in order.
│   │                        The caller reports `land(id)` (line into the destination, `confirm`) or
│   │                        `refuse(id, reason)` (line back into the item, one shake, the reason
│   │                        laid out under it). A hanging item is a button: a tap, Enter, Space or
│   │                        a drag back past 40 dp takes it back (`onCancel`), and the tap does not
│   │                        also press a control inside it. Compose has no
│   │                        portable network signal, so `online` is the caller's to set.
│   │
│   ├── ConveyDogEar       — Replaces "Discard unsaved changes?". `ConveyDogEarState.fold(id, draft)`
│   │                        keeps an immutable draft and folds the top-right corner of the
│   │                        `Item(id, name)` it came from (`reveal`; `conveyDogEarSize`: 30 % of the
│   │                        row's shorter side, 12 to 28 dp). `resume(id)` hands the draft back and
│   │                        opens the fold (`navigate`). A tap, Enter or Space presses it flat
│   │                        (`confirm`) and calls `onCommit` (an optional `alter`/`create`/`send` act
│   │                        words it: "Draft sent"). Dragging past 40 dp or Delete/Backspace tears it
│   │                        off (`dismiss`): the torn corner is a Ghost for 10 s that restores on a
│   │                        press, holds while focused and calls `onDiscard` at the end. Each fold is
│   │                        a button ("Draft kept for “Groceries”. Press to save it, Delete to
│   │                        discard it"); a polite live region says kept/saved/discarded/back; focus
│   │                        returns to the row. A draft needs no composed row. Each fold follows its
│   │                        row in Tab order; while one finger drags a fold, others are refused.
│   ├── ConveyPalimpsest   — Replaces sync-conflict modals. `ConveyPalimpsestState.compare(ours,
│   │                        theirs)` doubles only the `Field(key, text)`s whose values differ once
│   │                        whitespace is collapsed: both are printed over the field in its own type,
│   │                        out of register (`conveyPalimpsestOffsets`: 0.12 em by 0.08 em, theirs at
│   │                        55 % ink). Hover, focus or a press separates them half a line each way
│   │                        (`reveal`, back on `dismiss`) with each version's label. Dragging one
│   │                        75 % of the way home, or a tap/Enter on it, keeps it (`confirm`); the
│   │                        other stays as a 22 % Ghost for 10 s that reopens the conflict on a press,
│   │                        holds while focused, and calls `onCommit` at the end (also on comparing
│   │                        again and on leaving composition). A short drag swings back (`morph`).
│   │                        Words: "2 fields differ: Time, Place", "Yours: 7 pm. Press to keep".
│   │                        Not done: inputs and rich text as fields, more than two versions; the
│   │                        pointer separates only over the field's own box.
│   ├── ConveyAperture     — Replaces permission pre-prompts. A six-blade iris sits where the feed will
│   │                        be; nothing is asked on load, pressing it is the ask. Blades (`conveyApertureOpening`:
│   │                        hexagon of inradius `1.5 sin angle`) turn 0 closed, 4 on the hover/focus tell
│   │                        (skipped under Rest), 9 asking (`reveal`), 92 open (`reveal`). `request` returns
│   │                        the grant or throws `ConveyPermissionDenied`/`ConveyPermissionMissing`; a
│   │                        refusal shuts it, shakes once (`refuse`) and says why ("Camera blocked. Allow
│   │                        it in this device's settings"); pressing it again escorts to `escortTo`.
│   │                        `ConveyApertureState.gate` is satisfied while open, so an act can require it.
│   │                        The app reports `granted()`/`denied()`/`promptable()`/`startDenied()`.
│   │                        Content composes only while open. Jobs: Warn, Report; derived Invite,
│   │                        Locate, Receive.
│   ├── ConveyUnderstudy   — Replaces onboarding carousels. An empty collection shows one example of
│   │                        itself (`example`, with `Step`s), performs it once, when first scrolled
│   │                        into view (grows from the `conveyOrigin(origin)` control, pulses each step, all on `tell`), rests at
│   │                        55 % with a dashed edge (`dismiss`) and reads aloud ("Example note:
│   │                        Groceries. Swipe to archive"); it is not operable. The first real item folds
│   │                        it to a 28 dp Ghost strip for 10 s (press to bring it back, focus holds the
│   │                        window, the end calls `onDismiss`); a list that starts full never shows it.
│   │                        Jobs: Report; derived Invite, Identify, Locate.
│   │
│   │  Master-Detail archetype & cross-archetype substrates:
│   ├── ConveyPleat        — Continuous in-place depth (`Folded`/`Peek`/`Full`) replacing push/pop
│   │                        detail screens and rigid 2-pane splits.
│   ├── ConveyBench        — Temporary side-by-side working surface (`capacity` items) replacing
│   │                        tab-sprawl; releasing returns an item to its collection slot.
│   ├── ConveyThread       — On-demand relational gathering (`Anchor`/`Related`/`Receded`) over
│   │                        `ConveyThreadLink`s without switching views.
│   ├── ConveySweep        — Whole-surface `Triage` <-> `Deep` posture shift built on
│   │                        `ConveyNucleationHost`.
│   ├── ConveyReturnPin    — Spatial margin tabs ordered by scroll position for half-finished work,
│   │                        flattening away on completion.
│   ├── ConveyBaton        — Durable-process handoff (`one-element.durable-process`): pinches off a
│   │                        flying capsule from `conveyOrigin` to `ConveyBatonDock` once work
│   │                        outlives its originating control.
│   ├── ConveyTug          — Elastic blast-radius preview (`test.necessary-detail`), unified with
│   │                        `ConveyThreadLink` via `importThreadLinks`.
│   ├── ConveySieve        — Zero-dead-end faceted filtering with in-body yield fills, contradiction
│   │                        escort, and atomic pivot Ghosts.
│   ├── ConveyChemistry    — Verbs emerge from contact between `ConveyValence` reagents
│   │                        (`ConveyReaction` arc on match, `refuse` repel on mismatch).
│   ├── ConveyProse        — Executable living sentences (`Literal`, `Choice`, `Quantity`, `Action`)
│   │                        replacing wizards and rule builders.
│   ├── ConveyNucleation   — Phase-transition modes sweeping outward from the touched seed with
│   │                        `meltThreshold` hysteresis on exit.
│   ├── ConveyBurn         — Prescribed-burning workspace composting (`ConveyBurnEdge`): folds cold
│   │                        underbrush into one reversible Ghost strip while leaving living items untouched.
│   │
│   │  Multi-Step Commitment archetype (Checkout / Deploy / Booking / Approvals):
│   ├── ConveyLedger       — Live running consequence spine (`ConveyLedgerState`) updated in place
│   │                        on every choice, replacing blind "Step 1 of 5" rails.
│   ├── ConveyCheckpoint   — Non-linear gate-aware stages (`ConveyCheckpointState`): open in any
│   │                        order, compress satisfied stages to their committed fact, escort to unmet.
│   ├── ConveyStaging      — Partial readiness and hold-back (`ConveyStagingState`): ready items
│   │                        commit immediately while blocked items detach beside their gate.
│   ├── ConveySeal         — Inertia-derived commitment gesture (`conveySealDurationMillis`): press
│   │                        duration scales with core `Act.weight` and `Act.reversible`.
│   ├── ConveyReceipt      — Living post-commit Subject (`ConveyReceiptState`): folds in place once
│   │                        sealed, carrying live status and reversal without a dead receipt screen.
│   │
│   │  Exploration / Comparison / Discovery archetype (Catalog / Search / Travel / Packages):
│   ├── ConveyTradeoff     — Multi-axis live ranking (`ConveyTradeoffState`): tilt axis weights to
│   │                        re-rank in place and surface each item's winning edge.
│   ├── ConveyDelta        — Baseline-relative comparison (`ConveyDeltaReadout`, `conveyDeltaText`):
│   │                        expresses specs relative to a chosen anchor ("-$40", "+12 min", "Same").
│   ├── ConveyShortlist    — Live convergence pool (`ConveyShortlistState`): narrow candidates in
│   │                        place with 10 s reversible Ghosts on knockout.
│   ├── ConveyLens         — Whole-catalog attribute spotlight (`ConveyLensBar`, `conveyLensAttribute`):
│   │                        brings one spec forward across all visible items simultaneously.
│   ├── ConveyHorizonLine  — Adjustable cut-off bar (`ConveyHorizonLineState`): compresses items below
│   │                        the bar into a calm tail that unfolds in place without pagination.
│   │
│   │  Authoring / Editing / Composition archetype (Docs / Notes / Code / Long-Form):
│   ├── ConveyStrata       — Local in-place revision depth (`ConveyStrataState`): scrub a block's
│   │                        past states in place with Ghost restoration of newer strata.
│   ├── ConveyGraft        — Cut-free structural relocation (`ConveyGraftState`, `ConveyGraftSeam`):
│   │                        lift a block without clipboard loss and graft into any live seam.
│   ├── ConveyMargin       — Breathable in-place review (`ConveyMarginState`, `ConveyMargin`): quiet
│   │                        marginal tick that parts the document vertically for notes.
│   ├── ConveyFidelity     — Raw <-> Rendered swap at the halfway point (`ConveyFidelityState`, `ConveyFidelity`):
│   │                        peek under the hood in place without Edit/Preview tabs.
│   ├── ConveyScope        — Focus tunneling (`ConveyScopeState`, `ConveyScopeBlock`): compresses
│   │                        surrounding blocks into single-line landmarks while authoring one block.
│   │
│   │  Stateful elements. Every element below (and the eight evolved ones listed
│   │  above) renders a caller-owned `ConveyState` -- Rest, Pressed, Focused, Selected, Blocked,
│   │  Yielding, Settled, Refused, Residue -- plus `ConveyLabels` for the words, a `ConveyStyle`
│   │  and a `ConveyGrammar`. None keeps a hidden state of its own, none greys out, none shows a
│   │  spinner or a confirm dialog: Blocked leans toward its gate and says why, Yielding works in
│   │  place (trailing-edge fill, see ConveyYield), Refused shakes once. Parameter order:
│   │  required inputs, then `modifier, state, labels, style, grammar`, then callbacks/slots.
│   ├── ConveyField        — A text field. The label is one element that travels up on focus or
│   │                        value; the keyboard action is Done unless `keyboardOptions` names
│   │                        another, and calls `onSubmit`; Blocked leans to its gate and says why; Yielding is async
│   │                        validation (the bar under the field fills and breathes); Settled
│   │                        shows a check; Refused shakes and keeps the reason in place.
│   │                        `masked = true` makes it a secret-entry field: mask glyphs
│   │                        (`maskCharacter`), a brief last-character reveal on the grammar's
│   │                        `yield` period (`lastCharacterMillis`; none under reduce-motion), a
│   │                        show/hide control (`revealable`, `revealLabels` =
│   │                        `ConveyRevealLabels`), password keyboard, no autocorrect, copy and
│   │                        cut withheld, password semantics. See docs/MASKED-FIELD.md.
│   ├── ConveySlider       — A value in a range, with no track: the handle is a scrub field's
│   │                        field and carries the value; the title (the name of what it
│   │                        changes) sits at the far end from the handle and slides across when
│   │                        the handle crosses half-way. Horizontal or vertical (a vertical
│   │                        slider's title may be written across or along it). Locked stretches
│   │                        (`lockedRanges`) are drawn as hatched bands where they lie. The
│   │                        handle resists a wall, a jump past one stops at its edge, reaching in
│   │                        reports `onLockedAttempt` and escorts to `gate`. Replaces the greyed
│   │                        slider and the "upgrade to unlock" modal. At rest, now and then, the
│   │                        handle wiggles along its axis; sliders take turns through
│   │                        `ConveyWiggleRegistry` (one at a time, a quiet gap after each);
│   │                        `wiggle = false` turns it off. The default value label writes the
│   │                        decimals a narrow range needs (0..1 reads `0.40`).
│   ├── ConveyChoice       — One-of (`ConveyChoiceMode.One`, round mark) or many-of (`Many`,
│   │                        square mark; the mark morphs when the mode changes). A blocked
│   │                        `ConveyChoiceOption` carries its reason on the row, shakes on press,
│   │                        reports `onBlockedPress` and escorts to its gate.
│   ├── ConveyStepper      — A numeric minus/plus. At a limit the press is refused (shake, and the
│   │                        limit in words via `onRefused(ConveyStepRefusal)`), never dimmed.
│   │                        The number rolls the way it was pushed; Yielding fills a bar along the
│   │                        bottom edge while a write lands.
│   ├── ConveyHold         — Replaces the "Are you sure?" dialog: confirm by holding for
│   │                        `holdMillis`. The fill is driven by real elapsed time; releasing early
│   │                        springs back and calls `onCancel`; completing calls `onConfirm` once.
│   │                        A screen reader's action starts the same hold and can let go of it
│   │                        (named by `stopActionLabel`, default "Stop").
│   │                        Settled shrinks to a check, Residue leaves an Undo (`onUndo`).
│   ├── ConveyRail         — Numbered steps for a flow. The current step unfolds its name,
│   │                        completed steps tick (one overshoot each, the line between them
│   │                        fills), a step whose `ConveyRailStep.gate` is unmet leans and escorts.
│   │                        Lines share the spare width; when the steps do not fit, the rail
│   │                        scrolls and keeps the current step in the middle.
│   ├── ConveyDisclosure   — Expand/collapse. The body's room is a 0..1 fraction of its natural
│   │                        height (no measured height); plus morphs to minus. Yielding is
│   │                        "opening content that has to load"; Blocked shows a lock and the
│   │                        reason and calls `onBlockedPress`. Open is the `expanded` flag, not a
│   │                        tenth state.
│   ├── ConveySheet        — A surface that grows from the control that asked for it (`origin`, or
│   │                        a `Modifier.conveyOrigin` key via `originKey`) and goes back into it.
│   │                        Blocked means it cannot be left yet (`onBlockedDismiss`); Yielding is
│   │                        working. Closed and Residue with `onUndo`, an Undo unfolds beside its
│   │                        origin; the caller keeps what was discarded and brings it back.
│   │                        Escape and the platform back gesture dismiss it, and keyboard focus
│   │                        stays in it while open. `Modifier.conveyBeneathSheet(open)` on the
│   │                        covered content hides that from assistive technology and the keyboard.
│   ├── ConveyMenu         — Items rise (`ConveyMenuDirection.Up`) or fall (`Down`) out of the
│   │                        trigger. Each `ConveyMenuItem` carries its own state and labels, so an
│   │                        item can be Settled, Blocked (with its reason), Refused or Yielding.
│   │                        Items take an `icon` and `children` with `nested` =
│   │                        `ConveyMenuNested.Expand` (inline, indented) or `Drill` (back row on
│   │                        top, any depth); the trigger takes `icon`/`iconOnly` (`label` is then
│   │                        its accessible label); `unfold = ConveyMenuUnfold.Up/Down` makes a
│   │                        rail of icons with a floating label each. See docs/MENU.md.
│   ├── ConveyTabs         — Tabs with one indicator that travels with the panels (navigate). A `ConveyTabItem` with a
│   │                        `blockedReason` is never greyed or removed from focus order: pressing
│   │                        it reports `onBlockedPress`. An optional `badge` is part of the tab's
│   │                        accessible text.
│   ├── ConveyNotice       — Replaces the toast and snackbar: a status message in a layout slot, so
│   │                        surrounding content makes room (reveal) and takes it back (dismiss).
│   │                        Blocked escalates after `escalateAfterMillis`; Residue carries
│   │                        `onUndo`; closing can leave a dot behind (`onReopen`).
│   └── ConveyTell         — The `tell` meaning as a wrapper: a ghost finger drags across content in
│                            a `ConveyTellGesture` direction, then stops. Shorter on every real use
│                            (ConveyPracticeRegistry, keyed by `practiceKey`); silent after
│                            `silenceAfter` uses.
│
│   Evolved elements (backward compatible: every added parameter has a default, so existing
│   call sites compile and behave as before). ConveyOffer, ConveyChip, ConveySwitch,
│   ConveySegmentedControl, ConveyBadge, ConveyCard, ConveyListItem and ConveyAvatar above gain
│   defaulted `state`, `labels` and `style` parameters (ConveyOffer already took `state`/`labels`)
│   and render the nine states in place: a Blocked chip, switch, card or row leans toward its gate
│   and says why, Yielding fills (chip, card, row) or stretches the thumb (switch), Refused
│   shakes once. Per-element state logic lives in internal functions covered by commonTest.
│   Each of the twelve stateful elements and the eight evolved ones has desktop UI tests in
│   convey/src/desktopTest, and ConveyJobAuditDesktopTest holds their job claims against what
│   they publish. None has been judged with a real screen reader.
│
│   Expressive (M3 Expressive shapes; colours from the style palette by *resolved* weight):
│   ├── ConveyExpressiveBadge / ConveyExpressiveCompoundBadge / ConveyExpressiveTile — a label in a
│   │                        named `ConveyExpressiveShape` polygon (`shapeName`); badge and tile
│   │                        take an optional `onClick`, the tile a `subtitle`.
│   └── ConveyExpressiveOffer — ConveyOffer whose shape follows the phase (`restShapeName`,
│                            `busyShapeName`, `resolvedShapeName`).
│
└── tokens/
    ├── ConveyMotion       — Spring presets named for what they communicate.
    ├── ConveyShape        — Corner radius tokens named for what they signal.
    ├── ConveyExpressiveShape — The 35 M3 Expressive `MaterialShapes` polygons; `byName`, `shapeOf`.
    ├── ConveyColor        — Semantic role-based color system.
    ├── ConveySize         — Proportional spacing and component sizes.
    ├── ConveyType         — The library's own typeface, Azrienoch (a variable font with wght/
    │                        wdth/SERF/GRAD axes): conveyTypeFontFamily(ConveyTypeVariation) bakes
    │                        one axis point into a FontFamily. wght/wdth work everywhere; see the
    │                        file for the per-platform caveat on SERF/GRAD.
    └── ConveyExpressiveType — The M3 15-step type scale with named aliases.
~~~

---

## What this library will not do

- Choose your brand colors. `ConveyColor` ships a reference palette (the Material 3 baseline dark
  scheme) as a vocabulary of roles, and `ConveyStyle.palette` defaults to it; override the roles
  with `ConveyPalette.copy` ([docs/PALETTE.md](../../../../../../../docs/PALETTE.md)).
- Replace your typography system wholesale. Everything that draws text takes your own
  `TextStyle`, with two exceptions that do choose a face: `ConveyDesign`/`ConveyDesignPage` and
  `ConveyBody` render in Azrienoch (`ConveyType`), because their weight and condensation come
  from its axes. Use them or don't.
- Work correctly if you bypass the grammar. That is the point.
- Make bad UX beautiful. Convey encodes good UX principles. Beauty is yours.

---


## The orb (`compose.conveyance.orb`)

Lifted from HereLiesAz/ideaz, where it was the app's whole control surface. A draggable circle over a
running app that stays above a sheet and the keyboard; a tap opens a panel of icon-only buttons
(`OrbButton`: id, label, `ConveyWeight`, `OrbIcon`), and with a `prompt` button on offer the orb itself
grows into the text input. The button and prompt face remain anchored at the drop point: captions and the prompt grow toward available horizontal room, and panels/dialogs flip below the orb when necessary. Panels are constrained to the available side rather than moving or covering the orb. One `Heroic` button at a time is filled in the hero colour; `Primary` is a
high-contrast outline; anything quieter a grey one. `OrbState` keeps the drop point, fade (a touch on the
app beneath fades it; a double tap or drag restores it) and whether the panel, prompt or places list is open.

The library has no action table: the host decides which buttons are pertinent now and maps a tapped
`OrbButton.id` back to its own action. Its colours come from the style's palette (`orbColors()`);
`orbMaterialColors()` reads the surrounding Material theme instead, for a host that has no Convey style.

~~~kotlin
OrbShell(
    state = rememberOrbState(),
    sheetClearance = 0.dp,      // room to keep clear above a sheet
    atFullHeight = false,       // the sheet is at full height
    actions = listOf(OrbButton("save", "Save", ConveyWeight.Heroic, OrbIcon.Vector(saveIcon))),
    onAction = { button -> handle(button.id) },
    onSubmitPrompt = { text -> send(text) },
)
~~~

Also on `OrbShell`: `prompt` and `promptLongPress` buttons, `promptHint`, `face` (what the orb wears instead of the
dots) and `dialog = OrbDialog(width, height, content = { close -> })`, a host panel above or below the orb, shown
once `state.openDialog()` has opened it. `onDrop` is called once per completed user drag (not on cancellation or
layout changes). `promptText`/`onPromptTextChange` let the host own the draft; submitting does not erase it.
`OrbButton` also takes `longPress`, `destructive` and `caption`. An `OrbIcon` is `Vector(image)` or `Draw(content)`
(`Draw.keyed(key, content)` where the lambda is rebuilt on recomposition); `OrbIcons` has `Dots` and `DottedSquare`.

**The icon.** `OrbShell(icon = ...)` puts any `OrbIcon` in the middle; `fillOpacity` thins the orb's own fill and
leaves its rim, icon and buttons solid. `Modifier.orbBackdrop(state, icon)` marks content that names an icon: while
the orb's centre is over it the orb wears that one (the smallest such region wins), else `icon`, else `face`, else two
dots. The orb does not read pixels; what is behind it is what the app declares, in the same window.

**The morph.** `OrbMorphIcon` flows one icon into the next on the grammar's `morph`. It reads back each icon's
rendered silhouette, so vectors and drawn icons morph alike, strokes or solids, with no paths to match. The liquid is
one colour, the icon's average; its own colours and detail arrive as it lands. Under `Rest` the icon is swapped.

The orb also moves without a drag (arrow keys, and "Move" actions for assistive technology), closes on Escape and the
platform back gesture, takes the style's typeface, and keeps its drop point across recreation with `rememberOrbState()`.
Pure placement math is tested in `desktopTest` (`OrbPlacementTest`), the shell in `OrbShellDesktopTest` and the icon in
`OrbIconDesktopTest`; the composables
have not been run on a device.

## Compliance

A Convey surface is compliant with the Conveyance Manifesto when the list below holds. Convey
implements its own vocabulary of the canon's ideas, not a binding of the canon's SDK; how the two
line up where the names differ is in the canon's
[`docs/COMPATIBILITY.md`](https://github.com/HereLiesAz/Conveyance/blob/main/docs/COMPATIBILITY.md),
and the rules are cited by the ids in
[`docs/SPEC-CLAUSES.md`](https://github.com/HereLiesAz/Conveyance/blob/main/docs/SPEC-CLAUSES.md).

- [ ] Every animation uses a declared grammar meaning
- [ ] At most one visible element carries `ConveyWeight.Heroic`
- [ ] Every Primary and Heroic element has a declared `ConveyOutcome`
- [ ] Every element earns at least four `ConveyJob`s (`employment.four-jobs`) or is declared ambient (`conveyInert()`)
- [ ] `ConveyConstruct.audit()` can be read and understood in under 60 seconds
- [ ] The grammar has 11 or fewer meanings (`ConveyGrammar.MAX_RECOMMENDED_MEANINGS`; `audit()` warns past it)

If any of these are false, the surface is not finished.
