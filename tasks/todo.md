# Orb icon, morph, opacity; known shortcomings

## Orb
- [x] `icon` in the middle: any `OrbIcon` (vector or drawn).
- [x] `fillOpacity` for the orb's own fill (rim, icon and buttons stay solid).
- [x] `Modifier.orbBackdrop`: content names the icon the orb takes while over it.
- [x] Liquid morph between any two icons (silhouette distance fields, area-preserving).
- [x] Orb gaps: move it without a drag, Escape closes it, typography from the Convey style, state survives recreation.

## Elsewhere
- [x] Palette: elements still reading `ConveyColor` directly read the style's palette.
- [x] Dog-ear: second finger refused during a tear; folds tab beside their rows.
- [x] Understudy performs when scrolled into view.
- [x] Sheet: platform back; content beneath hidden from assistive technology.

## Verify
- [x] Tests for each, full build, docs, CHANGELOG, draft PR.

Note: "behind it" is what the app declares. Compose cannot read the pixels under an overlay portably.

## Review

Full build green: desktop 1088, Android host 789, wasmJs 789, hotswap 23, dev-app 10; iOS arm64 compiles.

The morph was first tested on two parallel bars and failed twice: a flat blend had nowhere to be cut, and the
ink teleported. Centroids now travel and a nudge breaks ties.

Not done: palimpsest inputs and more than two versions (features, not fixes); Summons' `/` shortcut and content
search; Tether's network detection (no portable signal). Nothing has run on a device or with a screen reader.

## Documentation pass (after #97)

Every hand-written doc audited against the source. Text and comments only; no code changed.
