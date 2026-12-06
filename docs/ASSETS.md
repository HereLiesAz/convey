# Assets

## The Azrienoch font

[Azrienoch](https://github.com/HereLiesAz/Azrienoch) is this library's typeface: a multiplex
variable font (`wght`, `wdth`, `SERF`, `GRAD`) under the SIL OFL 1.1. Its design masters (UFO) live
in that repository. They were removed from this one: 229 MB, 99.6% of the tracked files, read by no
build file.

Both repositories vendor the same build, Azrienoch 1.2 or later (916 glyphs, 162 named instances,
`wght` 100-900, `wdth` 0-100, `SERF` 0-100, `GRAD` -50-50, GSUB `tnum`/`pnum`), the `.ttf` as the
Compose resource and a `.woff2` wrapping the same tables for the web:

| File | Repository | Bytes | Uncompressed sfnt | MD5 |
|---|---|---|---|---|
| `convey/src/commonMain/composeResources/font/azrienoch_vf.ttf` | convey | 2,067,008 | 2,067,008 | `d1f824efd3fcbb58cb0b2068f082db55` |
| `fonts/Azrienoch-VF.woff2` (and `demo/fonts/`) | convey-web | 595,624 | 2,067,008 | `d7e86efcd9ed4fab7c693b442c7c8a8e` |

convey-web used to carry a v0.1.0 build (418 glyphs, `wght` 180-900, `wdth` 75-100), which is why the
two copies differed; both are now the Azrienoch repository's `fonts/variable/` output. The sans/serif
choice is the `SERF` axis in that one file. The OFL text is byte-identical in both.

convey ships only the `.ttf`, and its runtime loads it through `Res.font.azrienoch_vf` in
`ConveyType.kt`. A `.woff2` of a different build used to sit beside it; it was removed (commit
`a6b27984`) because Compose Resources keys a font by file stem, so the pair made
`Res.font.azrienoch_vf` ambiguous and `conveyTypeFontFamily` threw on every target.
`ConveyFontResourceTest` now fails the build if two files in `composeResources/font/` share a stem,
and also checks that the `.ttf` is a real TrueType file rather than a Git LFS pointer.
