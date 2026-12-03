# Assets

## The Azrienoch font

[Azrienoch](https://github.com/HereLiesAz/Azrienoch) is this library's typeface: a multiplex
variable font (`wght`, `wdth`, `SERF`, `GRAD`) under the SIL OFL 1.1. Its design masters (UFO) live
in that repository. They were removed from this one: 229 MB, 99.6% of the tracked files, read by no
build file.

Two compiled builds of it are vendored across the family, and they are not the same file:

| File | Repository | Bytes | Uncompressed sfnt | Tables | MD5 |
|---|---|---|---|---|---|
| `convey/src/commonMain/composeResources/font/azrienoch_vf.ttf` | convey | 2,058,868 | 2,058,868 | 16 | `ffc771ec8d12bead8dd5435c0667b45c` |
| `fonts/Azrienoch-VF.woff2` (and `demo/fonts/`) | convey-web | 334,160 | 1,056,308 | 18 | `8b090b1d76d9ef67550f84ce85bbc9cd` |

Both repositories describe their copy as the font "used unmodified". convey-web's decompresses to
about half the size of convey's `.ttf`, with two more tables, so it is a different build (different
glyph coverage or subsetting is the likely reason; this was measured from the font headers, not by
opening the fonts). Which build is canonical is the owner's decision; until it is made, text set by
the two repositories may not render identically. The OFL text is byte-identical in both.

convey ships only the `.ttf`, and its runtime loads it through `Res.font.azrienoch_vf` in
`ConveyType.kt`. A `.woff2` of a different build used to sit beside it; it was removed (commit
`a6b27984`) because Compose Resources keys a font by file stem, so the pair made
`Res.font.azrienoch_vf` ambiguous and `conveyTypeFontFamily` threw on every target.
`ConveyFontResourceTest` now fails the build if two files in `composeResources/font/` share a stem,
and also checks that the `.ttf` is a real TrueType file rather than a Git LFS pointer.
