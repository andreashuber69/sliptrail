# AGENTS.md

SlipTrail (the sliptrail repository) is a personal Android app that scans paper receipts, reads date, time, total and currency on the phone, and exports expenses as PDF. `docs/PLAN.md` holds the plan and the status of the build up to 1.0 and of the phases planned after it. Read it, `docs/NOTES.md` (decisions, facts and procedures learned so far) and this file before any work. `docs/ENVIRONMENT.md` describes the cloud environment the agents need.

## Layout

- `:core`: pure Kotlin/JVM, no Android. Receipt parser, currency detection, money and rate arithmetic, report model. Its tests run in seconds without the Android SDK.
- `:app`: Android (application ID `app.sliptrail`, minSdk 33). Compose UI, Room, PDF rendering (in the isolated process of `PdfRenderService`), backup.
- `:ocr`: the OCR helper app (application ID `app.sliptrail.ocr`). ML Kit text recognition in a service that only apps signed with the same key may bind, without the INTERNET permission.
- `:ocr-api`: the OCR service's AIDL interface, shared by `:app` and `:ocr`.
- `LICENSE`: the GNU GPL v3; the project is free software under GPL-3.0-or-later. `LICENSE-EXCEPTION`: the copyright notice and the GPL section 7 permission to link the proprietary ML Kit libraries of the OCR helper.
- `gradle/libs.versions.toml`: all dependency and plugin versions.
- `scripts/setup-android-sdk.sh`: installs the Android SDK and writes `local.properties`. Run it once in every fresh workspace.
- `maestro/`: the UI flows (`flows/`, run by Maestro against an installed build), the parts of flows that must act between two steps (`parts/`), their invented receipts and PDFs and the demo account's backup (`data/`, drawn from invented text by `generate.py` and `report_data.py`: never a real receipt), and probes that print the screens (`explore/`). `scripts/maestro-device.sh` runs them on an emulator or phone; [`docs/TESTING.md`](docs/TESTING.md) is the test protocol: the steps of a release, the manual tests that no flow can do, the setup of the computer and the phone, the flows and the coverage build.
- `.github/workflows/` ([`docs/WORKFLOWS.md`](docs/WORKFLOWS.md) lists the triggers, inputs and artifacts of each): `test.yml` runs `scripts/check-strings.py`, the unit tests and builds the debug and release APKs on every PR and every push to `main` and `phase-*`; `maestro.yml` builds the coverage build and a release build once each and runs the flows on 8 emulators per build (`--shard`), on every PR that changes more than docs and on such pushes; `upgrade.yml` builds the app of the PR's base and of the PR with one key, installs the first, restores the demo account into it, installs the second over it and checks that the data and a backup of the old build still work (`maestro/upgrade`), on a PR into `main` that changes the app, `:core` or the build, on a PR into another branch that changes the schema or its migrations, and in the release run (old build: the last release), and is skipped by the label `breaking-upgrade` for a PR that drops the data on purpose; `rates.yml` is the one test of the live exchange-rate service (`maestro/rates`: two receipts in CHF against what api.frankfurter.dev answers for those days), never a check of an ordinary PR: it runs once a week, by hand and for a PR that changes it; `compat.yml` runs the flows of the release build on Android 33 and 36 as well, for a PR into `main`, in the release run, once a week and by hand; `release.yml` builds both signed APKs, with the same key, for every pushed `v0.*` tag or when started by hand (by hand only once `compat.yml` and `upgrade.yml` have passed on the commit), from the repo secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
  Agents release with `gh workflow run release.yml --ref main -f tag=vX.Y.Z -f commit=<full SHA>`; the run refuses an existing tag, then builds both APKs and the coverage pair for the phone. From `v1.0.0` on, it leaves a draft release and creates no tag: the owner publishes the draft, which creates the tag at the built commit, and a new run for the same tag replaces its draft. A `v0.*` tag still publishes a pre-release and creates the tag. Agents cannot push tags or create releases through the API.

## Stack and code

