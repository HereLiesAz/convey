# Changelog

Pre-1.0: a minor release may change public API and says so here; a patch release does not (see
[docs/RELEASING.md](docs/RELEASING.md)). 0.8.8 changes API in a patch release anyway, and says so.

## Unreleased

### Added

- **The orb takes any icon** (`OrbShell(icon = ...)`) and **its fill can be thinned** (`fillOpacity`).
- **`Modifier.orbBackdrop(state, icon)`**: content names the icon the orb wears while over it.
- **`OrbMorphIcon`**: any icon flows into any other.
- The orb moves by arrow keys and assistive-technology actions, closes on Escape and back, takes the style's
  typeface; `rememberOrbState()` keeps its drop point; `OrbIcon.Draw.keyed`.
- `ConveySheet` closes on the platform back gesture and keeps keyboard focus while open;
  `Modifier.conveyBeneathSheet(open)` hides what it covers from assistive technology and the keyboard.
- **`ConveySheet(onUndo = ...)`.** While the sheet is closed and `ConveyState.Residue`, an Undo unfolds where it
  went, beside the control named by `originKey`.
- **`orbMaterialColors()`**, the Material theme colours `orbColors()` used to return.
- **`ConveyHold(stopActionLabel = ...)`**, the name of the screen-reader action that lets go of a hold.
- **Motion derived from the act.** `ConveyOffer(act = ...)`, `ConveySeal`, `ConveyReversal(act = ...)`,
  `ConveyFuse` and `ConveyTether` speak the grammar at the act's own weight (`ConveyGrammar.forAct`): a
  heavy act starts slower and does not overshoot. An offer also gets quicker with practice, down to the
  floor its stakes allow; an irreversible heavy act never does. `refuse`, `yield`, `tell`, `load` and
  `error` are the same on every act. **Offers of an act therefore move differently than in 0.9.0.**
- `ConveyActStage` and `Modifier.conveyActTarget(ElementId)`: when an offer's phase becomes `Success`,
  what the act did is played from its core `Signature`. A send fades into its destination, a creation
  lands whole in its collection, an alteration shows where it changed; under `Rest` the target is
  outlined and nothing travels. The commit is felt once, by weight.
- `ConveyEnter(act = ...)`: what an `enter` or `reveal` opened grows out of the offer that was pressed.
- `ConveyGrammar.timingOf(Verb)`: a verb's own meaning if the grammar declares one by its name
  (`"send"`, `"create"`, ...), else the timing its signature calls for.
- **The jobs check looks at behaviour.** `ConveyJobWitness` reads a semantics tree and fails an element that
  claims a job it is never seen doing. `ConveySwitch`, `ConveySegmentedControl`, interactive `ConveyChip` and
  `ConveyListItem`, `ConveyFab`, `ConveyNavigationBar`, `ConveyMorphControl` and the residue of `ConveyReversal` now
  register employment; they registered none. `ConveyConscienceBridge` audits the jobs an offer really claims.
- `conveyReagent` publishes its reactions as accessibility actions, and says what it goes with. They needed a drag.
- `ConveyProse`: a quantity is an adjustable value to a screen reader.
- **The words on an act are checked against the act.** `ConveyActRegistry.assertWordsMatchActs()` fails an offer whose
  leading verb promises something else ("Edit" on a deletion), read with the library's WordNet data. English only.
- `toAuditFrame(escorts = ...)` audits every act's gates against the locations marked on the surface;
  `ConveyEscortRegistry.hasLocation`.
- `ConveyBatonItem(act = ...)`; a baton's flight and a dog-ear fold move at their act's weight.
- `CommissionScreen` in the dev apps, a real screen with an end-to-end test; `:dev-app:jvmTest` runs in CI.

### Changed

- The expressive badge, compound badge, tile and offer draw from the style's palette; default colours are unchanged.
- `ConveyUnderstudy` performs its example when first scrolled into view, not when first composed.
- `OrbIcon.Vector` and `OrbIcon.Draw` compare by content; the orb morphs only between different icons.
- **The orb wears the style's palette.** `orbColors()` read the Material theme; pass
  `colors = orbMaterialColors()` to keep that.
- **The expressive shapes, badges, tile and offer, and the orb, are on every target.** They were Android and desktop
  only; they are now in `commonMain`, so wasmJs and iOS have them too.
- `ConveyRail` scrolls when its steps do not fit, instead of squeezing the lines between them to nothing.
- `ConveyTabs`' indicator travels with its panels (`navigate`) instead of at its own speed (`morph`).
- 27 elements read `ConveyStyle.palette`, not `MaterialTheme.colorScheme`: **an app that coloured them through
  Material alone must set the palette.** See `docs/PALETTE.md`; the orb still follows Material.
- `ConveyBench`, `ConveyLedger`, `ConveyReceipt`, `ConveyScope`, `ConveyStrata`, `ConveyDelta`, `ConveyGraftSeam`,
  `ConveyPleat`, `ConveyCheckpoint`, `ConveyMargin` and `ConveyHorizonLine` move on the grammar, and do not move
  under `Rest`. They used Compose's default springs.
