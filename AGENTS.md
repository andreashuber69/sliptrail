# AGENTS.md

SlipTrail (the receipt-ledger repository) is a personal Android app that scans paper receipts, reads date, time, total and currency on the phone, and exports expenses as PDF. The plan is `docs/PLAN.md`, which also holds the status checklist and is the source of truth. Read it and this file before any work.

## Layout

- `:core`: pure Kotlin/JVM, no Android. Receipt parser, currency detection, money and rate arithmetic, report model. Its tests run in seconds without the Android SDK.
- `:app`: Android (application ID `app.sliptrail`, minSdk 33). Compose UI, Room, WorkManager, PDF rendering, backup.
- `:ocr`: the OCR helper app (application ID `app.sliptrail.ocr`). ML Kit text recognition in a service that only apps signed with the same key may bind, without the INTERNET permission.
- `:ocr-api`: the OCR service's AIDL interface, shared by `:app` and `:ocr`.
- `gradle/libs.versions.toml`: all dependency and plugin versions.
- `scripts/setup-android-sdk.sh`: installs the Android SDK and writes `local.properties`. Run it once in every fresh workspace.
- `.github/workflows/`: `test.yml` runs the unit tests and builds the debug and release APKs on every PR; `release.yml` builds both signed APKs, with the same key, for every pushed `v0.*` tag or when started by hand, from the repo secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
  Agents release with `gh workflow run release.yml --ref phase-N -f tag=v0.N.M -f commit=<full SHA>`; the run refuses an existing tag, then builds, creates the tag and publishes. From `v1.0.0` on, the run leaves a draft release instead and creates no tag: the owner publishes the draft, which creates the tag at the built commit, and a new run for the same tag replaces its draft. `v0.*` stay pre-releases. Agents cannot push tags or create releases through the API.

## Stack and code

- Kotlin, Jetpack Compose with Material 3, Room, WorkManager. Dependencies are wired by hand, no Hilt. JDK 21.
- Money is `Long` minor units plus an ISO currency code; exchange rates are `BigDecimal`.
- Few dependencies; justify each new one in its PR.
- R8 shrinks the release builds of `:app` and `:ocr` without renaming classes (`proguard-rules.pro`). Add a keep rule there only for what breaks, such as a class that a library or native code looks up by name.
- Code and config stay short; no settings that only restate a default.

## Git and PRs

- Branches: `main` <- `phase-N` <- `wp/<id>-<slug>`. Work packages open PRs into `phase-N`; the owner merges `phase-N` into `main` after the phase's gate.
- Nobody pushes to `main` or force-pushes a shared branch.
- Commits are as small as possible, with Conventional Commits prefixes: `feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `build:`, `ci:`, `chore:`.
- Formatting, comments, docs and behaviour-neutral refactors go in commits of their own, separate from functional changes.
- Merge with rebase or merge commits, never squash, so the small commits survive.
- PR descriptions are a short summary; nothing the diff already shows.
- A PR into `phase-N` names the issue it fixes as `Refs #N`, because closing keywords only act on a merge into `main`. The `phase-N` -> `main` PR lists `Closes #N` for every issue the phase fixed.

## Privacy

- The only network request is the exchange-rate lookup (a date and currency codes). No analytics, crash reporting or other SDKs.
- ML Kit runs only in the OCR helper app, which has no INTERNET permission.
- Never commit real receipt photos. Test fixtures hold text only, with names and long digit runs masked.

## Commands

- `./gradlew :core:test` for parser work.
- `./gradlew test assembleDebug` before every PR. Paste only the summary lines into the PR or thread, not the build log.

## Ask the owner first

- Changing the application ID.
- A new permission.
- A dependency that is not open source, including GitHub Actions components.
- A different exchange-rate source.

## Finishing a thread

End with the PR link, a summary of at most ten lines, the test result and open questions.
