## Getting started

A working screen in about ten minutes, using several real composables together, plus one rule
(`emphasis.hero-of-the-hill`) broken on purpose so you can see the enforcement actually fire. If you want the philosophy
first, read [the manifesto](https://github.com/HereLiesAz/Conveyance) or
[LIBRARY.md](../convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md) — this page assumes
you already want to see it work.

## Adding convey to your project

This isn't on Maven Central yet. Right now, the fastest path is building against source:

~~~kotlin
// settings.gradle.kts, in the app that wants to use it
includeBuild("../convey")

// your app's build.gradle.kts: Gradle substitutes the included build for these coordinates
dependencies {
    implementation("compose.conveyance:convey:0.9.0-SNAPSHOT")
}
~~~

or, to depend on it like a normal published library from your local machine:

~~~bash
git clone https://github.com/HereLiesAz/convey
cd convey
./gradlew publishToMavenLocal
~~~

~~~kotlin
// your app's settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        mavenLocal()
        mavenCentral()
        google()
        maven("https://jitpack.io") // conveyance-core, which convey depends on
    }
}
~~~

The `includeBuild` route needs the same `jitpack.io` line, for the same dependency.

~~~kotlin
// your app's build.gradle.kts
dependencies {
    implementation("compose.conveyance:convey:0.9.0-SNAPSHOT")
}
~~~

The group is `compose.conveyance` and the artifact `convey`. A local build's version is the one in
[`version.properties`](../version.properties) (`versionMajor.versionMinor.versionPatch`, currently
`0.9.0`) with `-SNAPSHOT` appended; only a release build overrides it with `-PconveyVersion`. See
[RELEASING.md](RELEASING.md).

or from [JitPack](https://jitpack.io/#HereLiesAz/convey), with no clone at all:

~~~kotlin
// your app's settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

// your app's build.gradle.kts
dependencies {
    implementation("com.github.HereLiesAz.convey:convey:<tag>") // or main-SNAPSHOT
}
~~~

JitPack serves Android and desktop fully, and no iOS. A wasmJs consumer resolving from JitPack does not
receive the library's bundled Compose resources (JitPack rewrites that artifact's metadata URL);
use `includeBuild` for wasmJs. For iOS, build from source with `-PconveyIosTargets=true`; an app whose
shared code declares iOS targets also needs the conveyance-core metadata rule described in
[RELEASING.md](RELEASING.md). Whether GitHub Packages holds a release is not confirmed (same page).

## The root: `ConveySystem`

Every Convey surface starts here. Without it, composables still render — they fall back to
[`ConveyGrammar.Default`](../convey/src/commonMain/kotlin/compose/conveyance/ConveyGrammar.kt)
and skip enforcement. With it, the contract is live: findings are reported to your `onViolation` (or the platform log), and thrown only if you pass `strict = true`.

~~~kotlin
@Composable
fun App() {
    ConveySystem {
        // your screen
    }
}
~~~

