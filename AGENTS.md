## Workflow outcomes and events

Before polling GitHub, read what the repo already records.

- **Where to look:** `.github/workflows/README.md` lists outcomes by original workflow (Execution: Central or Local). Append `&view=json` to a badge URL for the exact `execution_repository`, `run_id`, `attempt`, `run_url` and, when available, `logs_url`. Append `&view=run` for the stored outcome/log directory or native execution. After cloning a template, verify the badge URL uses the new repository ID and confirm it in JSON when an outcome exists.
- **Logs:** central outcomes and logs live on the original repository's `workflow-outcomes` branch under `runs/<run-id>/<attempt>/` (primary) or `runs/1504479950/<run-id>/<attempt>/` (secondary). Use the JSON or terminal Check Run rather than guessing the path. Concatenate numbered ZIP parts if needed. Local CI logs remain in native Actions. A green hand-off tracker is not a green execution; a pending archive is not missing or failed.
- **Live reporting:** subscribe to the PR (`subscribe_pr_activity`) where available and use [the Worker progress stream](https://github.com/HereLiesAz/workflows/blob/main/docs/WORKFLOW_OUTCOMES.md#live-progress-subscriptions) for run/job lifecycle and archive updates. Reconnect with the last sequence; identify runs by execution repository, run ID and attempt. Never put bearer credentials in URLs. Do not poll, sleep, add a reporting workflow, or dispatch a duplicate run just to get results.
- **Execution:** ordinary CI stays in the target repository; the Worker directly dispatches eligible registered central workflows without a runner-bound gateway. The secondary account is CodeQL-only overflow, not another controller; do not copy central secrets or choose an executor in target workflow requests.
- **How automation works here:** workflows are centralized in `HereLiesAz/workflows` (public; you need no access to it and should not ask for it, everything you need is in this section). The files in `.github/workflows/` are trackers that only hand off. The real source lives in the controller's `registry/<repository-id>/`. A Worker (`workflows.hereliesaz.workers.dev`) receives this repo's webhooks, matches them to the registered triggers and dispatches the shared implementation. Results return as commit statuses and Check Runs on the commit. This repo's own CI (one workflow, the only one allowed to stay local; it reports with the `ci-report` action) runs in this repo, and its progress is on the controller's `ci-status` branch under `repositories/<repository-id>.json`.
- **Rules:** you MUST use the generalized workflows. Do not add a new workflow file here to get new automation: sync rejects an unregistered workflow file, and editing a tracker changes nothing that runs. Do not hard-code a repository name, copy a central secret, or choose an executor. At most one local CI per repository.
- **Setting up or changing a workflow:** submit the capability to `HereLiesAz/workflows` (use its "Generalized workflow submission" issue form, or a PR built from `templates/generalized-workflow.yml`). The workflow must declare `# workflow-policy: generalized-v1` and a generic `# workflow-purpose:`, take a required `target_repository` input, parameterize every repository-specific path, branch, package ID and artifact, declare each secret as `# required-secret: NAME | purpose` (reuse names from `policy/workflow-policy.json#secret_catalog`) and start with a `policy_secret_preflight` job. Scripts and composite actions that belong to this project stay here; the central run checks this repo out at the triggering SHA. After it merges, run "Sync repository workflows" (`sync-repository.yml`) for this repo. Full rules: https://github.com/HereLiesAz/workflows/blob/main/docs/WORKFLOW_POLICY.md and https://github.com/HereLiesAz/workflows/blob/main/docs/REPOSITORY_ONBOARDING.md.
- **Where a failure is:** a central run executes in the controller's Actions (or the overflow `Azcamehere/workflows-overflow`), never here. Read its archived log on `workflow-outcomes` (above) before opening the controller. A failed sync is a `sync-repository` run in the controller.
- **Bots:** summaries and "review unavailable" notices are information, not tasks. Act only on a finding you have verified.
- **Honesty:** if you could not run a check, say so. A pending check is not a passing one.

# conveyance-convey

Kotlin Multiplatform / Compose Multiplatform library. The real, actively-developed project is
the Gradle module `convey/` (source under `convey/src/commonMain/kotlin/compose/conveyance/`) —
a Compose design system built on the [Conveyance Manifesto](https://github.com/HereLiesAz/Conveyance/),
plus a WordNet+VerbNet-backed natural-language layer that drives verb/noun-aware kinetic
typography and physics.

## About the other files at this repo root

Everything relevant is under `convey/`, plus the three dev modules (`dev-app`, `android-dev-app`,
`hotswap`) and the source folder the two apps share (`dev-gallery`), `docs/` (published as the GitHub Pages site by `.github/workflows/jekyll-gh-pages.yml`)
and the build files. An earlier React 19 + Vite + Tailwind scaffold ("figma-make-app"), the
Azrienoch UFO design masters (229 MB), and tool captures (`.figma/`, `.playwright-mcp/`) were
removed from the tree; they were never part of the library. The masters live in
[HereLiesAz/Azrienoch](https://github.com/HereLiesAz/Azrienoch); `fonts/README.md` says so, and
`docs/ASSETS.md` records the compiled font builds vendored in this repository and convey-web (the
Conveyance repository vendors none).

## Building

From the repo root:

~~~
./gradlew :convey:build --stacktrace
~~~

- Requires JDK 21 and an Android SDK with `platforms;android-37.2` / `build-tools;37.0.0`
  installed (the `androidLibrary` target in `convey/build.gradle.kts` compiles against
  `compileSdk = 37`; `jitpack.yml` installs the same two packages). Locally this means either
  `ANDROID_HOME`/`ANDROID_SDK_ROOT` pointing at an installed SDK, or a `local.properties` file at
  the repo root with `sdk.dir=/path/to/android-sdk` (there is no `local.properties` checked in).
  Without a usable Android SDK, `:convey:build` fails at the Android compile tasks.
- Kotlin Multiplatform targets: `androidLibrary` (AGP 9's `com.android.kotlin.multiplatform.library`
  plugin, single variant, no `BuildConfig`), `iosArm64`/`iosSimulatorArm64` (macOS hosts only, see below), a
  desktop `jvm("desktop")`, and `wasmJs { browser(); binaries.executable() }` (Compose Multiplatform 1.12 refuses wasmJs UI tests
  without the executable binary; see `convey/build.gradle.kts`).
- **iOS targets need a macOS host.** Kotlin/Native's iOS toolchain won't run on Linux, so
  `convey/build.gradle.kts` declares `iosArm64`/`iosSimulatorArm64` only when the host is macOS
  (`-PconveyIosTargets=true`/`false` overrides that). `kotlin.native.ignoreDisabledTargets=true`
  (in `gradle.properties`) was not enough on its own: it skips the iOS compile tasks, but declared
  iOS targets still make commonMain's metadata transform resolve every dependency's iOS variant,
  and conveyance-core's JitPack (Linux) build advertises `iosarm64` variants with no klib, so on
  Linux `:convey:build` failed in `transformCommonMainDependenciesMetadata`.
- **wasmJs browser tests need a real Chrome or Firefox binary** on the machine running the build;
  without one, the `wasmJsBrowserTest` task fails even though compilation itself succeeds. CI and
  most sandboxed environments may not have one — don't attribute a wasmJs test failure to a code
  change without first checking whether a browser binary is actually available.
  `convey/build.gradle.kts` selects `ChromeHeadlessNoSandbox` for the wasmJs test task (`useChromeHeadlessNoSandbox()`), because the generated Karma config on Kotlin 2.4 launched plain `ChromeHeadless`, which times out on an Ubuntu runner; `convey/karma.config.d/no-sandbox.js` also adds a custom `ChromeHeadlessNoSandbox` Karma launcher
  (`--no-sandbox --disable-gpu --disable-dev-shm-usage`) so the suite also runs inside a
  container with no D-Bus session and no user namespaces — set `CHROME_BIN` to point at whatever
  Chromium/Chrome binary is available (e.g. Playwright's bundled Chromium) and run
  `./gradlew :convey:wasmJsBrowserTest`. Verified for real in this repo: 77/77 tests pass this
  way against a Playwright-provisioned Chromium with no display and no D-Bus — on the earlier
  Kotlin 2.1.20 / Compose 1.8.2 toolchain. On Kotlin 2.4.21 / Compose 1.12.2 the suite has run in
  CI against the runner's Google Chrome (run 47179267856, part of `:convey:build`, passed; the log
  does not print a count).
- `.github/workflows/build.yml` runs on every pull request and push to `main`: JDK 21, the Android
  SDK packages above, `:convey:desktopTest`, `:convey:build` (with the wasmJs browser tests when the
  runner has Chrome or Chromium, skipped by name and reported in the step summary when it has
  none), `:hotswap:test`, and compiles both dev apps. Treat that workflow as the source of truth for
  what CI runs. Its last step calls `HereLiesAz/workflows`' `ci-report` action, which is what
  declares it as this repository's own CI to the central workflow sync (a workflow file the
  central registry does not know is otherwise refused, and the whole sync fails).
  `docs/CI.md` lists every workflow, the central rules they follow, and why the removed ones were
  removed.
  Until PR #57, `main` was red on two desktop render tests (630 tests, 2 failures in run
  47177170251), so the steps after `:convey:desktopTest` had never run. Both were library bugs:
  `ConveyMorphRenderTest.anExplicitContentColorStillWins` saw `rememberAnimatedMorphShape` animate a
  shape into itself on first composition, drawing a rectangle through `lerpPaths`' 64-point
  resample with its corners cut off; `ConveyRenderTest.bodyProseWrapsInsideItsWidthInsteadOfRunningOffTheEdge`
  saw `ConveyBody` set wrapped prose about one pixel apart (rows only as tall as Azrienoch's
  ascent plus descent), which it rightly could not read as separate lines. Fixing them exposed the
  iOS metadata failure above. Run 47179267856 (PR #57, commit `5da3baee`, 2026-12-03) is the first
  fully green run of the workflow: `:convey:desktopTest`, `:convey:build` with the wasmJs browser
  tests, `:hotswap:test`, `:dev-app:compileKotlinJvm` and `:android-dev-app:assembleDebug`.
  A failing test now prints its full assertion message in the Gradle log (`testLogging` in
  `convey/build.gradle.kts`).
- `:convey` depends on `conveyance-core` from HereLiesAz/Conveyance (the `Act` model), as an `api`
  dependency of `commonMain`, resolved from JitPack (`com.github.HereLiesAz.Conveyance:conveyance-core`,
  version `conveyanceCore` in `gradle/libs.versions.toml`, pinned to Conveyance's `0.7.0` tag
  (released by HereLiesAz/workflows; `0.5.4` was the first with the Act API, `0.5.6` adds
  `Act.crossesNetwork`); moving to a later release is that one line).
  `settings.gradle.kts` adds `maven("https://jitpack.io")` filtered to `com\.github\.HereLiesAz.*`.
  This build uses Kotlin 2.5.0, which reads klibs from older compilers; a klib from a newer Kotlin than this one would not link on wasmJs
  or iOS, so keep the pins together. Core's JitPack build (Linux) has no iOS klibs, so the macOS
  `publish-packages.yml` cannot publish this library until a core release with iOS klibs exists
  (`docs/RELEASING.md`, "The conveyance-core dependency"). The JitPack coordinate resolves and
  every Linux target compiles against it in CI (run 47179267856); it has not been resolved
  locally where this was written (no access to JitPack or Google Maven).
- The artifact version is read from `version.properties` by `convey/build.gradle.kts`
  (`-PconveyVersion=` overrides it for a release); `docs/RELEASING.md` has the process, the
  coordinates, and the licence packaging.
- `-PconveyRetireExpressiveShapeSplit=true` builds with `src/expressiveShapeMain` and
  graphics-shapes in `commonMain` for every target, so `:convey:compileKotlinWasmJs` and
  `compileKotlinIosSimulatorArm64` show whether the `expressiveShape` source-set split is still
  needed. It is off by default and the build is unchanged without it.

## Module shape

Top-level source files in `convey/src/commonMain/kotlin/compose/conveyance/` (a `foundation/`,
`internal/`, and `tokens/` subpackage hold the rest — see
[`LIBRARY.md`](convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md) for the full package
map and public-API-level detail):

- `ConveyGrammar` — the motion vocabulary contract (`ConveyMeaning` → `AnimationSpec`); every
  element's state motion should be driven through this, not a raw spec. Still outside it: `ConveyLife`,
  the SVO physics and `Modifier.conveyYield`. Content that opens, closes or becomes other content in place uses
  `conveyUnfold`/`conveyFold`/`conveyBecome` (`foundation/ConveyMotionSpecs.kt`), and a grammar meaning is retyped
  for a colour or a size with `retyped()` there; do not write another conversion.
- `ConveyStyle` — the customization levers (tone, shape family, density, motion speed,
  reduce-motion, palette, font family) as one value, provided via `ConveySystem(style = ...)` and read from
  `LocalConveyStyle`. `ConveySystem` hands elements a grammar already resolved through it
  (`ConveyGrammar.scaled`/`reduced`), so elements never scale durations themselves. The grammar
  is also reduced when the effective `ConveyMotionPolicy` is `Rest` (the system's `motionPolicy`
  argument, else the enclosing provider's, else the platform's reduced-motion setting), so the OS
  setting reaches every meaning and not only idle/kinetic motion. `ConveyGrammar.extend` works on a
  reduced grammar (existing entries are adopted, not re-declared). The default
  grammar declares eleven meanings (the original eight plus `refuse`, `yield`, `tell`);
  `ConveyGrammar.MAX_RECOMMENDED_MEANINGS` is 11. `foundation/ConveyState` is the nine-state
  vocabulary elements render (caller-owned state, never a hidden one) and
  `foundation/ConveyStateMotion` its engine. Both are covered by `commonTest`'s `ConveyStateTest`,
  which CI's `:convey:desktopTest` step runs; it passed in run 47179267856 (commit `5da3baee`,
  2026-12-03), where every desktop test passed.
- `ConveyAct` — the Act-first bridge to conveyance-core (`com.hereliesaz.conveyance`). Core owns
  the Act and everything it derives (verb, signature, inertia weight, reversibility, gates, reversal
  window); this file only maps where this library already had a name: `ActEmphasis.toConveyWeight()`/
  `ConveyWeight.toActEmphasis()`, `Verb.conveyMeaning`/`Act.conveyMeaning` (a grammar meaning only
  where one already says the verb: reveal -> `reveal`, enter/return -> `navigate`, refuse -> `refuse`,
  yield -> `yield`; create/destroy/alter/send -> null), `Gate.conveyEscortIdentity` (the `livesAt`
  element's value, the identity `ConveyEscortRegistry` escorts to) and `Gate.toConveyGate()`. The
  composables that take an Act are `ConveyOffer(act = ...)`, `ConveyReversal(act = ...)` and
  `Modifier.conveyGateLocation(ElementId)` (see `foundation/` below). `commonTest`'s `ConveyActTest`
  and `foundation/ConveyActOfferLogicTest` cover the mappings and the offer's gate and reversal
  decisions; `desktopTest`'s `ConveyActOfferTest` covers the composables.
- `ConveyActMotion` — motion derived from the act: `ConveyGrammar.forAct(act, operationCount)` (every
  meaning at the act's weight and practice, except `refuse`/`yield`/`tell`/`load`/`error`) and
  `timingOf(verb)` (the grammar's own word for a verb, else what core's `Signature` calls for).
  `ConveyOffer(act = ...)`, `ConveySeal`, `ConveyReversal(act = ...)`, `ConveyFuse` and `ConveyTether` apply it.
  `foundation/ConveyActStage` + `Modifier.conveyActTarget` play what a succeeded act did, and
  `ConveyEnter(act = ...)` grows what it opened. Tested in `ConveyActMotionTest` and
  `ConveyActStageDesktopTest`; not judged on a screen. A `ConveyDogEar` fold and a `ConveyBatonItem` with an `act`
  move at that act's weight. `ConveyShoal` and `ConveySummons` speak the plain grammar: selecting and escorting are
  not an act's consequence.
- `ConveyActWords` — the language engine held against the act: `conveyPromiseOf(purpose)` reads what an offer's leading
  verb promises (it shares a WordNet sense with a plain verb for looking, creating, destroying, altering or sending),
  `conveyWordsFinding(act, purpose)` says when that is not what the act does, and
  `ConveyActRegistry.assertWordsMatchActs()` checks a surface. A test tool: no element calls it, so an app that uses
  none of the language engine does not reach its data through an offer. English imperatives only; a vague verb (over 20 senses) or an
  unknown word is not judged, and an `Alter` act never is. Tested in `ConveyActWordsTest`.
- `ConveyWeight` — the canon's five-level emphasis outline (`Heroic`/`Primary`/`Secondary`/`Tertiary`/
  `Supporting`), matching convey-web's `weight.ts`: there is **no quota on any level but `Heroic`**
  (`emphasis.no-quota`), and a second visible `Heroic` demotes the whole outline one rung
  (`emphasis.hero-of-the-hill`, floored at `Supporting`). Declarations are never rewritten:
  `ConveyWeightRegistry.declaredWeight` is what was said and `resolvedWeight` what the outline can
  present (`emphasis.declared-vs-resolved`), also on `ConveyWeightClaim.resolved` from
  `rememberConveyWeightClaim`. Emphasis belongs to Acts: `ConveyOffer` claims its own `weight` and
  presents only the resolved level (to its content as `LocalConveyResolvedWeight`, in semantics as
  `ConveyResolvedWeightKey`), demoted while a second Heroic is on screen and restored when it
  leaves; `ConveyCard`/`ConveyListItem`/`ConveyTopBar` keep their weight claims for compatibility
  and present resolved the same way. No component draws anything from the level (emphasis is not
  colour or size), with one exception: `ConveyExpressiveOffer`'s default colours are
  `ConveyColor.containerFor` of the *resolved* weight, so it repaints one rung down while a second
  Heroic is on screen (`ConveyKnownBugsDesktopTest` reads the pixel). The expressive badges/tile
  (`ConveyExpressiveBadge`, `ConveyExpressiveCompoundBadge`, `ConveyExpressiveTile`) now claim
  their `weight` as `ConveyCard` does and colour from the resolved level, so they repaint one rung
  down during a contest (outside a system, the declaration); this is a difference from convey-web,
  whose badges still do not register and paint the declared weight
  (`ConveyResolvedEmphasisTest` covers Offer, Card and the badge; `ConveyKnownBugsDesktopTest`
  reads the badge's pixel). The registry counts only elements that are
  placed on screen with a non-empty area (`Modifier.conveyWeight` reports that), and each `ConveySystem` has its own
  registry; outside a system nothing is tracked. A contest is reported once, after it has outlasted
  `ConveyWeightRegistry.SETTLE_MILLIS` (a screen transition overlaps two Heroics for a moment).
  **Findings never throw by default**: they go to `ConveySystem(onViolation = ...)` or, when none is
  supplied, to the platform log (`defaultViolationHandler()`), identically on every target — there is
  no debug/release inference (the old `ConveyInitProvider` and `FLAG_DEBUGGABLE` read are gone).
  Throwing is opt-in: `ConveySystem(strict = true)` throws `ConveyViolationException` after
  reporting. `ConveyGrammar`'s own fail-fast on an undeclared meaning is separate: a plain
  unconditional `error(...)` that throws everywhere and does not route through the handler. `Ghost`
  is no longer a weight (a deprecated `ConveyWeight.Ghost` alias maps to `Supporting`); "Ghost" now
  means only the manifesto's undo-residue idea, implemented as `ConveyReversal`.
- `ConveyEmployment` — `employment.four-jobs`: an element earns at least 4 distinct jobs or declares
  itself `ambient`. Twelve `ConveyJob`s; `Invite`/`Locate`/`Identify`/`Receive` are *derived* and
  cannot be declared by hand (declaring one credits nothing and is reported); a component credits
  them through `conveyEmploymentOf(declared, derived, ambient)`. An ambient element that also
  declares jobs or offers an Act is reported as `AmbientThatWorks`. The per-surface ambient budget is
  gone (canon retired it). The registry is per `ConveySystem`; reporting goes through the same handler.
  The registry counts words. `ConveyJobAudit` reads behaviour: the claim is published in semantics
  (`ConveyEmploymentKey`), and `ConveyJobWitness.observe(semanticsRoot)` compares it with what the element's own
  semantics do. `Invite`, `Report` and `Identify` must hold whenever the element is on screen, so one never seen is
  *contradicted* and fails `assertEmployed()`; `Group`, `Progress`, `Confirm`, `Warn` and `Interrupt` are occasional and
  only *unproven* until a state shows them (`assertEmployed(strict = true)` fails those too); `Separate`, `Locate`,
  `Navigate` and `Receive` leave no trace in semantics and are never held against an element. An element whose state
  does an occasional job says so with the internal `Modifier.conveyJobEvidence`. It is a test tool: the semantics
  tree is not reachable from `commonMain` at run time.
- `ConveyPractice` — practice-decay (`practice.decay`): `ConveyPracticeRegistry` counts an element's genuine
  operations and remembers which Tells were taught; `conveyPracticeDecay()` turns a count into a
  `1f->floor` multiplier spent two ways — `AnimationSpec.decayed()` shortens a tween/stiffens a
  spring, `conveyPracticedAffordance()` plays a Tell at most once per registry and silences it once
  the key has operated. In-memory, per `ConveySystem`; `seed()`/`markTaught()` are the hooks for an
  app's own persistence.
- `ConveyAffordance` — self-revealing interactivity: a hint plays once per composition and `key`
  (use `conveyPracticedAffordance` for once per session), through a grammar meaning, and not at all
  under `ConveyMotionPolicy.Rest`; a `DragHint` loops only under `Full`.
- `ConveyInteraction` — ripple, press, long-press, swipe, grammar-driven. They observe the pointer
  without consuming it (`observePresses`, initial pass), so ripple, press and a click can share one
  element. `conveyPress(onClick = ...)` publishes a button role, focus and keyboard activation;
  `conveyLongPress` times from the press on the frame clock, and once it fires it consumes that
  press's release (initial pass) so a `clickable` on the same element does not also click;
  `conveySwipe` shows an offset that is a
  function of finger travel (`ConveySwipeMath`), works on either axis, and a cancelled drag never fires.
  Pointer hit areas are extended to Compose's 48dp minimum touch target, not by layout.
- `ConveyTransform` — scale/lift/rotate/slide transforms, grammar-driven; dp offsets are converted to
  pixels in the graphics layer.
- `ConveyMorph` — persistent-identity morphing between shapes and colors; `contentColor` defaults to
  the better of black or white on the container.
- `ConveyLife` — continuous idle motion for chrome that should read as "alive."
- `ConveyKineticText` — per-glyph kinetic text; also `ConveyKineticSentence`, which drives
  per-word motion from `ConveyVerb`'s classification of each word.
- `ConveyVerb` — deterministic verb classification (`ConveyVerbClass`, `ConveyVerbLexicon`) over
  real Princeton WordNet 3.0 + VerbNet 3.3 data (Simplified Lesk WSD included), plus
  `ConveyVerbClass.toEventTimeline()`, a verb's reduction onto the physical-event booleans
  `ConveySvoScene`'s force simulator drives from. See
  [`docs/kinetic-text-verb-classification.md`](convey/docs/kinetic-text-verb-classification.md).
- `ConveyNoun` — deterministic noun classification (`ConveyNounLexicon`) — animacy and count/mass
  — over the same WordNet data and disambiguation shape as `ConveyVerb`. See
  [`docs/Procedural Animation of Subject-Verb-Object Typography.md`](<convey/docs/Procedural Animation of Subject-Verb-Object Typography.md>).
- `ConveySvoScene` — the orchestrating composable: `parseSvo` (`ConveySvoParser.kt`, a scored
  chunker that declines rather than guess; `parseSvoHeuristic` is its words-only form) picks the
  subject, verb and object, the nouns and verb are classified, and `ConveySvoSimulation` (pure,
  fixed-step, built on `foundation/ConveyForceDynamics`) moves the subject toward the object
  (translate, collide, squash/stretch, gait bob/tilt for an animate subject) and then back. The
  whole sentence is laid out as ordinary wrapped text and only the three chosen words move, in
  place, read in the draw phase. Falls back to `ConveyKineticSentence` when the chunker declines
  and leaves everything still for a verb with no spatial component or under
  `ConveyMotionPolicy.Rest`.
- `ConveyLexicons` — `warmUp()`/`isLoaded`: parses the verb and noun blobs once, off the main
  thread. First use costs about 0.2 s and 6 MB (verbs) and 0.4 to 0.5 s and 45 to 50 MB (nouns)
  on a cold desktop JVM; the kinetic composables show plain text until it finishes.
- `ConveyMotionPolicy` (`Full`/`Economy`/`Rest`, with per-platform actuals reading the system's
  reduced-motion setting) is what `ConveyLife`, `ConveyKineticText`, `ConveySvoScene` and
  `ConveyBody` consult; `ConveyLifeMotion` is the pure frame math behind `Modifier.conveyLife`
  and `ConveyGraphemes` splits text into user-perceived characters so emoji and combining marks
  animate whole. `SteppedUnits.kt` (`ConveySteppedConfig`, `LocalConveySteppedConfig`) and
  `AzrienochFont.kt`/`AzrienochKineticText.kt` (package `compose.conveyance`; they sat in a stray
  package before, so the move is a breaking rename with no in-repo callers) round out the layer;
  `CONVEY_KINETIC_SETUP.md` next to them is the setup guide.
- `ConveyProvider` — the `ConveySystem` root that activates all enforcement.
- `internal/ConveyVerbData.kt` and `internal/ConveyNounData.kt` — **generated, do not hand-edit**;
  compiled WordNet/VerbNet data blobs. See each doc file's own "Generation pipeline" section for
  how they were made (the scripts are not in this repository, so they cannot be regenerated from here), and [`docs/THIRD_PARTY_NOTICES.md`](convey/docs/THIRD_PARTY_NOTICES.md) for
  their license attribution.

`foundation/` holds composables built on the above: `ConveyStateHost`, `ConveyFab`,
`ConveyConstruct`, `ConveyAttentionGrid`, `ConveyMorphControl`, `ConveyTopographicalLayout`
(procedural static layout keyed to a sentence's verb), `ConveyForceDynamics` (the pure-Kotlin
2D physics primitives `ConveySvoScene` consumes — no external physics engine dependency),
`ConveyEscort` (replaces disabled controls — a blocked act shakes and travels to its gate's
location instead of greying out), `ConveyReversal` (replaces confirm dialogs/undo snackbars —
a destroyed item collapses to a reversible residue in place; not `ConveyGhost`, since
the old `ConveyWeight.Ghost` tier is gone, and "Ghost" now means only this), `ConveyYield` (replaces
spinners/progress bars — the engaged element fills and compresses in place instead of a separate
progress object appearing beside it; the fill is anchored at the trailing edge and recedes toward
the leading edge, via `drawYieldFill`, because a fill growing from the leading edge reads as a
download. `ConveyHold`'s fill and `ConveyRail`'s completed segments deliberately still grow from
the leading edge), `ConveyMigration` (replaces empty-state illustrations —
an empty collection's creation control sits full-size and centered, then relocates to its
permanent corner and shrinks on first use), `ConveyOffer` (the framework's Act, offered —
composes `ConveyConstruct`+`ConveyEscort`+`ConveyStateHost` into one declaration with a gate, an
interrupt, and Invite/Progress/Success/Failure/Interrupted states; a destructive act's inverse is
`ConveyReversal` wrapping it, not a parameter on it. A second overload,
`ConveyOffer(act: Act, purpose, phase, onInvoke: (Act) -> Unit, ...)`, builds the same offer from a
conveyance-core `Act`: the act's emphasis is the declared weight, its `requires` gate the press and a
refused press escorts to the first unmet gate's `livesAt` (marked with
`Modifier.conveyGateLocation(ElementId)`), `onInvoke` receives the act, and a reversible destroy offered
outside a `ConveyReversal`, or inside another act's, is reported through the system's handler.
`ConveyReversal(item, state, act = ...)` defaults its window to core's `Reversal.windowMillis(act)`
(4/10/30/60 s by scope) and refuses an act that is not a reversible destruction. Every existing
`ConveyOffer`/`ConveyReversal` call site compiles unchanged; both overloads share one implementation),
`ConveyEnter` (`continuity.antecedent` for
navigation — a destination grows from the `Modifier.conveyOrigin`-marked element that led to it,
a scale/translate approximation of a shared-element transition, not yet visually verified against
a real display), `ConveyDesign`/`ConveyDesignPage` ("The Design Block" of the Manifesto's
typography part: automatic composition for semantic-level text. `ConveyDesignSolver` adjusts
size/weight/condensation/tracking so a block's (or, via `ConveyDesignPage`, a whole page's)
silhouette reads as balanced; condensation and weight render through real Azrienoch `wdth`/`wght`
axes via `conveyTypeFontFamily`, not an approximation). All widths in the solver are dp. Its
functions default to `naturalWidth`'s fixed per-character advance-width approximation (what
`ConveyDesignSolverTest` calls directly) and take an optional trailing `ConveyDesignMeasure`,
which receives the line's text, size, tracking, condensation and weight so a real measurer can
use all five. `ConveyDesign`/`ConveyDesignPage` take a `measure` parameter defaulting to
`rememberConveyDesignMeasure()`, a `TextMeasurer`-backed one that varies `fontSize`/
`letterSpacing` for real measurement on the (dominant, tried-first) size lever, with condensation
applied afterward as a linear scale correction rather than a second real measurement:
rebuilding a `FontFamily` at a different `wdth` per binary-search candidate would need
`conveyTypeFontFamily`'s `@Composable`/async-loaded `Font()` resolved fresh each time, which
can't run synchronously inside a solver loop (see that function's doc comment). Both composables
were rewritten recently: they size to the width the layout gives them (or `fullWidth`),
validate their input, and a line marked `isAct` must carry an `onClick`. The solver logic is
covered by `ConveyDesignSolverTest`; the composables themselves were not compiled or rendered
when they were rewritten, and `ConveyRenderTest` (desktopTest) is the check that does both.
`ConveyDecoration` (`ConveyActText`/`ConveyDecoratedText`, "Text as an Act": a persistent marker
on text that is itself an Act, plus a one-time Tell burst through the kinetic-typography engine
for an unpracticed instance; `ConveyDesignLine`'s `isAct` wires this into a design block's own
lines; the Tell and the practice count are decided by `conveyActTellDue`/`conveyActClick`, which
are unit-tested), `ConveyScrollParallax` (the scroll-linked-animation primitive: neither Compose
nor this library had a way to continuously map scroll position to a transform before this.
`Modifier.conveyScrollParallax` takes a `ConveyParallaxViewport` from
`rememberConveyParallaxViewport()` and stores each item's top edge as a number in snapshot
state, read in the draw phase via `graphicsLayer`, so a scroll re-layers items without
recomposing them. The older overload taking a `LayoutCoordinates` supplier is deprecated: the
viewport's own size and position were not observable through it), `ConveyBody` ("The Body Block":
`DESIGN`'s sibling for body-level prose. `Paragraph`/`Quote` lines are classified word by word by
the existing `ConveyVerbLexicon`/`ConveyNounLexicon` engine, and that one pass drives both
emotive idle motion, via the existing `ConveyVerbClass.toConveyLife()` mapping
`ConveyKineticSentence` already uses, and a fluid Azrienoch `wght` value via
`ConveyBodyClassifier`'s own ratio-tool weight-delta buckets. The classification is applied to
every line inside the block rather than offered per line, since prose read at length that
sometimes moves and sometimes doesn't reads as broken, but the *motion* is bounded by
`ConveyMotionPolicy`: `maxMotion` (default `Economy`, one cycle) and the person's own
reduced-motion setting, so under `Rest` the weights still vary and nothing moves. `ConveyBody`
owns its own scroll container when its height is bounded, and its lines make a scroll-linked
entrance via `conveyScrollParallax`, direction keyed to role: `Paragraph` horizontal, `Quote`
vertical. The entrance only runs when motion is allowed, the height is bounded and the content
overflows (`conveyBodyEntranceActive`), so nothing is left faded because it could not scroll
into view. It shows plain text until `ConveyLexicons` has loaded. Wired into both dev
galleries (`dev-app`/`android-dev-app`, see "Dev loop" below). An earlier version was visually
verified in this environment, Compose Desktop under Xvfb with software Skiko rendering (no GL
context available here), screenshotted via `java.awt.Robot`, with per-word weight variation
visible ("sprints"/"chasing" heavier than "considered"/"weighing"). That check predates the latest
rewrite of `ConveyBody`, `ConveyScrollParallax` and the lexicon loading, and has not been
repeated since), and a first batch of concrete visual components:
`ConveyListItem`, `ConveyCard`, `ConveyAvatar`, `ConveyBadge`, `ConveyChip`, `ConveySwitch`,
`ConveySegmentedControl`, `ConveyTopBar`, and `ConveyNavigationBar` (see LIBRARY.md for each).
`ConveyScrubField` is a number you drag: the finger pulls a dot out of the field on a line, the
dot lingers on release and springs home on `delight` while the field gulps it, and a tap types a
number. Its sizing, constraint, travel, formatting, parsing and commit rules are pure functions
tested in `commonTest`'s `ConveyScrubFieldTest`; `desktopTest`'s `ConveyScrubFieldDesktopTest` drives
the drag, typing, a refusal, a blur commit, a perpendicular swipe left to a parent scroll and the
accessibility actions headlessly. It is in both dev galleries
(`ScrubGallery`); how the spring looks has not been judged on a screen.
Six mechanisms invented in convey-web are ported at parity, and two more below (same rules, numbers and words):
`ConveyFuse` (an irreversible act's commit held while a fuse burns along the element's edge;
touch reverts, burning out commits and seals), `ConveyShoal` (multi-select without checkboxes:
long press, lean toward the centroid, an acts slot under the mass, a bulk destroy collapsing to
one Ghost), `ConveySummons` (a search field that lifts matching offers where they live and
escorts to or presses the chosen one) and `ConveyTether` (a network act hangs on a slack line
toward its destination while offline; the caller sets `online`, reports `land`/`refuse`, and a
hanging item can be taken back). `ConveySummons` reads `foundation/ConveyActRegistry`: every
`ConveyOffer(act = ...)` inside a `ConveySystem` registers its act, purpose and bounds there
(`LocalConveyActRegistry`). Shared internal helpers are in `foundation/ConveyInventionSupport.kt`.
`ConveyTether` refuses an act whose core `Act.crossesNetwork` (conveyance-core 0.5.6) is false. Differences
from the web: no automatic network detection (Compose has no portable signal), a refusal's reason
is laid out under the item rather than overlaid, Summons searches an offer's purpose but not its
content text, and Summons has no document-wide shortcut (convey-web's `/`): Compose has no
document key listener, and an ancestor's key handler cannot tell a text field's typing from a
command. Both skip an offer that is not on screen. `ConveyDogEar` (replaces "Discard unsaved changes?": leaving with edits keeps the draft and folds the
row's top-right corner; a tap, Enter or Space presses it flat and commits, a drag past 40 dp or Delete
tears it into a Ghost for 10 s that restores or lets the discard stand) and `ConveyPalimpsest` (replaces
sync-conflict modals: `compare(ours, theirs)` prints only the fields that differ twice, out of register,
in the field's own type; hover, focus or a press pulls them a line apart, a drag three quarters of the way
back, a tap or Enter keeps one, and the other is a 22 % Ghost for 10 s that reopens the conflict or commits).
Differences from the web for these two: a `ConveyDogEar` draft is an immutable value of the caller's type
rather than a structured clone, a row is named by `Item(name = ...)` rather than read from its text, a
palimpsest field's text is the `Field(text = ...)` argument and a kept value stands in for it until `text`
changes, and the palimpsest's hover target is the field's own box (the web's layer reaches half a line past
it; focus and a press separate the sheets too). Not done: dog-ear folds are not tab-ordered beside their rows
(each is a focusable corner of its own row), a second finger is not refused during a tear, and the
palimpsest has no inputs or rich text as fields and no more than two versions. `ConveyDogEarState.fold` throws
`IllegalArgumentException` for a blank id or an act that destroys (as `ConveyFuseState.start` does); a blank
or duplicate palimpsest `Field` key and a blank dog-ear `Item` id go to the system's violation handler.
Pure rules are tested in `commonTest` (`ConveyFuseTest`, `ConveyShoalTest`,
`ConveySummonsTest`, `ConveyTetherTest`, `ConveyDogEarTest`, `ConveyPalimpsestTest`) and the composables headlessly in `desktopTest` (the
same names with `Desktop`); none has been judged on a screen.
`ConveyAperture` (replaces permission pre-prompts: what needs the permission sits behind a six-blade iris
where it will appear, nothing is asked on load, pressing it is the ask; asking parts the blades,
granting swings them clear onto the content, a refusal shuts them with one shake and says why, and pressing it
again escorts to the gate location named by `escortTo`) and `ConveyUnderstudy` (replaces onboarding carousels:
an empty list shows one example of itself, performs it once on `tell` growing out of the `conveyOrigin`-marked
control and pulsing each `Step`, rests at 55 % with a dashed edge, and the first real item folds it to a 28 dp
Ghost for 10 s that brings it back) are the first two built in Claude Design before code, then in convey-web,
then here: the same blade geometry (`ConveyAperturePin` 1.5, angles 0/4/9/92, opening `1.5 sin angle`), words,
jobs and Ghost numbers. Differences from the web: asking is the caller's `request` lambda (it returns the grant or
throws `ConveyPermissionDenied`/`ConveyPermissionMissing`; there are no built-in requesters) and the app reports a
permission's changes with `granted()`/`denied()`/`promptable()`/`startDenied()` (Compose has no portable permissions
signal); the aperture's content is composed only while open, not kept inert; the understudy's example text is the
`name` argument, it performs when first composed rather than when scrolled into view (a lazy list composes it at
that moment), and it is made inert by swallowing pointer input and clearing semantics. The Ghost stays 28 dp:
Compose widens the pointer target to its 48 dp minimum without growing the layout. Pure rules are tested in
`commonTest` (`ConveyApertureTest`, `ConveyUnderstudyTest`) and the composables headlessly in `desktopTest`
(`ConveyApertureDesktopTest`, `ConveyUnderstudyDesktopTest`). These two were written where no Android SDK or
Google Maven access exists, so CI's `:convey:desktopTest` is the first thing that compiled and ran them.
All eight have a captioned demo in the dev gallery (`InventionsGallery`, owned state in the gallery, motion policy read by the elements); it compiles in CI but has not been judged on a screen.
Twelve stateful elements build on the nine-state vocabulary: `ConveyField`, `ConveySlider`,
`ConveyChoice`, `ConveyStepper`, `ConveyHold`, `ConveyRail`, `ConveyDisclosure`, `ConveySheet`,
`ConveyMenu`, `ConveyTabs`, `ConveyNotice` and `ConveyTell`; the eight elements above (`ConveyOffer`,
`ConveyChip`, `ConveySwitch`, `ConveySegmentedControl`, `ConveyBadge`, `ConveyCard`,
`ConveyListItem`, `ConveyAvatar`) were evolved to take the same defaulted `state`/`labels`/`style`
parameters without breaking any existing call site. See LIBRARY.md for each. The indeterminate
Yielding loop follows `ConveyMotionPolicy` (loops under `Full`, one pass under `Economy`, none
under `Rest`, and none when the `yield` meaning is a snap), resting on a half-strength full-width
tint where it may not loop, as convey-web's `<convey-yield>` does; under `Rest` the compression
and the fill are set at once rather than animated. The evolved elements' sweep (`evolvedYieldFill`:
offer, chip, card, list item) follows the same rule. `ConveyEnter` appears at once under a `Rest`
policy. Every refusal shake (the state
engine's, `ConveyEscorted`'s, `ConveyOffer`'s escort) is the one `playRefuseShake`, timed by the
grammar's `refuse` (260 ms by default, none under reduced motion; its four steps always add up to
exactly that duration); the escort's own shake used to
be a hand-timed 160 ms. `ConveyOffer` credits its own jobs (Progress, Report, Confirm, Warn, plus
Interrupt when it can be interrupted, and the derived Invite). `ConveyNavigationBar` is a selectable
group of `Role.Tab` nodes with `selected`. `ConveyOriginRegistry` keeps the 256 most recently laid
out origins (`capacity`), and `ConveyEnter` re-measures when its `key` changes. Known gaps:
`ConveySheet` has no Residue; `ConveyRail` does not scroll; `ConveyHold`'s screen-reader long-click
action skips the hold time; `ConveyTabs`' indicator uses `morph`, not `navigate`; of the twelve new
elements `ConveySlider`, `ConveyMenu` and a masked `ConveyField` have desktop UI tests, `ConveyTabs`,
`ConveyNotice` and `ConveyTell` only a check of their jobs, and the other six pure-logic tests alone (of the evolved ones, `ConveyOffer`,
`ConveyChip`, `ConveySwitch`, `ConveySegmentedControl` and `ConveyBadge` have them; `ConveyCard`
has only `ConveyResolvedEmphasisTest`'s resolved-weight check, `ConveyListItem` and `ConveyAvatar`
have none beyond the jobs audit). Every element that acts declares `ConveyEmployment` jobs, and
`ConveyJobAuditDesktopTest` composes each one and holds the claim against what it publishes; the containers
(`ConveyCard`, `ConveyAvatar`, `ConveyBadge`, `ConveyTopBar`, `ConveyConstruct`, `ConveyStateHost`) claim nothing,
because only their caller knows what they are for. The dev gallery (`ElementGallery` in
`dev-gallery/`, shown by both dev apps) demos a state picker over a subset of them; the Android copy
compiles (CI's `:android-dev-app:assembleDebug`) but has not been run on a device.
`ConveyOffer` and an interactive `ConveyChip` publish real accessibility semantics (role, selected/
phase state, onClick label, live region, keyboard focus and activation) — covered by Compose UI
tests in `convey/src/desktopTest/` (`runComposeUiTest`, desktop target only: the compose-ui-test
host isn't wired for the Android host test or wasmJs here). The same kind of test covers
`ConveySwitch`, `ConveySegmentedControl`, `ConveyBadge` and a blocked or removed chip
(`ConveyEvolvedSemanticsTest`), `ConveyFab`'s actions (`ConveyFabTest`) and
`conveyPress`/`conveyLongPress` (`ConveyInteractionDesktopTest`). Verified under headless desktop
semantics, not against a real TalkBack/VoiceOver session.
`tokens/` holds `ConveyMotion`/`ConveyShape`/`ConveyColor`/`ConveySize`/`ConveyType`. `ConveyColor`'s
reference palette is the real Material Design 3 baseline dark color scheme (seed `#6750A4`), not
an invented hue set — deliberate parity with the wider Conveyance ecosystem's own
[`conveyance-expressive`](https://github.com/HereLiesAz/conveyance-expressive) composable-set
library's `ExpressiveRole` container colors, one of that ecosystem's five real, physically/
spec-grounded style systems (`-h2g2`, `-expressive`, `-liquid`, `-bacterium`, `-space`).
`Surface` and `SurfaceContainer*` are the published M3 dark tokens (Neutral 6/10/12/17/22), checked
against androidx's `ColorDarkTokens`; `Warning`/`Success` are hand-picked, since M3 has neither role. `ConveyExpressiveShape`
(also in `tokens/`) is the real M3 Expressive 35-polygon `MaterialShapes` vocabulary, ported
directly from Google's own AOSP `MaterialShapes.kt` source (Apache 2.0, see
`docs/THIRD_PARTY_NOTICES.md`) rather than depended on through the `androidx.compose.material3`
artifact directly — when this port was written, that artifact shipped M3 Expressive only on a much
newer Compose/Kotlin toolchain than this project's then-pinned Kotlin 2.1.20, and a second, differently-versioned material3
alongside the JetBrains Compose Multiplatform `compose.material3` this module already depends
on risks real classpath conflicts. This port depends only on `androidx.graphics:graphics-shapes`
(the lower-level KMP geometry library `MaterialShapes` itself is built on). That dependency's
`wasmJs` variant is compiled by Kotlin 2.2.0 (confirmed via its klib manifest) and failed to link
against the then-pinned Kotlin 2.1.20 with a blanket "unresolved reference" — verified for
real, not assumed: `:convey:compileKotlinWasmJs` failed this way with the dependency in
`commonMain`. So `ConveyExpressiveShape.kt` and its dependency live in an `expressiveShapeMain`
intermediate source set (a custom `expressiveShape` group in `applyDefaultHierarchyTemplate`)
that only the Android and desktop compilations belong to. **The Kotlin pin that reason rested on
is gone (now 2.5.0); the split is kept unchanged and whether wasmJs/iOS can now take the
dependency in `commonMain` has not been re-tested.**
Wired into both dev galleries (`dev-app`/`android-dev-app`) as a real, visible clip-shape demo —
not just inert tokens — and actually visually verified: see "Dev loop" below for the same
Xvfb/`java.awt.Robot` screenshot method used for `ConveyBody`.
`ConveyExpressiveType` (`tokens/ConveyExpressiveType.kt`) is the real M3 15-step type scale
(five roles — Display/Headline/Title/Body/Label — times three sizes), ported from
`conveyance-expressive`'s own `Type.kt`/`ExpressiveType`, including its `step(name)` lookup and
h2g2-style aliases (`hero`, `section`, `lead`, `body`, `eyebrow`, `micro`). Lives in `commonMain`
(no `ConveyExpressiveShape` dependency), so it compiles and works on every target including
wasmJs. `foundation/ConveyExpressiveBadge.kt` and `foundation/ConveyExpressiveOffer.kt` (in the
same `expressiveShapeMain` source set as `ConveyExpressiveShape`, for the same reason) port the
rest of `conveyance-expressive`'s `Templates.kt` composable gamut — `ShapeBadge`, `CompoundBadge`,
`TitleTile`, `MorphControl` — as `ConveyExpressiveBadge`, `ConveyExpressiveCompoundBadge`,
`ConveyExpressiveTile`, and `ConveyExpressiveOffer`, re-parametrized onto this library's own
`ConveyWeight`/`ConveyColor` vocabulary and, for the last one, `ConveyOffer`/`ConveyOfferPhase`
rather than porting `conveyance-expressive`'s own generic `ComposableRequest`/`Templates.registry`
manifest-indirection layer, which is specific to that library's `.azp` system. `ConveyExpressiveOffer`
is a thin wrapper around `ConveyOffer` that swaps `targetShape` to a different
`ConveyExpressiveShape` polygon per `ConveyOfferPhase` (rest/busy/resolved) — the actual morph
animation between those shapes is `ConveyOffer`'s own `ConveyStateHost`, exactly the same
point-sampled path-interpolation mechanism every other `ConveyStateHost`-based composable in this
library already uses, not a second morph engine. An earlier version of this composable instead
drove a continuous `androidx.graphics.shapes.Morph` itself, computing a new shape every frame for
a self-pulsing "still working" effect during `Progress` — this fought `ConveyStateHost`'s own
morph layer (which re-interpolates from whatever the previous frame's shape was on every single
value change) and never visually settled; removed in favor of the simpler discrete-shape-per-phase
design once a real screenshot showed the wrong result, not assumed correct from the code alone.
That same screenshot-driven check also caught a real, pre-existing bug in both `ConveyStateHost`
(`foundation/ConveyStateHost.kt`) and `ConveyMorph` (`ConveyMorph.kt`): their inner `Box` applied
`.drawBehind { drawRect(color) }.clip(shape)` — `drawBehind` outside `clip` in the modifier chain,
so the background fill was painted as an unclipped rectangle and the clip shape had no visible
effect on it at all. Every consumer of either composable was affected, not just the new one; fixed
by swapping the order to `.clip(shape).drawBehind { drawRect(color) }` (the same order
`Modifier.clip(shape).background(color)` always needs), confirmed against a live screenshot showing
an actual circle/cookie9Sided/heart shape morph rather than a plain rectangle. All five new
composables are wired into both dev galleries and visually verified the same way.
`ConveyTypeAxis` ranges are the font's own: `wght` 100-900, `wdth` 0-100 (0 is the monospaced setting; `ConveyDesign`'s condensation floor stays 75), `SERF` 0 sans to 100 slab (the sans/serif choice, one file); `ConveyTypePreset` names every weight Thin to Black plus `Condensed`, `Mono`, `Sans` and `Slab`.
The shipped font is the Azrienoch release pinned in `fonts/azrienoch.pin.json` (v1.3.1, size and SHA-256 per asset, published by the central registry from HereLiesAz/azrienoch); `scripts/vendor-azrienoch.mjs` verifies it into `vendor/azrienoch` (kept out of LFS by `.gitattributes`), `.github/workflows/vendor-azrienoch.yml` is HereLiesAz/workflows' reviewed caller, and `ConveyFontPinTest` fails unless the Compose resource and the vendored files hash to the pin (written where Gradle could not run; CI's `:convey:desktopTest` is its first run).
`ConveyType` is this library's official typeface — [Azrienoch](https://github.com/HereLiesAz/Azrienoch),
a multiplex variable font (SIL OFL 1.1) exposing `wght`/`wdth`/`SERF`/`GRAD` as one family
instead of a family per weight or style; the compiled font ships as a Compose resource
(`src/commonMain/composeResources/font/azrienoch_vf.ttf`). It must stay the *only* file with that stem in `font/`: Compose Resources keys by stem, and a
second file (a `.woff2` was briefly shipped alongside) makes `Res.font.azrienoch_vf` ambiguous so
`conveyTypeFontFamily` throws on every target (`ConveyTypeFontFamilyTest` composes it for real). Compose's `TextStyle` has no live
`fontVariationSettings` field (confirmed against the actual class this project's pinned Compose
Multiplatform version compiles against), so `conveyTypeFontFamily(variation)` bakes a
`ConveyTypeVariation` (a fixed axis point — see `ConveyTypePreset` for named ones) into its own
`FontFamily`; a live slider UI just calls it again each recomposition. See `docs/THIRD_PARTY_NOTICES.md`
for the font's license (`docs/Azrienoch-OFL.txt` travels with it) and `ConveyType.kt`'s own doc
comment for the honest per-platform caveat on the two custom axes (`SERF`/`GRAD`): this module
compiles clean on `androidLibrary`/`desktop`/`wasmJs` (and `iosArm64`/`iosSimulatorArm64` compile
too, though no macOS host here to run them). Desktop's actual rendered output (including this
specimen) has been visually verified in this environment — `:dev-app:run` under Xvfb, screenshotted
via `java.awt.Robot` — with software Skiko rendering, since no real GL context is available here
(`Cannot create Linux GL context`, Skiko falls back automatically); Android and wasmJs's actual
on-screen rendering has not (no emulator/device, no display for a real browser here respectively,
though wasmJs's own component tests now run for real against headless Chromium — see "Building"
above) — `wght`/`wdth` are safe everywhere regardless.

