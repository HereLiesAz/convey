# Making the library do what the Manifesto says

Baseline: see the review section. Each item lands with regression tests and its docs.

## 1. Bugs
- [x] Refusal is visible under reduced motion; `yieldWhile` cannot strand an element in Yielding
- [x] Escorting to a gate nobody registered is reported
- [x] A cancelled `ConveyOffer` can be offered again
- [x] `ConveySeal` works from a keyboard and a screen reader, and is never disabled
- [x] `ConveyHold` cannot confirm an act that stopped being available mid-hold
- [x] `ConveyTug` warns on touch; `ConveySlider` is right in RTL
- [x] `ConveyProse`: no double submit, drags survive value changes
- [x] `ConveySieve`, `ConveyBurnEdge`, `conveyBatonDock`, `ConveyAttentionGrid`, `ConveySubmitButton`, `ConveySystem` sample
- [x] Verify, then fix: MorphControl, Fab, Chip, Notice, Aperture, Delta, Avatar/Field loops, undrawn blocked reasons, SVO

## 2. Motion derived from the act
- [x] One derivation from verb, weight and reversibility; elements that take an `Act` use it

## 3. The jobs check looks at behaviour
- [x] Credit is given for observed evidence; elements with no registration get one; the audit reads real jobs

## 4. Thin elements up to the core's standard
- [x] Palette, grammar, copy, tests, both galleries

## 5. One real screen, end to end
- [x] A working screen in the dev app, with an end-to-end test

## 6. Language engine connected to acts
- [x] The words on an act are checked against what the act does

## Review
Run locally on Linux: `:convey:build` (desktop 1033, Android host 779, wasmJs in Chromium 779), `:hotswap:test` 23,
`:dev-app:jvmTest` 10, `:android-dev-app:assembleDebug`. No failures. Desktop was 955 tests before.

- Building a real screen found what the unit tests had not: a field with no name for a screen reader, a selected
  segment that could not be read, an escort that stopped at the box around a field, and gates the audit called dead ends.
- Holding the galleries to their claims found three elements claiming work while idle.
- The language engine stays in the library and is held against acts by a test tool, so offers do not pull in its data.

Not done or not known: nothing has run on a phone, on iOS, or with a real screen reader; motion was tested, not watched.
The word check reads English imperatives and never judges an `Alter`. `ConveyAvatar` and `ConveyTopBar` have no
semantics test. The orb still follows the Material theme.
