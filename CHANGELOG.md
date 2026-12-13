# Changelog

Pre-1.0: a minor release may change public API and says so here; a patch release does not (see
[docs/RELEASING.md](docs/RELEASING.md)). 0.8.8 changes API in a patch release anyway, and says so.

## 0.8.8

### Added

- `ConveyShapeSet.Rectangle`: square corners on controls and surfaces. See
  [docs/SHAPES-AND-WIGGLE.md](docs/SHAPES-AND-WIGGLE.md).
- `ConveySlider`: an occasional idle wiggle along the slider's axis, with turn-taking across
  sliders through `ConveyWiggleRegistry` (one at a time, a quiet gap after each). `wiggle = false`
  turns it off; `wiggleRegistry` takes your own registry.
- `ConveyPalette` and `ConveyStyle.palette`: one colour per `ConveyColor` role, default equal to
  `ConveyColor`. Every foundation element and the press focus ring draw from it, so any of them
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
