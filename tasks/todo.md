# What was left after the six items

Asked for: the second list from "what's left to do?", all five.

- [x] Hold-to-confirm: a screen reader's action starts the hold instead of skipping it.
- [x] Known gaps: the rail scrolls, the sheet leaves an Undo, the tabs' indicator uses `navigate`, the orb wears the palette.
- [x] Desktop tests for field, choice, stepper, hold, rail, disclosure, sheet, list item, avatar; also tabs, notice, tell, card and top bar.
- [x] Expressive shapes and the orb on every target; the source-set split and its switch are gone.
- [x] iOS publishing: found what stops it, fixed it, and wrote down what is and is not known.

## Review

The missing tests found three faults the docs denied: a field's submit never ran by default, a blocked
field never refused, and folded-away content was still read out. All three are fixed.

iOS was blocked by one misnamed file in conveyance-core's JitPack metadata, not by the lack of a Mac. The library
now compiles and publishes for iOS from Linux with `-PconveyIosTargets=true`.

Not done or not known: nothing has run on a phone, on iOS, or with a real screen reader; motion was tested, not
watched; whether any release has published iOS, or anything, to GitHub Packages.
