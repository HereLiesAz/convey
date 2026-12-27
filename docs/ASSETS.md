# Assets

## The Azrienoch font

[Azrienoch](https://github.com/HereLiesAz/Azrienoch) is this library's typeface: a multiplex
variable font (`wght`, `wdth`, `SERF`, `GRAD`) under the SIL OFL 1.1. Its design masters (UFO) live
in that repository. They were removed from this one: 229 MB, 99.6% of the tracked files, read by no
build file.

convey vendors Azrienoch v1.3.1; convey-web still vendors v1.3.0 (162 named instances,
`wght` 100-900, `wdth` 0-100, `SERF` 0-100, `GRAD` -50-50, GSUB `tnum`/`pnum`), the `.ttf` as the
Compose resource and a `.woff2` wrapping the same tables for the web:

| File | Repository | Bytes | Uncompressed sfnt | Digest |
|---|---|---|---|---|
| `convey/src/commonMain/composeResources/font/azrienoch_vf.ttf` | convey | 2,067,060 | 2,067,060 | SHA-256 `5d670900b72537add3a63f96590fb4b311b3748041533d56f5247cdafc1e9eca` |
| `fonts/Azrienoch-VF.woff2` (and `demo/fonts/`) | convey-web | 594,952 | 2,067,060 | SHA-256 `f71f5ced01e78b5f62e3b83427a60ac544dd7d89800ab03f23752db8137268c7` |

The release is pinned, not copied: each repository's `fonts/azrienoch.pin.json` names the tag and the
size and SHA-256 of each asset (built and published by the central registry from
HereLiesAz/azrienoch), `scripts/vendor-azrienoch.mjs` downloads and checks it into `vendor/azrienoch`
and `.github/workflows/vendor-azrienoch.yml` (HereLiesAz/workflows' reviewed caller) runs that once
when `vendor/azrienoch/manifest.json` is absent. `ConveyFontPinTest` (convey) and
`test/azrienoch-pin.test.ts` (convey-web) fail unless the shipped font hashes to the pin. To move to a
newer release: change the pin, delete `vendor/azrienoch`, run the script and copy the file over the
shipped one. In convey, `.gitattributes` keeps `vendor/azrienoch/*` out of Git LFS so the committed
bytes are the pinned ones.

convey-web used to carry a v0.1.0 build (418 glyphs, `wght` 180-900, `wdth` 75-100), which is why the
two copies differed; both are now the Azrienoch repository's `fonts/variable/` output. The sans/serif
choice is the `SERF` axis in that one file. The OFL text is byte-identical in both.

convey ships only the `.ttf`, and its runtime loads it through `Res.font.azrienoch_vf` in
`ConveyType.kt`. A `.woff2` of a different build used to sit beside it; it was removed (commit
`a6b27984`) because Compose Resources keys a font by file stem, so the pair made
`Res.font.azrienoch_vf` ambiguous and `conveyTypeFontFamily` threw on every target.
`ConveyFontResourceTest` now fails the build if two files in `composeResources/font/` share a stem,
and also checks that the `.ttf` is a real TrueType file rather than a Git LFS pointer.
