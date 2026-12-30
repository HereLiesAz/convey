# Releasing and versions

## One source of the version

`version.properties` at the repository root is the only place the artifact version is written.
`convey/build.gradle.kts` reads `versionMajor.versionMinor.versionPatch` from it. `versionBuild`
counts compilations and is not part of the artifact version.

| Build | Version |
|---|---|
| Any local or CI build | the file's version with `-SNAPSHOT`, for example `0.6.0-SNAPSHOT` |
| JitPack | `-PconveyVersion=$VERSION`, the tag or commit JitPack is building (see `jitpack.yml`) |
| `publish-packages.yml` | `-PconveyVersion=<tag without the leading v>`, after the workflow checks the tag equals the file's version |

`-PconveyVersion=<value>` is the single override. Nothing else writes a version. To release:

~~~
# 1. set versionMajor/Minor/Patch in version.properties and merge it
# 2. tag the merge commit with the same numbers
git tag v0.1.0 && git push origin v0.1.0
~~~

The tags so far have no `v` (`0.9.0`, `0.8.16`), so they do not match `publish-packages.yml`'s `v*`
trigger; for such a tag, run that workflow manually.

A tag that disagrees with the file stops the publish before anything is uploaded.

## Compatibility statement

Convey is pre-1.0 (`0.x`). Until 1.0, a minor release may change public API and visible behavior,
and says so in its release notes; a patch release does not. Deprecated API stays for at least one
minor release with a `@Deprecated` replacement.

The three repositories are versioned independently. `convey-web` ports this library's vocabulary
(motion tokens, the 22-case verb classification, the registry shapes) and states where the ports
differ; `AGENTS.md` here and there carry the parity notes. Which tags pair with which, and how the
vocabularies line up where the names differ, is recorded (as dated observations, not a promise) in
the canon's [`docs/COMPATIBILITY.md`](https://github.com/HereLiesAz/Conveyance/blob/main/docs/COMPATIBILITY.md).
Pin each repository by tag when you depend on more than one.

## Coordinates, and why the package stays `compose.conveyance`

The Maven group and the Kotlin package are both `compose.conveyance`. That sits under
JetBrains' `compose.*` namespace, which this project does not own, and the canon SDK uses
`com.hereliesaz.conveyance` instead. It is left as it is on purpose: renaming a published package
breaks every consumer's imports, and nothing is gained for a pre-1.0 library with no Maven Central
coordinates yet. The risk is real and accepted: a future Compose artifact or package named
`compose.conveyance` could collide, and Maven Central issues groups only for namespaces the
publisher can prove it owns, which `compose.conveyance` is not.
The rename, if it comes, belongs in a minor release with a deprecation period and its own
migration note, not in a patch.

The root artifact is `compose.conveyance:convey`; each target publishes `convey-<target>`
(`convey-desktop`, `convey-android`, `convey-wasm-js`, `convey-iosarm64`,
`convey-iossimulatorarm64`). The iOS targets are declared on a macOS host, or anywhere with
`-PconveyIosTargets=true`; a Linux publish without that flag, JitPack's included, leaves them out.

## The conveyance-core dependency

Convey depends on one artifact of the canon repository: `conveyance-core` (package
`com.hereliesaz.conveyance`), the `Act` model that `ConveyOffer(act = ...)`,
`ConveyReversal(act = ...)` and `ConveyAct.kt` use. It is an `api` dependency of `commonMain`, so
it appears in this library's published metadata and a consumer compiles against its types.

| | |
|---|---|
| Coordinate | `com.github.HereLiesAz.Conveyance:conveyance-core` (JitPack's spelling for a module of a multi-module repository) |
| Version | `conveyanceCore` in `gradle/libs.versions.toml`, the one place it is written |
| Pinned to | `0.7.0`, released by HereLiesAz/workflows (`0.5.4` was the first tag carrying the Act API; `0.5.6` adds `Act.crossesNetwork`, which `ConveyTether` reads). Moving to a later release is that line and nothing else |
| Repository | `maven("https://jitpack.io")` in `settings.gradle.kts`, filtered to groups matching `com\.github\.HereLiesAz.*` so nothing else is looked up there |

This library and core 0.7.0 are both built by Kotlin 2.5.0, which matters for the klib targets (wasmJs, iOS): a klib
compiled by a newer Kotlin than the consumer's does not link. Keep the two Kotlin pins equal, or
this one newer, when moving either.

Consumers need JitPack too. A build that resolves Convey (from JitPack or GitHub Packages) has to
be able to resolve `conveyance-core` from JitPack, so it declares `maven("https://jitpack.io")`
as well.

**iOS.** Core 0.7.0's JitPack build carries both iOS klibs (Kotlin 2.5 compiles them on Linux). What
stops a build is one file name: JitPack drops the classifier when it rewrites Gradle module metadata, so
core's iOS metadata jar, served as `conveyance-core-iosarm64-0.7.0-metadata.jar`, is listed as
`conveyance-core-iosarm64-0.7.0.jar`, which is a 404. Every build that declares an iOS target needs that
file, on macOS as much as on Linux, and failed on it. A component metadata rule at the end of
`convey/build.gradle.kts` puts the name right. A consumer whose own shared code declares iOS targets and
resolves core from JitPack will meet the same 404 and needs the same rule.

Checked on Linux on 2026-12-30:

~~~
./gradlew :convey:publishToMavenLocal -PconveyIosTargets=true
~~~

It failed on that file without the rule, and with it wrote every target, both iOS klibs included. Not
checked: an iOS app that uses them, iOS tests, or a run on macOS.

**What has been published is not known from here.** `.github/workflows/publish-packages.yml` only hands off
to HereLiesAz/workflows. A green run of it says the request was sent, not that anything was published,
and the outcome recorded for it is `unknown` (2026-12-30). Before the rule above, a central
run that declared iOS would have failed; look at the central run, or at the package page, before telling anyone
iOS is available.

## What ships, and the licences that go with it

| Content | Licence | Where the text travels |
|---|---|---|
| This library's source, including the port of Material 3 Expressive's shape geometry | Apache 2.0 | `LICENSE`; POM `licenses` |
| WordNet-derived verb and noun lexicon data (`internal/ConveyVerbData.kt`, `ConveyNounData.kt`) | Princeton WordNet 3.0 licence, whose notice must appear on all copies | `docs/THIRD_PARTY_NOTICES.md`; POM `licenses` |
| VerbNet 3.3 | Not redistributed: only a computed byproduct of it is embedded, as `THIRD_PARTY_NOTICES.md` explains | `docs/THIRD_PARTY_NOTICES.md` |
| The Azrienoch typeface (a Modified Version of Roboto Flex) | SIL OFL 1.1 | `docs/Azrienoch-OFL.txt`; POM `licenses` |
| `conveyance-core` | Apache 2.0, the same owner | Not bundled: a separate artifact with its own POM, resolved as a dependency |

The build's `prepareLicenseResources` task copies `LICENSE`, `THIRD_PARTY_NOTICES.md` and
`Azrienoch-OFL.txt` into two places:

- the Java resources of `commonMain`, so the desktop jar and the Android library carry them under
  `META-INF/licenses/compose.conveyance/`;
- an extra Compose Resources root, so every target that bundles the font, wasmJs and iOS included,
  bundles the texts at `files/licenses/` next to it.

Kotlin/Native and wasmJs klibs have no slot for plain Java resources, so on those targets the
Compose Resources copy and the POM entries are what carry the licences. The POM lists three
`<license>` entries. Maven reads several entries as alternatives; here each covers a different part
of the artifact, and each entry's `comments` field says which.
