# Palette overrides

The reference colours (`ConveyColor`) are the Material 3 baseline dark scheme: purple-grey
surfaces, and a light lavender `InverseSurface`, which is what `ConveySheet` draws on. They are
fixed values. `ConveyPalette` makes them overridable for the surfaces that draw with it.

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

## Which surfaces use it

| Element | Roles it draws with |
| --- | --- |
| `ConveySheet` | `inverseSurface`, `inverseOnSurface` |
| `ConveyField` | `surfaceContainerHigh`, `onSurface`, `onSurfaceVariant`, `error` (the bar), the in-place message |
| `ConveyNotice` | `surfaceContainerHigh`, `surfaceContainerLow`, `onSurface`, `onSurfaceVariant`, `errorContainer`, `onErrorContainer` |
| `ConveyHold` | `errorContainer`, `onErrorContainer` (destructive), `onSurface` (focus ring, undo), `scrim` (the fill) |
| `ConveyCard` | `surfaceContainer`, `surfaceContainerLow`, `onSurface`, `onSurfaceVariant` |

`ConveyCard`'s `color` parameter now defaults to `Color.Unspecified`, meaning "the palette's
`surfaceContainer`"; an explicit colour still wins. The accent (`ConveyStyle.tone`) is separate
from the palette and still colours selected and primary fills.

Other elements (chips, tabs, rail, switch and so on) still read `ConveyColor` directly and do not
follow the palette yet.

## Contrast

Overrides are the caller's responsibility. `ConveyColor.contrastRatio(a, b)` checks a pair
(WCAG AA text is 4.5:1); pair every container with its on-colour.

## Verification

`ConveyPaletteTest` covers the default, the style default and a single-role override. How the
recoloured surfaces look has not been checked on a screen; the dev apps' `ShapesGallery` draws a
card, field, notice and hold under the default and an overridden palette.
