# Convey

A Compose Multiplatform design system built on the
[Conveyance Manifesto](https://github.com/HereLiesAz/Conveyance). Source and README:
[HereLiesAz/convey](https://github.com/HereLiesAz/convey).

## Start here

- [Getting started](GETTING-STARTED.md): a working screen in about ten minutes.
- [Releasing and versions](RELEASING.md): where the version comes from, how a release is cut,
  what ships in the artifacts and under which licences, and the compatibility statement.
- [Continuous integration](CI.md): which workflows exist, what each one does, and which ones were
  removed and why.
- [Corner families and the slider wiggle](SHAPES-AND-WIGGLE.md): `ConveyShapeSet`, its presets,
  which components follow it, and how sliders take turns wiggling.
- [Menu icons, rail and nesting](MENU.md): `ConveyMenu`'s item and trigger icons, the icon rail,
  and per-item expand or drill nesting.
- [Palette overrides](PALETTE.md): `ConveyPalette`, recolouring the elements and the orb, and the few fills that stay fixed.
- [Masked entry](MASKED-FIELD.md): `ConveyField(masked = true)`, the last-character reveal, the
  show/hide control and the secret-entry hygiene.
- [Changelog](../CHANGELOG.md): what each release changed, including source-incompatible changes.
- [Assets](ASSETS.md): the Azrienoch font builds vendored here and in convey-web.

## The family

- [Conveyance](https://github.com/HereLiesAz/Conveyance): the Manifesto and its reference SDK.
- [convey-web](https://github.com/HereLiesAz/convey-web): the web-native counterpart, written as
  custom elements. It ports this library's vocabulary; the two are versioned independently.

## Status

Pre-1.0. The compatibility statement is in [Releasing and versions](RELEASING.md); which tags of
the three repositories pair with which is in the canon's
[`docs/COMPATIBILITY.md`](https://github.com/HereLiesAz/Conveyance/blob/main/docs/COMPATIBILITY.md).
Accessibility is only partly delivered (semantics are tested headless, on desktop only, never with a
real screen reader): per-component status is in
[LIBRARY.md](../convey/src/commonMain/kotlin/compose/conveyance/LIBRARY.md), which is the
authority; this page does not repeat it.
