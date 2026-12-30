# Changelog

Pre-1.0: a minor release may change public API and says so here; a patch release does not (see
[docs/RELEASING.md](docs/RELEASING.md)). 0.8.8 changes API in a patch release anyway, and says so.

## Unreleased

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
