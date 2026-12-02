# Assets

## The Azrienoch font

[Azrienoch](https://github.com/HereLiesAz/Azrienoch) is this library's typeface: a multiplex
variable font (`wght`, `wdth`, `SERF`, `GRAD`) under the SIL OFL 1.1. Its design masters (UFO) live
in that repository. They were removed from this one: 229 MB, 99.6% of the tracked files, read by no
build file.

Three compiled builds of it are vendored across the family, and they are not the same file:

| File | Repository | Bytes | Uncompressed sfnt | Tables | MD5 |
|---|---|---|---|---|---|
| `convey/src/commonMain/composeResources/font/azrienoch_vf.ttf` | convey | 2,058,868 | 2,058,868 | 16 | `ffc771ec8d12bead8dd5435c0667b45c` |
| `convey/src/commonMain/composeResources/font/azrienoch_vf.woff2` | convey | 594,044 | 2,059,788 | 16 | `782f72c6e181fab44618c360a4513438` |
| `fonts/Azrienoch-VF.woff2` (and `demo/fonts/`) | convey-web | 334,160 | 1,056,308 | 18 | `8b090b1d76d9ef67550f84ce85bbc9cd` |

Both repositories describe their copy as the font "used unmodified". convey's `.ttf` and `.woff2`
have the same 16 tables but sfnt sizes 920 bytes apart, so they are not the same build either.
convey-web's decompresses to about half the size, with two more tables, so it is a different build
(different glyph coverage or subsetting is the likely reason; all of this was measured from the
font headers, not by opening the fonts). Which build is canonical is the owner's decision; until it
is made, text set by the two repositories may not render identically. The OFL text is
byte-identical in both.

convey's runtime loads only the `.ttf`, through `Res.font.azrienoch_vf` in `ConveyType.kt`. The
`.woff2` beside it is read only by `ConveyFontResourceTest`, and it ships inside every artifact.
