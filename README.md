# Convey

A Compose Multiplatform design system built on the [Conveyance Manifesto](https://github.com/HereLiesAz/Conveyance).

Not a component kit. A philosophy, encoded as a type system.

```kotlin
ConveySystem {
    ConveyOffer(
        purpose = "Send the invoice to the client",
        weight = ConveyWeight.Primary,
        phase = phase,
        onInvoke = { scope.launch { send() } },
    ) { p ->
        when (p) {
            ConveyOfferPhase.Invite, ConveyOfferPhase.Failure -> Text("Send")
            ConveyOfferPhase.Progress -> CircularProgressIndicator()
            ConveyOfferPhase.Success -> Icon(Icons.Default.Check, contentDescription = null)
            ConveyOfferPhase.Interrupted -> Text("Cancelled")
        }
    }
}
```

One element. Four states. No spinner spawned beside it, no separate success toast — the button
*becomes* its own progress, then its own result.

## Why this exists

Most design systems give you tokens and components and leave the rules to a wiki page nobody
reads. Convey gives you the rules as compiler constraints instead:

- **Motion means something, or it doesn't exist.** Every animation runs through a declared
  [`ConveyGrammar`](convey/src/commonMain/kotlin/compose/conveyance/ConveyGrammar.kt) meaning.
  An undeclared meaning throws at the call site on every build type — not at review time, not never.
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

## The family

Three repositories, versioned independently:

- **[Conveyance](https://github.com/HereLiesAz/Conveyance)** is the Manifesto and its reference
  SDK (`conveyance-core`/`conveyance-compose`), built around a different vocabulary
  (`Act`/`Gate`/`Place` rather than `ConveyGrammar`/`ConveyWeight`/`ConveyOffer`).
- **Convey** (this repository) is a separate, independently developed reading of the same
  Manifesto in Compose Multiplatform, with its own codebase, history and decisions. It is not a
  submodule of Conveyance or the other way round. Convey depends on none of Conveyance's code;
  Conveyance's demo app consumes Convey.
- **[convey-web](https://github.com/HereLiesAz/convey-web)** is the web-native counterpart,
  written as custom elements. It ports this library's vocabulary, and its `AGENTS.md` says where
  the two differ.

Where this library and the Manifesto's reference SDK disagree, the Manifesto
(`docs/CONVEYANCE-FRAMEWORK.md` in the Conveyance repository) is the authority on intent and this
repository's `AGENTS.md` is the authority on what this code does.

## Versions and compatibility

Pre-1.0 (`0.x`): a minor release may change public API and says so in its release notes; a patch
release does not. The version is written once, in `version.properties`. The release process, the
coordinates, why the package is `compose.conveyance`, and the licences that ship in the artifacts
are in [docs/RELEASING.md](docs/RELEASING.md). There is no cross-repository compatibility matrix,
so pin Convey, convey-web and Conveyance by tag when you use more than one.

## Accessibility

Not yet a delivered property. At the time of writing the visual components set no accessibility
semantics (role, selected or checked state, labels) and some touch targets are below 48dp, so do
not assume a screen built from them is usable with a screen reader. Per-component status is in
[LIBRARY.md](convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md); this section is
updated when that changes.

## Getting started

Ten minutes to a real screen, one law violated on purpose so you can see the enforcement fire:
**[docs/GETTING-STARTED.md](docs/GETTING-STARTED.md)**.

For everything currently in the library — every composable, what it replaces, and why —
see **[LIBRARY.md](convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md)**, and
**[AGENTS.md](AGENTS.md)** for the module layout and how to build this repo yourself.

For the generated, per-class/per-function reference (every public signature and doc comment,
kept current automatically on every push to `main`), see the
**[wiki's API reference](../../wiki/api-reference/index)**.

## What's actually here today

**Built:** the full grammar/weight/employment enforcement layer; the six framework-named
"Replaces X" mechanisms (Escort, Reversal, Yield, Migration, Offer, Enter); practice-decay; a first
batch of concrete visual components (list item, card, chip, badge, avatar, switch, segmented
control, top bar, navigation bar); a WordNet+VerbNet-backed kinetic typography layer that drives
verb/noun-aware physics from real sentence input, unique to this implementation.

**Tested:** the enforcement registries, the lexicons and design solvers, and the other pure logic
have unit tests, run by `.github/workflows/build.yml` on every pull request (see
[docs/CI.md](docs/CI.md)). How the visual components render is checked by hand against a real
display where each one's doc comment says so, not by automated UI tests.

**Not yet done, and said so where it matters:** the visual components haven't all been checked
against a real display; no Maven Central coordinates yet; iOS and wasmJs targets build but aren't
broadly exercised the way the Android/desktop paths are.

## Building

```
./gradlew :convey:build --stacktrace
```

See [AGENTS.md](AGENTS.md) for SDK requirements, target-by-target caveats, and the dev-loop
modules (`dev-app`, `android-dev-app`, `hotswap`). `build.yml` runs this on every pull request.

## License

[Apache License 2.0](LICENSE).
