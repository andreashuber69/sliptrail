# Cloud environment

What the agents' cloud sessions (Claude Code in a claude.ai project) need to build, test and release SlipTrail, and how to set up a new project for it. The rules are in [`AGENTS.md`](../AGENTS.md), the background in [`NOTES.md`](NOTES.md).

## Network

The project's cloud environment uses the network level **Limited**, with **Allow package managers** checked and three **Allowed domains** added:

- `dl.google.com`: the Android SDK that `scripts/setup-android-sdk.sh` installs, and Google's Maven repository.
- `private-user-images.githubusercontent.com`: screenshots attached to issues (see "GitHub for agents" in NOTES.md).
- `play.google.com`: where the Android command-line tools send their usage data while `scripts/setup-android-sdk.sh` runs. Without it the setup still finishes, but the proxy logs a refusal.

MCP servers are allowed (the default). The environment has no environment variables, no network secrets and no setup script.

Hosts the work uses, all reachable with those settings:

| Host | Used for |
| --- | --- |
| `github.com`, `api.github.com`, `codeload.github.com` | clone, push, `gh api` |
| `raw.githubusercontent.com` | single files of public repositories (license texts, CLDR data) |
| `objects.githubusercontent.com`, `release-assets.githubusercontent.com` | GitHub release downloads, such as the kotlinc zip and the Gradle distribution |
| `services.gradle.org`, `plugins.gradle.org` | Gradle wrapper and plugins |
| `dl.google.com`, `maven.google.com` | Android SDK, AndroidX, ML Kit |
| `play.google.com` | usage data of the Android command-line tools during the SDK setup |
| `repo1.maven.org`, `repo.maven.apache.org` | Maven Central, which often answers HTTP 429 (workarounds in NOTES.md) |
| `maven-central.storage-download.googleapis.com` | Google's mirror of Maven Central |
| `pypi.org`, `files.pythonhosted.org`, `registry.npmjs.org`, `*.ubuntu.com` | tools for one-off checks (PDF and image scripts, Tesseract) |

Refused by the proxy, and how the work gets by:

- `api.frankfurter.dev`: the exchange-rate API. Tests use a fake server, and the real lookups are checked on the phone. Allowing the host would let a thread query it directly; it was never needed.
- The storage host of Actions artifacts (`productionresultssa*.blob.core.windows.net`): read the job logs instead.
- `github.com/user-attachments/...`: use the signed image URL from the issue's HTML.
- `downloads.gradle.org`, `repo.gradle.org`, `gnu.org`, `developers.google.com`: not needed.

## Secrets

- Release signing lives in the GitHub repository's Actions secrets: `KEYSTORE_BASE64` (the keystore file in base64), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. They belong to the repository, so moving the claude.ai project does not touch them. Agents can neither read nor list them (the proxy refuses the secrets API). The owner keeps a copy of the keystore outside GitHub.
- A signed build on a computer reads `KEYSTORE_FILE` (a path), `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` from the environment (see the README); without them `assembleRelease` leaves the APKs unsigned. None of these belong in the cloud environment: releases are built by the workflow.
- GitHub access comes from the claude.ai GitHub connection, not from a token stored in the environment. The `GH_TOKEN` a session sees is only a placeholder that the proxy replaces.
- Anyone with write access can start `release.yml` for any commit and get it signed with the repository's key, and a workflow change on a branch could reach the secrets the same way. Write access therefore equals the right to release.

## GitHub connection

- The repository `andreashuber69/sliptrail` is public (since 2026-12-16), and the owner `andreashuber69` is its only admin. Anyone can read what is committed or written in issues and PRs.
- Agents work as a separate GitHub user, the agents account named in PLAN.md: a collaborator with write access and no admin rights, so it cannot change settings, secrets or collaborators. Only the owner merges into `main`.
- claude.ai connects to GitHub as the agents account, and the Claude GitHub App is installed from the owner's account on this repository only. The connection belongs to the claude.ai account, not to a project: every project of that claude.ai account acts as the same GitHub user.
- Each PR body starts with a hidden attribution comment that names the GitHub login claude.ai has on record for the person who asked. It comes from claude.ai, not from this repository; check on the first PR of a new account that it names the login you expect.
- Repository settings the work relies on: default branch `main`; "Automatically delete head branches" on; merge commits and rebase merging allowed, squash off (the rules use merge commits only). A ruleset on `main` requires a PR, merge commit as its only merge method, a branch that is up to date with `main` and the `test` check, and blocks force-pushes and deletion. `phase-*` branches have no ruleset.

## Container

