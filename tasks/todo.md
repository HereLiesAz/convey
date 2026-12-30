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
- [ ] Palette, grammar, copy, tests, both galleries

## 5. One real screen, end to end
- [ ] A working screen in the dev app, with an end-to-end test

## 6. Language engine connected to acts
- [ ] The words on an act are checked against what the act does
