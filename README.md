# Convey
[![](https://jitpack.io/v/HereLiesAz/convey.svg)](https://jitpack.io/#HereLiesAz/convey)

A Compose Multiplatform design system built on the [Conveyance Manifesto](https://github.com/HereLiesAz/Conveyance).

Not a component kit. A philosophy, encoded as a type system.

~~~kotlin
ConveySystem {
    ConveyOffer(
        purpose = "Send the invoice to the client",
        weight = ConveyWeight.Primary,
        phase = phase,
        // While the send is in flight the button itself fills and compresses in place.
        state = if (phase == ConveyOfferPhase.Progress) ConveyState.Yielding else ConveyState.Rest,
        onInvoke = {
            scope.launch {
                phase = ConveyOfferPhase.Progress
                phase = if (send()) ConveyOfferPhase.Success else ConveyOfferPhase.Failure
            }
        },
    ) { p ->
        when (p) {
            ConveyOfferPhase.Invite, ConveyOfferPhase.Failure -> Text("Send")
            ConveyOfferPhase.Progress -> Text("Sending")
            ConveyOfferPhase.Success -> Icon(Icons.Default.Check, contentDescription = null)
            ConveyOfferPhase.Interrupted -> Text("Cancelled")
        }
    }
}
~~~

One element through all five phases. No spinner spawned beside it, no separate success toast —
the button *becomes* its own progress ([`ConveyState.Yielding`](convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyState.kt):
the in-place compress-and-fill that [`Modifier.conveyYield`](convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyYield.kt)
gives any element), then its own result.

## Why this exists

Most design systems give you tokens and components and leave the rules to a wiki page nobody
reads. Convey checks the rules while the app runs instead. An undeclared motion meaning throws;
every other finding is reported (to your handler or the log), and throws only under
`ConveySystem(strict = true)`:

- **Motion means something, or it doesn't exist.** An element's state changes run through a declared
  [`ConveyGrammar`](convey/src/commonMain/kotlin/compose/conveyance/ConveyGrammar.kt) meaning.
  An undeclared meaning throws at the call site on every build type — not at review time, not never.
  Still outside it: idle life, the sentence physics and `Modifier.conveyYield`.
- **Hierarchy is enforced, not suggested.** `Modifier.conveyWeight(ConveyWeight.Heroic)` is
  reported if a second visible Heroic exists on the surface, and the outline demotes a rung until
  one gives up the claim. A screen with two heroes has no hero, and the system tells you instead of
  letting it ship; it throws only if you ask for `ConveySystem(strict = true)`.
- **Disabled controls, confirmation dialogs, and spinners don't exist here** — not omitted by
  accident, replaced on purpose by mechanisms that treat the person on the other end of the
  screen with more respect: a blocked action [escorts](convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyEscort.kt)
  you to what's blocking it instead of graying out; a destructive action collapses into an
  in-place, [reversible residue](convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyReversal.kt)
  instead of asking "are you sure?"; a busy element [deforms under its own load](convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyYield.kt)
  instead of spawning a spinner next to itself.

The full argument for why is in [the Manifesto itself](https://github.com/HereLiesAz/Conveyance);
the point-by-point rule → mechanism mapping for *this* implementation is in
[LIBRARY.md](convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md).

## Demos

Animated Compose Desktop captures rendered directly from [`ConveyDemoRenderTest`](convey/src/desktopTest/kotlin/compose/conveyance/foundation/ConveyDemoRenderTest.kt) using `ConveyColor`, the Azrienoch variable font, and `ConveyMotionPolicy.Full`:

### Kinetic Typography & Azrienoch
![Kinetic Typography & Azrienoch](docs/demos/demo-kinetic-type.gif)

### Core Acts (`ConveyOffer`, `ConveyYield`, `ConveyReversal`)
![Core Acts](docs/demos/demo-core-acts.gif)

### Expressive Shapes & Emphasis (`ConveyExpressiveBadge`, `ConveyExpressiveTile`, Hero-of-the-Hill)
![Expressive Shapes & Emphasis](docs/demos/demo-expressive-morph.gif)

### Nine-State Elements (`ConveyChip`, `ConveySwitch`, `ConveyStepper`, `ConveyField`, `ConveyNotice`)
![Nine-State Elements](docs/demos/demo-elements.gif)

### Master-Detail Archetype (`ConveyPleat`, `ConveyBench`, `ConveyReturnPin`)
![Master-Detail Archetype](docs/demos/demo-master-detail.gif)

### Multi-Step Commitment (`ConveyLedger`, `ConveyCheckpoint`, `ConveyStaging`, `ConveySeal`)
![Multi-Step Commitment](docs/demos/demo-commitment.gif)

### Exploration & Comparison (`ConveyTradeoff`, `ConveyDeltaReadout`, `ConveyShortlist`, `ConveyLensBar`, `ConveyHorizonLine`)
![Exploration & Comparison](docs/demos/demo-exploration.gif)

### Authoring & Composition (`ConveyStrata`, `ConveyMargin`, `ConveyFidelity`, `ConveyScope`)
![Authoring & Composition](docs/demos/demo-authoring.gif)

### Substrates & Spatial Layout (`ConveyTopographicalLayout`, `ConveyBatonDock`)
![Substrates & Spatial Layout](docs/demos/demo-substrates.gif)

### Corner families & the slider wiggle (`ConveyShapeSet`, `ConveySlider`)
Not yet rendered to a capture; it runs live in the dev apps' `ShapesGallery`
([source](dev-gallery/kotlin/compose/conveyance/dev/ShapesGallery.kt)):
one chip and switch under Pill, Soft, Organic, Rectangle and a custom set, then three sliders to
leave alone while they take turns wiggling. Detail: [docs/SHAPES-AND-WIGGLE.md](docs/SHAPES-AND-WIGGLE.md).

### Menu icons, rail & nesting (`ConveyMenu`)
Not yet rendered to a capture; it runs live in the dev apps' `MenuGallery`
([source](dev-gallery/kotlin/compose/conveyance/dev/MenuGallery.kt)).
Detail: [docs/MENU.md](docs/MENU.md).

### Masked entry (`ConveyField(masked = true)`)
Not yet rendered to a capture; it runs live in the dev apps' `ElementGallery` and `ShapesGallery`
([source](dev-gallery/kotlin/compose/conveyance/dev/ElementGallery.kt)).
Detail: [docs/MASKED-FIELD.md](docs/MASKED-FIELD.md).

### Palette overrides (`ConveyPalette`)
Not yet rendered to a capture; the same `ShapesGallery` draws a card, field, notice and hold under
the default palette and an overridden one; the orb follows it too. Detail: [docs/PALETTE.md](docs/PALETTE.md).

### The orb (`OrbShell`)
A draggable circle that floats over the app and opens a panel of actions. Its middle takes any icon,
and takes another while it is over content that names one; one icon flows into the next.

~~~kotlin
val orb = rememberOrbState()
Box(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize().orbBackdrop(orb, mapIcon)) { MapScreen() }
    OrbShell(
        state = orb, sheetClearance = 0.dp, atFullHeight = false,
        actions = actions, onAction = ::act, onSubmitPrompt = ::ask,
        icon = homeIcon, fillOpacity = 0.6f,
    )
}
~~~

The icons are `OrbIcon.Vector` or `OrbIcon.Draw`. The orb does not read pixels: "over" means what the app
marked. Not in the dev galleries, and no capture yet.

## The family

Three repositories, versioned independently:

- **[Conveyance](https://github.com/HereLiesAz/Conveyance)** is the Manifesto and its reference
  SDK (`conveyance-core`/`conveyance-compose`), built around a different vocabulary
  (`Act`/`Gate`/`Place` rather than `ConveyGrammar`/`ConveyWeight`/`ConveyOffer`).
- **Convey** (this repository) is a separate, independently developed reading of the same
  Manifesto in Compose Multiplatform, with its own codebase, history and decisions. It is not a
  submodule of Conveyance or the other way round. Convey depends on one Conveyance artifact,
  `conveyance-core` (the `Act` model, an `api` dependency resolved from JitPack): `ConveyOffer`
  and `ConveyReversal` accept a core `Act`, and `ConveyAct.kt` maps core's `ActEmphasis`, `Gate`
  and `Verb` onto this library's `ConveyWeight`, escort and grammar. Nothing else of Conveyance's
  code is used, and Conveyance does not consume Convey.
- **[convey-web](https://github.com/HereLiesAz/convey-web)** is the web-native counterpart,
  written as custom elements. It ports this library's vocabulary, and its `AGENTS.md` says where
  the two differ.

Where this library and the Manifesto's reference SDK disagree, the Manifesto
(the Conveyance repository's `README.md`) is the authority on intent and this
repository's `AGENTS.md` is the authority on what this code does. Rules are cited here by the
stable clause ids in the canon's
[`docs/SPEC-CLAUSES.md`](https://github.com/HereLiesAz/Conveyance/blob/main/docs/SPEC-CLAUSES.md)
(`employment.four-jobs`, `emphasis.hero-of-the-hill`, ...), not by the old Law/Part/section
numbers.

## Versions and compatibility

Pre-1.0 (`0.x`): a minor release may change public API and says so in its release notes; a patch
release does not; changes from 0.8.8 on are in [CHANGELOG.md](CHANGELOG.md). The version is written once, in `version.properties`. The release process, the
coordinates, why the package is `compose.conveyance`, and the licences that ship in the artifacts
are in [docs/RELEASING.md](docs/RELEASING.md). Which tags of Convey, convey-web and Conveyance
pair with each other, and how their vocabularies line up, is recorded in the canon's
[`docs/COMPATIBILITY.md`](https://github.com/HereLiesAz/Conveyance/blob/main/docs/COMPATIBILITY.md);
pin each by tag when you use more than one.

## Accessibility

Partly delivered, and only checked in headless desktop UI tests, never against a real TalkBack or
VoiceOver session. Compose UI tests in `convey/src/desktopTest/` (`runComposeUiTest`, desktop only)
check the semantics these publish:

- `ConveyOffer`: button role, an `onClick` action labelled with its purpose, the phase as state
  description, a polite live region, Enter to activate (`ConveyOfferSemanticsTest`).
- An interactive `ConveyChip`: checkbox, radio-button or button role with its selected/on-off state,
  Enter/Space to activate, Delete and a custom action to remove, a 48dp minimum touch target
  (`ConveyChipSemanticsTest`).
- `ConveySwitch` (switch role and toggle state), `ConveySegmentedControl` (radio buttons, a locked
  option's reason as its state), `ConveyBadge` (a labelled count) and a blocked or removed chip
  (`ConveyEvolvedSemanticsTest`); `ConveyFab`'s actions as buttons (`ConveyFabTest`);
  `Modifier.conveyPress`/`conveyLongPress` as a button with click and long-click actions
  (`ConveyInteractionDesktopTest`).

- `ConveySlider`, `ConveyMenu`, `ConveyScrubField`, masked `ConveyField`, `ConveyNavigationBar` and the
  eight invented elements (`ConveyFuse` to `ConveyUnderstudy`) have their own desktop tests.

- `ConveyField`, `ConveyChoice`, `ConveyStepper`, `ConveyHold`, `ConveyRail`, `ConveyDisclosure`, `ConveySheet`,
  `ConveyTabs`, `ConveyNotice`, `ConveyTell`, `ConveyListItem`, `ConveyCard`, `ConveyAvatar` and `ConveyTopBar`
  are driven or read through their semantics (`ConveyInputsDesktopTest`, `ConveyHoldDesktopTest`,
  `ConveyRailDesktopTest`, `ConveySheetDesktopTest`, `ConveySheetBackDesktopTest`, `ConveySignalsDesktopTest`,
  `ConveySurfacesDesktopTest`).

- The choosing, writing and committing elements (`ConveyHorizonLine`, `ConveyTradeoff`, `ConveyShortlist`,
  `ConveyReceipt`, `ConveyStrata`, `ConveyFidelity`, `ConveyMargin`, `ConveyGraft`, `ConveyBench`, `ConveyProse`)
  are pressed through their semantics in `ConveyArchetypesDesktopTest`.

- The orb: click labels, "Move" actions and its icon (`OrbShellDesktopTest`, `OrbIconDesktopTest`).

A passing headless test is not a usable screen reader experience. An open `ConveySheet` does not hide what is
beneath it by itself: put `Modifier.conveyBeneathSheet(open)` on that content.
Per-component status is in [LIBRARY.md](convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md).

## Getting started

Ten minutes to a real screen, one law violated on purpose so you can see the enforcement fire:
**[docs/GETTING-STARTED.md](docs/GETTING-STARTED.md)**.

For what is in the library — the composables, what they replace, and why —
see **[LIBRARY.md](convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md)**, and
**[AGENTS.md](AGENTS.md)** for the module layout and how to build this repo yourself.

The wiki's [API reference](../../wiki/api-reference/index) is no longer updated automatically
(see [docs/CI.md](docs/CI.md)); `./gradlew :convey:dokkaGenerateMarkdown` generates the current
per-class/per-function reference locally.

## What's actually here today

**Built:** the full grammar/weight/employment enforcement layer; the six framework-named
"Replaces X" mechanisms (Escort, Reversal, Yield, Migration, Offer, Enter); practice-decay; a first
batch of concrete visual components (list item, card, chip, badge, avatar, switch, segmented
control, top bar, navigation bar); twelve stateful elements (field, slider, sheet, menu, tabs and the
rest); the eight invented elements; the elements for choosing, writing and committing
(ledger, bench, strata and others); the orb; one real screen made only of the library
([CommissionScreen](dev-gallery/kotlin/compose/conveyance/dev/CommissionScreen.kt), a mural proposal, tested end to end); a WordNet+VerbNet-backed kinetic typography layer that drives
verb/noun-aware physics from real sentence input, and tells you when the words on an act promise something the act
does not do (`assertWordsMatchActs()`), unique to this implementation.

**Tested:** the enforcement registries, the lexicons and design solvers, and the other pure logic
have unit tests, run by `.github/workflows/build.yml` on every pull request (see
[docs/CI.md](docs/CI.md)). On desktop, Compose UI tests cover the semantics listed under
Accessibility above and `ConveySystem`'s enforcement, and headless pixel checks
(`ImageComposeScene`) cover `ConveyDesign` line placement, `ConveyBody` wrapping, `ConveySvoScene`
and `ConveyMorph`'s content colour. How the other visual components look is checked by hand against a
real display where each one's doc comment says so, not by automated tests.

**Not yet done, and said so where it matters:** the visual components haven't all been checked
against a real display; no Maven Central coordinates yet; CI runs the common tests on wasmJs but no
Compose UI tests there, and does not build iOS (it can be built with `-PconveyIosTargets=true`; nothing has run on iOS yet).

## Building

~~~
./gradlew :convey:build --stacktrace
~~~

See [AGENTS.md](AGENTS.md) for SDK requirements, target-by-target caveats, and the dev-loop
modules (`dev-app`, `android-dev-app`, `hotswap`). `build.yml` runs this on every pull request.

## License

[Apache License 2.0](LICENSE).