- Ubuntu 24.04 with OpenJDK 21, a system Gradle 8.14 (only good for generating a wrapper; the build uses `./gradlew`), Python 3, Node 22, git, `gh` and poppler's `pdfimages`.
- No Android SDK until `scripts/setup-android-sdk.sh` has run (it installs into `~/android-sdk` and writes `local.properties`, in about 11 seconds). No `/dev/kvm`, so no emulator in the container: the Maestro flows run in CI (`maestro.yml`, on a GitHub runner with KVM, whose finished job logs `gh api` can read; its artifacts cannot be downloaded from here), and what no flow can do is tested on the owner's phone (`docs/TESTING.md`).
- Every session starts in a fresh container. Anything outside the repository, such as the Gradle mirror script, a kotlinc download or scratch files, is gone in the next one.

## Setting up a new project

1. Create the project in claude.ai and paste the project instructions below into its settings.
2. Choose Opus 5.6 for the project's coordinator and Sonnet 5.6 as the threads' default model; the instructions say when a thread uses Opus.
3. Connect claude.ai to GitHub as the agents account (claude.ai/connect-github), check that the Claude GitHub App is still installed on the repository, and add `andreashuber69/sliptrail` to the project's repositories.
4. In the project's cloud environment, set the network level to Limited, keep Allow package managers checked, and add `dl.google.com`, `private-user-images.githubusercontent.com` and `play.google.com` under Allowed domains. Add no variables, secrets or setup script.
5. In the first thread, check the identity and the rights: `gh api user --jq .login` names the agents account, and `gh api repos/andreashuber69/sliptrail --jq .permissions` shows push but not admin. Then run `scripts/setup-android-sdk.sh` and `./gradlew test assembleDebug` (or let CI on a first small PR stand in for it).
6. The new project starts with an empty memory: NOTES.md takes its place. Put what later threads must know into NOTES.md through a PR, rather than only into the project's memory.
7. Copy the project files worth keeping from the shared files of the project you are replacing to the new project's files. Only what is not in the repository:
   - `reports/test-receipt/` (printable fake slip, `make_receipt.py`, expected results);
   - `reports/icon-drafts/draft2-green-amber/` and `reports/icon-drafts/generator/` (SVG sources of the chosen icon and the script that builds them).

### Project instructions

```
This project builds SlipTrail (app ID app.sliptrail), a personal Android receipt-scanning app, in andreashuber69/sliptrail. Read docs/PLAN.md, AGENTS.md and docs/NOTES.md before any work. Version 1.0 is done.
- Since 1.0, work goes as small PRs from a work branch straight into main, without PLAN.md rows. A larger batch of work may get a phase-N branch again, if the owner starts one. Threads can merge into such branches autonomously. The owner merges into main; if possible, multiple PRs should be stacked.
- Only one thread writes code at a time. The next piece of work is stacked on the PR before it and doesn't wait for that PR's CI. Research, reviews and other work without code changes can run in parallel.
- PRs are merged with a merge commit only, never by rebase or squash, into main and into phase-N branches alike. Right before the merge, a PR branch must start at the tip of its base, so that no lines cross in the history. If it doesn't, rebase it with --force-with-lease. Never merge the base branch into a PR branch.
- Several stacked PRs may be merged together from the page of the topmost one to merge, which saves CI time. Right before such a merge, the lowest PR must start at the tip of main and each PR above it at the head of the PR below it. It's fine that the upper PRs then don't start at the merge commit of the PR below them.
- Once the release draft of a branch is being tested on the phone, don't rebase that branch any more. If main has moved on by then, rebase and build a new draft.
- Never force-push main or any other shared branch. The one exception: a phase-N branch may be force-pushed, with --force-with-lease, to rebase it onto main with git rebase --rebase-merges before its release draft is built, when no PR into it is open. If possible, nothing else goes into main while a phase is open.
- Use Opus 5.6 for changes to the OCR service, parser or database schema, and for reviews of those and for escalations; Sonnet 5.6 for everything else.
- Commits as small as possible, with Conventional Commits prefixes; formatting, comments, docs and behavior-neutral refactors in separate commits. PR descriptions are a short summary only, with "Closes #N" for the issue fixed.
- Before calling work done, run ./gradlew test assembleDebug (./gradlew :core:test for parser-only work) and paste only the summary lines. If Maven Central blocks the local build, CI on the PR counts as the run; say so.
- If something you need is missing, such as a blocked host, a secret or repo access, say exactly what in your first message and stop. Don't substitute, mock or guess.
- The app's only network request is the exchange-rate lookup. No analytics or other SDKs. Never commit real receipt photos or unmasked receipt text.
- The repository is public: anything committed, or written in an issue, a PR or a comment, is public. No receipt photos, unmasked receipt text, personal details or secrets, in any of them.
- End every thread with: PR link, at most ten lines of summary, test result, open questions.
- Ask the owner first about application ID changes, new permissions, non-open-source dependencies or a different rate source.
```
