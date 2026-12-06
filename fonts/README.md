# fonts

Azrienoch's design masters (the UFO sources) live in
[HereLiesAz/Azrienoch](https://github.com/HereLiesAz/Azrienoch), not here. They were 229 MB, 99.6%
of this repository's tracked files, and no build file read them.

What this library ships is the compiled variable font, at
`convey/src/commonMain/composeResources/font/azrienoch_vf.ttf`. Its licence (SIL OFL 1.1) is
`convey/docs/Azrienoch-OFL.txt`; the build packages it into the published artifacts. See
[docs/ASSETS.md](../docs/ASSETS.md) for which compiled builds exist across the three repositories
and how they differ.

The font is the release pinned in `azrienoch.pin.json` here (tag, size and SHA-256 per asset);
`scripts/vendor-azrienoch.mjs` fetches and verifies it into `vendor/azrienoch`. See
[docs/ASSETS.md](../docs/ASSETS.md).
