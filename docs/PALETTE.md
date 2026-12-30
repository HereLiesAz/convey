# Palette overrides

The reference colours (`ConveyColor`) are the Material 3 baseline dark scheme: purple-grey
surfaces, and a light lavender `InverseSurface`, which is what `ConveySheet` draws on. They are
fixed values. `ConveyPalette` makes every one of them overridable.

## Use

`ConveyStyle.palette` is a `ConveyPalette`: one `Color` per `ConveyColor` role (primary,
secondary, tertiary, error, warning, success and their on-colours and containers; the surface
family; outline; inverse surface; scrim; shadow). The default equals `ConveyColor`, so nothing
changes until you override.

~~~kotlin
val noir = ConveyPalette.Default.copy(
    surfaceContainer = Color(0xFF111111),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    inverseSurface = Color(0xFF0B0B0B),     // the sheet
    inverseOnSurface = Color(0xFFEDEDED),   // the sheet's text and bar
)
ConveySystem(style = ConveyStyle(palette = noir)) { /* ... */ }
~~~

Any element's own `style` parameter takes the same value, so one element can be recoloured alone.

## What uses it

The core elements in `compose.conveyance.foundation` (sheet, field, notice, hold, card, chip, switch,
stepper, slider, tabs, rail, navigation bar, top bar, menu, choice, segmented control, avatar,
badge, disclosure, list item, offer, fab, and the expressive badge, compound badge, tile and offer) and the
archetype elements (pleat, bench, thread, baton, tug, sieve, ledger, seal, receipt and the rest) draw their fills, content and rings from
`style.palette`, and so does the keyboard focus ring of `Modifier.conveyPress`. A component's
own colour parameters (`color`, `selectedColor`, `checkedTrackColor`, ...) default to the palette
role they always meant, and an explicit colour still wins.

The orb reads it too (`orbColors()`: surface, on-surface, on-surface-variant, outline, error; the hero stays
amber unless passed). An orb dropped into an existing Material app takes that app's colours with
`colors = orbMaterialColors()`.

**Not covered.** The fuse, shoal, summons, tether, aperture and understudy take their ink from Material's
`LocalContentColor`, not the palette; the scrub field's and slider's handles take `style.tone`. Three fills are not palette roles and keep fixed defaults, each overridable by its
own parameter: the press ripple and long-press progress (translucent white), and the aperture's blades
(`bladeColor`).

Two things are not palette roles:

- **The tone.** `ConveyStyle.tone` is the accent. `ConveyTone.Mono` is the reference on-surface and
  surface colours, so it does not follow a palette by itself; use
  `ConveyTone.Accent(palette.onSurface, palette.surface)` (or any hue) to make it follow.
- **Computed colours.** `ConveyColor.onColor`, `containerFor` and `contentFor` are functions of
  their inputs and are unchanged; they are available for building a palette.

Because the palette is read from the style, an element's own `style` parameter recolours that
element alone.

## Contrast

Overrides are the caller's responsibility. `ConveyColor.contrastRatio(a, b)` checks a pair
(WCAG AA text is 4.5:1); pair every container with its on-colour.

## Verification

`ConveyPaletteTest` covers the default, the style default and a single-role override;
`ConveyExpressivePaletteDesktopTest` reads the pixels of a recoloured badge, tile and offer. How the
recoloured elements look has not been checked on a screen, and nothing asserts that no element
reads `ConveyColor` directly; that was done by search. The dev apps' `ShapesGallery` draws a card,
field, notice and hold under the default and an overridden palette.