## Dev loop

Three extra Gradle modules exist purely to iterate on `convey/`'s composables faster; none of
them are published, and none change what `:convey:build` produces:

- `dev-app` — a plain JVM application module hosting a small gallery
  (`dev-app/src/jvmMain/kotlin/compose/conveyance/dev/Dev.kt`) that exercises the kinetic
  typography composables. `./gradlew :dev-app:hotRunJvm` runs it under [Compose Hot
  Reload](https://kotlinlang.org/docs/multiplatform/compose-hot-reload.html): edit a composable
  and save, and the running JVM picks up the change without restarting. It has to be a separate
  application module rather than living inside `convey` itself — Hot Reload doesn't register any
  `hotRun*` task applied inside a Kotlin Multiplatform *library* module. Every plugin `dev-app`
  shares with `convey` (Kotlin, Compose) is declared once, unapplied, at the root
  `build.gradle.kts`; declaring it per-subproject instead loads two separate instances of the
  Kotlin Gradle Plugin, which silently breaks Hot Reload's plugin-identity check with no build
  failure, only a logged warning — see that file's comment if this needs touching again.
- `dev-gallery/kotlin` — not a module: one source folder both dev apps compile, so there is one copy of the element,
  inventions, menu, scrub, shapes, archetypes and work galleries. `CommissionScreen` there is a real screen built only
  from the library: a mural proposal priced by area, gated acts, undo by residue, a draft that survives a restart and an
  outbox on disk. `./gradlew :dev-app:jvmTest` drives it end to end, holds its acts to the conscience and to their
  words, and holds every gallery's elements to the jobs they claim. "Sending" writes a file; nothing leaves the machine.
- `android-dev-app` — the same idea for an actual Android device: a real, installable
  `com.android.application` module (`convey` itself can't be `adb install`ed, it's a library) with
  a `MainActivity` hosting the shared galleries and `CommissionScreen` (it leaves out `dev-app`'s Azrienoch axis
  sliders and its standalone `ConveyKineticText`/`ConveyLife` demo). Needs a matching `jvmTarget`/`compileOptions` pin to `JVM_11`, same as `convey`'s own
  `androidLibrary` target. (Under AGP 8 it also needed its own `org.jetbrains.kotlin.android`
  plugin — without it Gradle registered no `compileDebugKotlin` task and silently dropped
  `MainActivity.kt`, producing an APK with no launcher activity; AGP 9 has built-in Kotlin, so
  that plugin is gone.) confirmed and fixed for real, not just inferred from
  reading the build script (`./gradlew :android-dev-app:assembleDebug` now actually compiles and
  packages it).
- `hotswap` — a free, from-scratch, on-device hot-swap tool for `android-dev-app`, since Compose
  Hot Reload is desktop-only and the equivalent third-party tool (HotSwan) is paid. It re-dexes one
  changed class with `d8` (device API level and `android.jar` passed in; refuses when d8 produced
  more than the single class ART accepts), redefines it on an already-running debuggable process
  over JDWP, then broadcasts a reload trigger to an exported, `android.permission.DUMP`-guarded
  receiver in `MainActivity`. Whether that matches how Android Studio's Apply Changes works is not
  claimed. See `hotswap/README.md` for how it works and what is and isn't verified: this sandbox
  has no Android device, so the JDWP wire format and the host-side logic are unit-tested, and the
  real on-device redefinition and broadcast path is not.

## Docs accuracy discipline

The two research reports in `convey/docs/` (verb classification and procedural animation) are written with an "Implementation status" section
added at the top of each, stating plainly what's real (built against actual WordNet/VerbNet data,
not a hand-curated word list), what's an honest approximation and why, and what's explicitly out
of scope and why it can't be built here. When touching the code those sections describe, check
the claims against the current source before leaving them — they drift like any other doc, and
this repo's convention is to keep them honest rather than aspirational.

<!-- entire-agent:begin -->
Read .entire/agent-guide.md for this repository's workflow, source inspection, and verification guidance.
@.entire/agent-guide.md
<!-- entire-agent:end -->
