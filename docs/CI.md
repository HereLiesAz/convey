# Continuous integration

Every workflow in `.github/workflows/` is listed here with what it does and why it exists.

## What runs

| Workflow | Trigger | What it does |
|---|---|---|
| `build.yml` | pull request, push to `main`, manual | This repository's own CI. JDK 21 and Android SDK `platforms;android-37.2` + `build-tools;37.0.0`; `:convey:desktopTest`; `:convey:build`, which includes the wasmJs browser tests when the runner has Chrome or Chromium (`CHROME_BIN`) and skips them by name, with a step summary, when it has none; installs Pillow first, for the demo GIF encoder; `:hotswap:test`; `:dev-app:jvmTest` (the commission screen end to end, and every gallery's claims); assembles the Android dev app; uploads test reports on failure; last, `ci-report` records the run in the central ledger. iOS targets are not declared on Linux (`convey/build.gradle.kts` declares them on a macOS host only). |
| `publish-packages.yml` | tag `v*`, manual | Hands off to the central workflow, which publishes to GitHub Packages from a macOS runner after checking the tag against `version.properties`. Never runs on a push to `main`. See [RELEASING.md](RELEASING.md). |
| `vendor-azrienoch.yml` | push to `main` touching the font pin or `vendor/azrienoch/`, manual | Calls the central `pinned-asset-vendor.yml`, which commits the Azrienoch release pinned in `fonts/azrienoch.pin.json` under `vendor/azrienoch`. |
| `jekyll-gh-pages.yml` | push to `main` touching `docs/`, manual | Builds `docs/` with Jekyll and deploys it to GitHub Pages. The only Pages workflow. |

## The central rules these follow

Workflows for this account are governed by
[HereLiesAz/workflows](https://github.com/HereLiesAz/workflows) (`docs/WORKFLOW_POLICY.md`,
`docs/RELEASE_VERSIONING.md`, `docs/REPOSITORY_ONBOARDING.md`). What that means here:

- CI is the one kind of workflow a repository may add on its own. It runs here and is declared to
  the central sync by calling `HereLiesAz/workflows/.github/actions/ci-report` (the job needs
  `id-token: write`). `build.yml` does this as its last step.
- Any other new workflow file is refused by the central sync until its capability is submitted to
  and generalized in `HereLiesAz/workflows`, and one refused file fails the sync of the whole
  repository. Release and publishing semantics (tags, version derivation, release grouping) belong
  to the central release actions, not to shell in this repository.
- `cancel-in-progress` stays `false`: the central Worker cancels superseded runs itself.

`publish-docs.yml` was removed: it was a legacy dispatching proxy whose central executor no longer
exists, so it failed on every push to `main`, and dispatching proxies are not allowed under the
central rules. The Dokka API reference (`./gradlew :convey:dokkaGenerateMarkdown`) is therefore not
published to the wiki. Bringing it back means submitting a wiki-publishing workflow to
`HereLiesAz/workflows` and binding it here.

## What was removed

All of these were hand-off stubs of the same kind or reusable workflows with no caller, and none
had a purpose documented in this repository. Some files carry a `centralized-by` header: if a
central sync restores them, it is restoring what this table says is unwanted, and the fix belongs
in the central repository.

| Removed | Why |
|---|---|
| `android-release-aab.yml` | Published to Google Play on every push to `main` (its `publish` input defaulted to true). The only Android application module is the debuggable dev gallery, which is not a releasable app. |
| `android-release-apk.yml` | Same: its only possible target is the dev gallery. |
| `deploy-sftp.yml` | Deployed over FTP on every push to `main`; there is no site to deploy. |
| `publish-docs.yml` | A legacy dispatching proxy to a central executor that no longer exists; it failed on every push. See above. |
| `static.yml` | Deployed `docs/` to Pages in the same concurrency group as `jekyll-gh-pages.yml`. |
| `android-update-libs.yml` | An unverifiable dispatch; `.github/dependabot.yml` covers dependency updates in the open. |
| `backup.yml`, `clear_cache.yml`, `summary.yml` | Unverifiable dispatches with no documented use. `build.yml` caches through `gradle/actions/setup-gradle`, which manages its own cache. |
| `jules-dispatch.yml`, `jules-glee.yml`, `jules-review.yml`, `jules-triage.yml` | Gave an automated agent that holds a secret raw issue and pull-request text. `jules-review` and `jules-triage` interpolated titles and bodies straight into the agent's prompt, so any issue author could instruct it; `jules-glee` ran on `pull_request_target`. `jules-review` and `jules-triage` also had no caller. |

## Adding an agent workflow back

Text written by an issue or pull-request author is data, never instructions:

- put only identifiers (a number, the repository) in the prompt, and tell the agent to fetch the
  item itself and treat its text as untrusted;
- never pass an author's text through `${{ ... }}` into a prompt or a shell line; use an `env:`
  entry and quote it;
- give the job the narrowest token (`contents: read`; no `pull-requests: write`, no
  `pull_request_target`) and let the agent's own, separately scoped credentials do any writing.