- Kotlin, Jetpack Compose with Material 3, Room. Dependencies are wired by hand, no Hilt. JDK 21.
- No WorkManager and no background work: missing exchange rates are fetched only while the app is open, and the rate shows as pending until then (owner, 2026-12-09).
- Money is `Long` minor units plus an ISO currency code; exchange rates are `BigDecimal`.
- `:app` gets its locale from `AppLocale` (the activity's configuration) and passes it on to `:core`; nothing else calls `Locale.getDefault()`, and no formatter relies on the default (phase 11).
- Every text that the user reads is a string or plural resource in `app/src/main/res/values/strings.xml` (a language is a `values-xx` folder with every key of the English file), read with `stringResource`, `pluralStringResource` or, in code without a composable, `UiText`. No sentence is built from pieces and no plural by hand. `scripts/check-strings.py` fails on a literal text or a plural built by hand in `:app` (a text that stays English on purpose, such as the misread report, carries `// stays English`), and `StringsTest` compares every language with English (phase 11).
- Few dependencies; justify each new one in its PR.
- R8 shrinks the release builds of `:app` and `:ocr` without renaming classes (`proguard-rules.pro`). Add a keep rule there only for what breaks, such as a class that a library or native code looks up by name.
  `scripts/check-ocr-apk.sh` runs in CI and before every release: it fails when R8 removed the constructor of an ML Kit component registrar, which broke every scan once and shows only on a phone.
  `scripts/check-apk-api.sh` runs next to it and fails when an APK calls `removeLast()`, `reversed()` or another list method that JDK 21 added: Kotlin on JDK 21 binds them to the JDK's, which Android has only from 15, and the call crashes the app on Android 13 and 14. Use `removeAt(lastIndex)`, or `asReversed()`.
- Code and config stay short; no settings that only restate a default.

## Parser and data

- Every misread becomes a text-only fixture plus a targeted fix. The parser has no chain-specific rules: nothing keyed to one shop's layout, slip number or barcode (owner, 2026-12-11).
- Since v1.0.0 (published 2026-12-13) a database schema change needs a Room migration, a test of it and a restore that still reads older backups (how: "Database and backup" in `docs/NOTES.md`); commit the new schema JSON. The one exception is schema 4 of phase 6, which drops the data of v1.0.x and refuses its backups (owner, 2026-12-16); the rule applies again from the next change.

## Git and PRs

- Since 1.0, work goes as small PRs from a work branch straight into `main`, without rows in `docs/PLAN.md`; PRs that depend on each other are stacked. The owner merges into `main`.
- A larger batch of work may get a `phase-N` branch again if the owner starts one: `main` <- `phase-N` <- `wp/<id>-<slug>`. Work packages open PRs into `phase-N`; the owner merges `phase-N` into `main` after the phase's gate.
- Nobody pushes to `main`. Never force-push `main` or any other shared branch. The one exception: a `phase-N` branch may be force-pushed, with `--force-with-lease`, to rebase it onto `main` with `git rebase --rebase-merges` before its release draft is built, when no PR into it is open. If possible, nothing else goes into `main` while a phase is open.
- Never merge a base branch into a PR branch. Right before its merge, a PR branch must start at the tip of its base, so that no lines cross in the history; if it does not, rebase it (`git rebase --onto` for a stacked PR) and push it with `--force-with-lease`. Once the release draft of a branch is being tested on the phone, the branch is not rebased any more; if its base has moved on by then, rebase it and build a new draft.
- Only one thread writes code at a time: the next piece of work is stacked on the PR before it and does not wait for its CI. Research, reviews and other work without code changes can run in parallel (owner, 2026-12-26).
- Commits are as small as possible, with Conventional Commits prefixes: `feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `build:`, `ci:`, `chore:`.
- Formatting, comments, docs and behavior-neutral refactors go in commits of their own, separate from functional changes.
- PRs are merged with a merge commit only, into `main` and into `phase-N` branches alike, never by rebase or squash: the small commits keep their hashes and every PR stays visible in the history as a loop of its own (owner, 2026-12-26). The ruleset of `main` allows only that method and requires the branch to be up to date.
- PR descriptions are a short summary; nothing the diff already shows.
- A PR into `main` closes the issue it fixes with `Closes #N`. A PR into `phase-N` names it as `Refs #N` instead, because closing keywords only act on a merge into `main`; the `phase-N` -> `main` PR lists `Closes #N` for every issue the phase fixed.
- Open the `phase-N` -> `main` PR only after every package of the phase is merged: GitHub treats a PR into `phase-N` as stacked on the open phase PR, and merging it then fails.
- A PR into `phase-N` may be merged once CI is green and any required review is done, under the owner's standing OK (2026-12-09). Never merge into `main`.
- In a phase, a work PR checks off its own line in the status list of `docs/PLAN.md`; the first docs PR of the next phase checks off the previous gate.
- Agents cannot delete remote branches; the owner removes merged `wp/*` branches.

## Reviews and gates

- A PR that changes the receipt parser, the OCR service (its AIDL interface, its permission and the manifest lines that bind it) or the database schema is reviewed by an Opus thread before it is merged: fix the must-fix findings, then a delta check.
- A phase ends at a gate. The `phase-N` -> `main` PR carries the gate's test steps as a comment, and the owner reports the result there. What the owner skips or defers is written beside the gate in `docs/PLAN.md`.

## Test builds and releases

- A test build is the pair of signed APKs of a release (see Layout), never the debug APKs of CI, which carry another key and cannot update an installed release. Both are installed, in either order. The draft also holds the coverage pair (`-coverage.apk` and `-debug.apk`), the build for the manual tests on a phone, which add their coverage to CI's.
- The steps of a release, from the run to the published draft, are Part 1 of [`docs/TESTING.md`](docs/TESTING.md).
- Start a release only after everything meant for it is merged: agents cannot delete a tag or a release, and a tag name cannot be reused. A merge commit keeps the commits of a branch, so the commit that was built and tested should be in the history of `main` after the merge; step 13 of Part 1 of `docs/TESTING.md` checks it before the draft is published, which tags it there.

## Privacy

- The only network request is the exchange-rate lookup (a date and currency codes). No analytics, crash reporting or other SDKs.
- ML Kit runs only in the OCR helper app, which has no INTERNET permission.
- The repository is public: anything committed, or written in an issue, a PR or a comment, is public. No receipt photos, unmasked receipt text, personal details or secrets, in any of them. Test fixtures hold text only, with names and long digit runs masked.

## Commands

- `./gradlew :core:test` for parser work.
- `./gradlew test assembleDebug` before every PR. Paste only the summary lines into the PR or thread, not the build log.
- The flows need an emulator or a phone, which agent containers do not have (no KVM): the `maestro` check of a PR is their run. Read a finished job's log with `gh api repos/andreashuber69/sliptrail/actions/jobs/<id>/logs`; a failed flow's log ends with the screen it left.

## Ask the owner first

- Changing the application ID.
- A new permission.
- A dependency that is not open source, including GitHub Actions components.
- A different exchange-rate source.

## Finishing a thread

End with the PR link, a summary of at most ten lines, the test result and open questions.