- `ConveyFidelity` dissolves one side into the other by its `fidelity`. It switched at the halfway mark.
- Ten elements no longer print or speak instructions ("Press to adjust", "Hold to confirm"): the act is in the
  accessibility action's name. `ConveyHold`'s default label is "Confirm".
- Jobs that `ConveyMargin`, `ConveyLedger`, `ConveyGraftSeam`, `ConveyReturnPinRail`, `ConveyBurnEdge`, `ConveyFidelity`,
  `ConveyHorizonLine` and `ConveyTradeoff` never did are gone from their public `...Jobs` sets.

### Fixed

- `ConveyDogEar` refuses a second finger while a fold is dragged, so it cannot save or tear another draft mid-tear.
- **A screen reader could confirm a `ConveyHold` at once.** Its long-press action now starts the hold, which runs
  for the same time and can be let go. A key held down no longer goes on holding after focus has left.
- **`ConveyField`'s `onSubmit` never ran** unless the caller named an IME action: the documented default of Done
  was not applied.
- **A blocked `ConveyField` did not refuse.** A press, Enter or a screen reader's click now calls `onRefuse` and
  escorts to the gate, as documented.
- What a card, row or chip folded away as `Residue` was still read out and still reachable with Tab.
- A build that declares iOS targets could not resolve conveyance-core from JitPack (`docs/RELEASING.md`).
- **Refusal.** Under reduced motion `ConveyStateController.refuse` showed `Refused` for 0 ms; it is now
  held still for 700 ms, and a failed `yieldWhile` for at least 1.6 s. Work that throws ends as a refusal
  (and rethrows), and cancelled work returns the element to where it was: neither leaves it `Yielding`.
  Every refusal in the library plays one curve; seven elements had a different one.
- `ConveyFidelity`: a page can be scrolled from on top of it. Its hidden side swallowed the touch.
- `ConveySeal`: a key hold ends when focus leaves, and any hold ends when the act changes. Either could seal unheld.
- `ConveySieve`: a pivot always leaves something matching. `ConveyLedger`: removing a line no longer animates the next one.
- `ConveyActStage`: a target replaced in a crossfade is kept, and one scrolled out of sight is not flown to.
  A name two elements carry goes back to the one that is left.
- `ConveyField`: the text input has a name for a screen reader; its label was outside it.
- `ConveySegmentedControl`: the selected label is drawn in the colour made for its fill. It could not be read.
- `ConveyNotice` with nothing to say, `ConveyNucleationHost` with no mode and a `ConveyUnderstudy` still showing its
  example no longer claim jobs they are not doing.
- **Escort.** An escort to a field lands in the field, not on the box around it.
  `ConveyEscortRegistry.escortTo` returns whether there was somewhere to go, and reports a
  gate no element is marked as the location of, once per gate, through the system's handler.
- `ConveyOffer`: an `Interrupted` act can be started again. It ignored every press.
- `ConveySeal`: works from the keyboard and a screen reader, honours `Act.requires` (shake, then
  escort), is never marked disabled, draws from the palette, and has a trailing `registry` parameter.
- `ConveyHold`: a hold whose act stops being available before it completes no longer confirms.
- `ConveyTug`: the pull starts when the finger goes down. It read a press nothing reported.
- `ConveySlider`: the handle and title are at the right end in right-to-left layouts.
- `ConveyProse`: a verb already running is not run again; one drag can step a quantity many times.
- `ConveySieve`: a facet nothing matches is refused (`ConveySievePressResult.Refused`, a new case a
  `when` must handle); restoring a Ghost brings back everything its pivot dropped.
- `ConveyBurnEdge`: `onCommit` is now nullable and defaults to null, in which case nothing expires. The
  old default discarded the batch after 10 s without telling anyone. The strip animates in and out.
- `Modifier.conveyBatonDock()` marks a dock. It did nothing.
- `ConveyAttentionGrid`: the expanded surface grows out of the tile it came from and folds back into it;
  keyboard focus attends a tile as hovering does.
- `ConveyMorphControl`: `onCollapse` is called, by pressing the value badge (`collapseLabel`).
- `ConveyFab`: the icon stays and turns into the button that closes it (`closeLabel`).
- `ConveySubmitButton`: a failure can be pressed to try again; it is never disabled and says its state.
- `ConveySegmentedControl`, `ConveyTabs`, `ConveyRail`, `ConveyListItem`, `ConveyChip`: the reason a
  thing is blocked is drawn, not only spoken. The segmented control no longer fills the height offered.
- Ten controls were two tab stops each; each is one.
- `ConveyNotice`: its dot and slot leave when they should. `ConveyChip`: no "Undo" without an `onUndo`.
  `ConveyAperture`: a cancelled ask closes it. `ConveyConstruct`: `modifier` is applied, and
  `ConveySystem` provides `LocalConveyConstructRegistry`. `ConveyDelta`: a difference under 1 no longer
  reads "+0". `ConveyAvatar` and blocked `ConveyField`/`ConveySlider` pulse once under `Economy`.
  `ConveySvoScene`: a preposition is never taken for the object.

## 0.9.0