`ConveyGrammar.Default` already gives you eleven meanings — `navigate`, `reveal`, `confirm`,
`dismiss`, `morph`, `load`, `error`, `delight`, `refuse`, `yield` and `tell` — and
`ConveyGrammar.MAX_RECOMMENDED_MEANINGS` is 11: `audit()` warns past it, and LIBRARY.md's compliance
checklist asks for 11 or fewer. Everything below uses the default; defining your own grammar is one
call away (see [the end of this page](#your-own-grammar)) and does not require touching anything
else.

## A first screen

Three real composables, wired together: a top bar, a card containing a list, and an offered act.

~~~kotlin
ConveySystem {
    Column(Modifier.fillMaxSize()) {
        ConveyTopBar(
            title = { Text("Invoices") },
            titleWeight = ConveyWeight.Heroic, // the screen's one defining thing
        )

        ConveyCard(modifier = Modifier.padding(16.dp)) {
            Column {
                invoices.forEach { invoice ->
                    ConveyListItem(
                        title = { Text(invoice.client) },
                        subtitle = { Text(invoice.dueLabel) },
                        trailing = { Text(invoice.amountLabel) },
                        onClick = { openInvoice(invoice) },
                    )
                }
            }
        }

        var phase by remember { mutableStateOf(ConveyOfferPhase.Invite) }
        ConveyOffer(
            purpose = "Send the selected invoices",
            weight = ConveyWeight.Primary,
            phase = phase,
            // In progress, the button itself fills and compresses in place: no spinner beside it.
            state = if (phase == ConveyOfferPhase.Progress) ConveyState.Yielding else ConveyState.Rest,
            onInvoke = {
                scope.launch {
                    phase = ConveyOfferPhase.Progress
                    phase = if (sendInvoices()) ConveyOfferPhase.Success else ConveyOfferPhase.Failure
                }
            },
            modifier = Modifier.padding(16.dp),
        ) { p ->
            when (p) {
                ConveyOfferPhase.Invite, ConveyOfferPhase.Failure -> Text("Send")
                ConveyOfferPhase.Progress -> Text("Sending")
                ConveyOfferPhase.Success -> Icon(Icons.Default.Check, contentDescription = null)
                ConveyOfferPhase.Interrupted -> Text("Cancelled")
            }
        }
    }
}
~~~

Run it. The send button is one element through invite, progress, and success — not three. That's
[`ConveyStateHost`](../convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyStateHost.kt)
underneath, which [`ConveyOffer`](../convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyOffer.kt)
renders through directly. The work in flight is
[`ConveyState.Yielding`](../convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyState.kt),
the same in-place deformation [`Modifier.conveyYield`](../convey/src/commonMain/kotlin/compose/conveyance/foundation/ConveyYield.kt)
gives any other element; `ConveyOffer` does not map `phase` onto `state` for you.

## Watch it catch a second Heroic

Add a second `ConveyWeight.Heroic` anywhere on the same surface — say, on the "Send" button above:

~~~kotlin
ConveyOffer(
    weight = ConveyWeight.Heroic, // <- was Primary
    // ...
)
~~~

If both stay visible for about a second, `ConveySystem` reports it once to `onViolation` (or the
platform log). It does not throw, so a design finding cannot crash a shipped app; pass
`strict = true` in debug builds if you want it to:

~~~
CONVEY HIERARCHY VIOLATION (HeroOfTheHill): 2 Heroic elements are on screen together.
A surface with two titles has no title. The outline now resolves one rung lower
(Heroic -> Primary -> Secondary -> Tertiary -> Supporting) until one of them stops
claiming it. Declare the level that actually describes each element.
Heroic answers: 'What is the single most important thing here?'
~~~

Until you fix it, both elements resolve one rung lower (`ConveyWeightClaim.resolved`), and that
resolved level is what components hand on: `ConveyOffer` (and, for compatibility, `ConveyCard`,
`ConveyListItem` and `ConveyTopBar`'s title) give it to their content as
`LocalConveyResolvedWeight` and publish it as `ConveyResolvedWeightKey`, never the declaration.
Of the library's own elements only the expressive ones (`ConveyExpressiveBadge`,
`ConveyExpressiveCompoundBadge`, `ConveyExpressiveTile`, `ConveyExpressiveOffer`) colour from it; elsewhere how a level looks is yours. That's
[`ConveyWeightRegistry`](../convey/src/commonMain/kotlin/compose/conveyance/ConveyWeight.kt)
— every weight claim (`Modifier.conveyWeight()`, and the one `ConveyOffer`'s `weight` and the
compatibility weights of `ConveyCard`, `ConveyListItem` and `ConveyTopBar` make internally) registers into the ambient
registry `ConveySystem` provides, and counts only while it is on screen. There is no separate audit
step to remember to run. Put the weight back and it's gone.
`ConveyEmployment`'s Job-enum minimum (see LIBRARY.md) is checked the same way, on a different axis.

## Your own grammar

The default grammar is a reasonable starting point, not a mandate. Define your own and every
composable that reads `LocalConveyGrammar.current` — which is all of them — picks it up
automatically.

A grammar you write from scratch has to declare every meaning the library itself asks for:
`navigate`, `reveal`, `confirm`, `dismiss`, `morph`, `delight`, `refuse`, `yield` and `tell`.
Looking up a meaning the grammar lacks throws (`ConveyGrammar.get` calls `error(...)` on every
platform and build type), so a grammar without, say, `reveal` fails the first time an affordance
or a transform plays. Each meaning must also move differently: the builder refuses two meanings
with the same spec.

~~~kotlin
ConveySystem(
    grammar = rememberConveyGrammar {
        meaning("navigate", "User moved to a different place") {
            spring(stiffness = 400f, dampingRatio = 0.82f)
        }
        meaning("reveal", "Content came to the user") {
            spring(stiffness = 220f, dampingRatio = 0.9f)
        }
        meaning("confirm", "System acknowledged user input") {
            spring(stiffness = 700f, dampingRatio = 0.68f)
        }
        meaning("dismiss", "Content left — its job is done") {
            tween(200, easing = FastOutLinearInEasing)
        }
        meaning("morph", "One element became another") {
            spring(stiffness = 300f, dampingRatio = 0.76f)
        }
        meaning("delight", "A key achievement") {
            spring(stiffness = 260f, dampingRatio = 0.4f)
        }
        meaning("refuse", "Not now, and here is where to fix it") {
            tween(240, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
        }
        meaning("yield", "Busy, in place, for as long as it takes") {
            tween(1000, easing = FastOutSlowInEasing)
        }
        meaning("tell", "You can do this: one pulse that teaches a gesture") {
            tween(1300, easing = FastOutSlowInEasing)
        }
        meaning("error", "Wrong. Stop. Attend to this.") {
            snap()
        }
    },
) {
    // your screen
}
~~~

To keep the defaults and add product-specific meanings instead, extend the default grammar.
`extend` only adds: redeclaring a meaning the grammar already has throws.

~~~kotlin
ConveySystem(
    grammar = remember {
        ConveyGrammar.Default.extend {
            meaning("reorder", "Items swapped places") { spring(stiffness = 500f, dampingRatio = 0.85f) }
        }
    },
) {
    // your screen
}
~~~

Read it out loud once you've written it. If it doesn't sound like a description of what the
person using your product actually experiences, that's the signal to revise it — the grammar is
documentation the running app enforces, not decoration.

## Where to go from here

- **[LIBRARY.md](../convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md)** — the full
  package map: the library's composables, what they replace, and why. Start here for
  anything not covered above — `ConveyEscort`, `ConveyReversal`, `ConveyMigration`,
  `ConveyEnter`, the chip/badge/avatar/switch/segmented-control/navigation-bar catalog, the
  orb (`OrbShell`), and the
  WordNet+VerbNet-backed kinetic typography layer (`ConveyKineticText`, `ConveySvoScene`).
- **[CommissionScreen](../dev-gallery/kotlin/compose/conveyance/dev/CommissionScreen.kt)** — a whole screen
  built from the library: gated acts, undo by residue, a saved draft, sending and taking back. Its test,
  [CommissionScreenTest](../dev-app/src/jvmTest/kotlin/compose/conveyance/dev/CommissionScreenTest.kt), shows
  how to hold your own screen to the conscience, to its jobs and to its words.
- **[AGENTS.md](../AGENTS.md)** — module layout, build requirements, and the dev-loop tooling
  (`dev-app`'s live Compose Hot Reload, `android-dev-app` + `hotswap` for on-device iteration).
