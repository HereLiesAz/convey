# Third-party data notices

`internal/ConveyVerbData.kt` (generated; see `kinetic-text-verb-classification.md`'s
**Generation pipeline** section) embeds data derived from two external lexical resources.
`internal/ConveyNounData.kt` (generated; see the "Implementation status" section of
`Procedural Animation of Subject-Verb-Object Typography.md`) embeds data derived from the same
WordNet distribution's noun files (`index.noun`, `data.noun`, `noun.exc`) — the license below
covers it as well; no separate license text is needed since it is the same license, same source
distribution, same terms.

## Princeton WordNet 3.0

`ConveyVerbData.kt` embeds WordNet's verb lemma index, synset domains, and synset glosses
(definition text) in full, as permitted by WordNet's license; `ConveyNounData.kt` embeds the
equivalent noun lemma index, synset domains, and synset glosses in full, under the same license,
reproduced here per that license's own requirement that this notice "appear on ALL copies of the
software, database and documentation, including modifications":

> This software and database is being provided to you, the LICENSEE, by Princeton University
> under the following license. By obtaining, using and/or copying this software and database,
> you agree that you have read, understood, and will comply with these terms and conditions.:
>
> Permission to use, copy, modify and distribute this software and database and its
> documentation for any purpose and without fee or royalty is hereby granted, provided that you
> agree to comply with the following copyright notice and statements, including the disclaimer,
> and that the same appear on ALL copies of the software, database and documentation, including
> modifications that you make for internal use or for distribution.
>
> WordNet 3.0 Copyright 2006 by Princeton University. All rights reserved.
>
> THIS SOFTWARE AND DATABASE IS PROVIDED "AS IS" AND PRINCETON UNIVERSITY MAKES NO
> REPRESENTATIONS OR WARRANTIES, EXPRESS OR IMPLIED. BY WAY OF EXAMPLE, BUT NOT LIMITATION,
> PRINCETON UNIVERSITY MAKES NO REPRESENTATIONS OR WARRANTIES OF MERCHANTABILITY OR FITNESS FOR
> ANY PARTICULAR PURPOSE OR THAT THE USE OF THE LICENSED SOFTWARE, DATABASE OR DOCUMENTATION
> WILL NOT INFRINGE ANY THIRD PARTY PATENTS, COPYRIGHTS, TRADEMARKS OR OTHER RIGHTS.
>
> The name of Princeton University or Princeton may not be used in advertising or publicity
> pertaining to distribution of the software and/or database. Title to copyright in this
> software, database and any associated documentation shall at all times remain with Princeton
> University and LICENSEE agrees to preserve same.

Source: `https://wordnetcode.princeton.edu/3.0/WordNet-3.0.tar.gz`, via the NLTK data mirror at
`https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/wordnet.zip`.

## VerbNet 3.3

`ConveyVerbData.kt` does **not** embed VerbNet's XML text, examples, or documentation — only a
computed byproduct (a WordNet synset offset → `ConveyVerbClass` code table, produced by analyzing
each class's member sense-keys and `SEMANTICS`/`PRED` predicates at generation time; see the
pipeline description in `kinetic-text-verb-classification.md`). VerbNet itself is used only as a
build-time input, per its listed distribution terms ("Distributed with permission of the author",
Karin Kipper-Schuler).

Source: `https://verbs.colorado.edu/verbnet/`, via the NLTK data mirror at
`https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/verbnet3.zip`.

## Material 3 Expressive shape geometry

`tokens/ConveyExpressiveShape.kt`'s 35 named polygon builders (`circle`, `pill`, `cookie9Sided`,
`heart`, ...) are a direct port of Google's own
[`MaterialShapes.kt`](https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MaterialShapes.kt)
from the `androidx.compose.material3` source tree (AOSP), including its exact numeric vertex/
rounding parameters — not approximated or reconstructed from visual reference. Licensed under the
Apache License, Version 2.0:

> Copyright 2024 The Android Open Source Project
>
> Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file
> except in compliance with the License. You may obtain a copy of the License at
>
>     http://www.apache.org/licenses/LICENSE-2.0
>
> Unless required by applicable law or agreed to in writing, software distributed under the
> License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND,
> either express or implied. See the License for the specific language governing permissions and
> limitations under the License.

Ported directly against `androidx.graphics:graphics-shapes` (also Apache 2.0) rather than through
the `androidx.compose.material3` artifact itself — see `ConveyExpressiveShape.kt`'s own doc
comment and `AGENTS.md` for why.

## Azrienoch (typeface)

`src/commonMain/composeResources/font/azrienoch_vf.ttf` is the compiled variable font from
[HereLiesAz/Azrienoch](https://github.com/HereLiesAz/Azrienoch) — this library's official
typeface (`tokens/ConveyType.kt`), used unmodified. Azrienoch is a Modified Version of
[Roboto Flex](https://github.com/googlefonts/roboto-flex) and is licensed under the
[SIL Open Font License, Version 1.1](https://scripts.sil.org/OFL) — reproduced verbatim in
`docs/Azrienoch-OFL.txt`, which travels with the font file wherever it's redistributed.
Roboto Flex's own license and authors are named inside that same OFL notice, per Azrienoch's
own `README.md`.

## Material icon path data

`orb/Orb.kt` draws the orb's send button from the 24-unit path of Google's Material `send` icon,
copied so the library needs no icon set. Material icons are licensed under the
[Apache License, Version 2.0](http://www.apache.org/licenses/LICENSE-2.0).

## Linked dependencies

Not copied into this repository; resolved by the consumer's build. Versions are in
`gradle/libs.versions.toml`. All are Apache License 2.0.

- Compose Multiplatform (runtime, foundation, animation, UI, resources) and its material3
- `org.jetbrains.kotlinx:kotlinx-coroutines-core` (and `-android`)
- `androidx.collection:collection`
- `androidx.graphics:graphics-shapes`
- `androidx.navigationevent:navigationevent-compose`
- [`conveyance-core`](https://github.com/HereLiesAz/Conveyance), from JitPack; part of the public API