- Toolchain: Kotlin 2.5.0, Compose Multiplatform 1.13.0, material3 1.13.0 (declared directly; the
  `compose.material3` accessor resolves 1.9.0), Gradle 9.9.4, Android platform 37.2, build-tools
  37.0.0; JDK stays 21. wasmJs and iOS consumers need Kotlin 2.5.0 or newer.
- `conveyance-core` 0.7.0, activity-compose 1.13.1, core-ktx 1.20.0, Dokka 2.3.1, Azrienoch v1.3.1.
- `ConveyField(masked = true)`: masked entry for secrets, all new parameters defaulted (a field
  without `masked` renders and behaves as before). `masked`, `maskCharacter`
  (`ConveyDefaultMaskCharacter`), `revealable`, `revealLabels` (`ConveyRevealLabels`) and
  `lastCharacterMillis`, between `keyboardOptions` and `onSubmit`. Characters draw as the mask
  glyph; the just-typed character shows for the grammar's `yield` period (none under
  reduce-motion); a trailing show/hide control (48 dp, `shape.control`, its own accessible
  button with shown/hidden state) toggles clear text. Secret-entry hygiene: password keyboard
  and autocorrect off, copy and cut withheld while masked (paste allowed), marked as a password
  to accessibility services, the value in no semantics text. `FLAG_SECURE` is the app's. See
  [docs/MASKED-FIELD.md](docs/MASKED-FIELD.md).
- `ConveyMenu`: icons, a rail and nested options, all defaulted (existing calls render as before).
  `ConveyMenuItem(icon, children, nested)`; `ConveyMenu(icon, iconOnly, unfold, backLabel)`;
  `ConveyMenuUnfold` (`Up`/`Down`: the menu unfolds as icons only with a floating label beside
  each) and `ConveyMenuNested` (`Expand` inline, or `Drill` with a back row, per item, any depth).
  Inline children grow in on `reveal` and fold away on `dismiss` (reverse stagger; instant under
  reduce-motion). See [docs/MENU.md](docs/MENU.md).
- `ConveySlider` no longer jumps the handle to the touch on touch-down. Off the handle, a drag along
  the slider takes over (the handle goes to the finger and follows), a drag across it is left to the
  scrolling column, and a tap moves the handle on release. `jumpToTouch = false` makes only the
  handle itself movable by touch. A scroll that starts on a slider in a scrollable column therefore
  scrolls the column.

- `ConveyStyle.fontFamily` (default null, today's look): the typeface `ConveySystem` provides to the
  text below it, and `ConveyField`'s input text. Elements that set their own family (kinetic and
  design text) keep it.
- `ConveyChip(outline = BorderStroke?)`: an outline drawn on the visible chip, inside the 48 dp
  touch-target box. A border in `modifier` rings the box, not the chip, because `modifier` lands on
  the outer box.
- `ConveySlider`'s default `valueLabel` writes the decimals a narrow range or a fractional `step`
  needs. A 0..1 slider reads `0.40` instead of `0`; integer ranges read as before. An explicit
  `valueLabel` is unchanged.

## 0.8.8

### Added

- `ConveyShapeSet.Rectangle`: square corners on controls and surfaces. See
  [docs/SHAPES-AND-WIGGLE.md](docs/SHAPES-AND-WIGGLE.md).
- `ConveySlider`: an occasional idle wiggle along the slider's axis, with turn-taking across
  sliders through `ConveyWiggleRegistry` (one at a time, a quiet gap after each). `wiggle = false`
  turns it off; `wiggleRegistry` takes your own registry.
- `ConveyPalette` and `ConveyStyle.palette`: one colour per `ConveyColor` role, default equal to
  `ConveyColor`. The core foundation elements and the press focus ring draw from it, so any of them
  can be recoloured, including `ConveySheet`. See [docs/PALETTE.md](docs/PALETTE.md).
- `ShapesGallery` in both dev apps, demonstrating the shape families, the wiggle and the palette.

### Changed (source-incompatible in places)

- `ConveyShapeSet` is a data class of any two shapes (`control`, `surface`), not an enum. The
  presets `Pill`, `Soft`, `Organic` and `Rectangle` keep their names. An exhaustive `when` over the
  old enum needs an `else`; `ConveyShapeSet.entries` and `valueOf` are gone.
- The chip's remove target, the navigation bar's pill, the notice dot, the rail segment and the
  tab badge take the family's control shape instead of always being circular. `Pill` is unchanged;
  `Soft`, `Organic` and `Rectangle` now change them.
- `ConveyCard`'s `color` defaults to `Color.Unspecified` (the palette's `surfaceContainer`) and
  `ConveyInputMessage`'s `color` likewise. Colour parameters across the foundation elements
  default to the matching palette role; an explicit colour still wins.
- `ConveyTone.Mono` still uses the reference on-surface and surface colours; use
  `ConveyTone.Accent(palette.onSurface, palette.surface)` to follow a palette.

### Not verified

CI compiles and unit-tests all of this. How the corner families, the wiggle and the recoloured
elements look and move has not been judged on a screen, and there are no rendered captures of them
yet.
