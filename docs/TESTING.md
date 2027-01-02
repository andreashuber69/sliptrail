# Test protocol

How SlipTrail is tested and released, from the JVM tests to the checks that only a person with a phone can do. The document has four parts:

1. [Releasing](#part-1-releasing): the steps from a branch that passed CI to a published release, in order.
2. [Manual tests](#part-2-manual-tests): the tests that no flow can do, and the smoke list that the release pair gets.
3. [Setting up](#part-3-setting-up): the computer and the phone.
4. [Reference](#part-4-reference): the levels of testing, the two builds, the flows and what they check, coverage, and the rest.

[`PLAN.md`](PLAN.md) has phase 8, which built this protocol, and its gate G8; [`NOTES.md`](NOTES.md) has what was learned about the tools; [`ENVIRONMENT.md`](ENVIRONMENT.md) says what the cloud sessions can and cannot run. [`WORKFLOWS.md`](WORKFLOWS.md) says when each GitHub workflow runs and what it takes.

## Part 1: Releasing

The steps from a branch that passed CI to a published release. A release is a draft that `release.yml` builds from one commit, tested on the phone, merged, then published. Two kinds of work end in one: a phase (the work PRs are merged into `phase-N`, and the PR `phase-N` into `main` carries the gate's steps as a comment: the gate's test is this part) and small PRs or a stack of them into `main`. The steps are the same for both; step 8 says where they differ.

In this part **you** are the owner, at the computer with the phone attached ([Part 3](#part-3-setting-up) sets both up); an agent can do steps 1, 2 and 11, and the untested lines of step 3. Every command runs in the checkout of the repository, in a terminal where `TAG` is set to the new version, such as `TAG=v1.6.0`.

| Step | What | Takes |
| --- | --- | --- |
| 1 | Pick the commit and the tag | 5 minutes |
| 2 | Start the release run, which makes the draft | 45 minutes, unattended |
| 3 | Check what needs no phone: untested lines, reports (O1), pictures (L1) | 15 minutes, more with O1 and L1 |
| 4 | Check out the commit, check the phone | 5 minutes |
| 5 | Run the flows on the release pair, with the live rate | 1¾ hours, unattended |
| 6 | Do the manual tests on the release pair | 1 to 2 hours |
| 7 | Record the result | 10 minutes |
| 8 | Merge | |
| 9 | Check that `main` holds the built commit | 2 minutes |
| 10 | Publish the draft | 2 minutes |
| 11 | Record the release in the docs | |

The flows run before the manual tests: the runner installs the release pair and needs a phone without a screen lock, which S2, the last of the manual tests, sets. Coverage comes from CI alone (step 3); what a person does on the phone is not counted.

### Step 1: Pick the commit and the tag

Everything meant for the release is merged into the branch that is released, and CI is green on its head: `test`, and `maestro` with the flows of both builds (`compat` and `upgrade` run in the release run itself). The branch is `phase-N` for a phase, the top branch of the stack for small PRs, `main` when all of it is merged already. Agents cannot delete a tag or a release and a tag cannot be reused once it is published, so start only when nothing more is meant for it.

```
gh api repos/andreashuber69/sliptrail/releases/latest --jq .tag_name   # the last release; the new tag is the next version
gh api repos/andreashuber69/sliptrail/commits/<branch> --jq .sha        # the full SHA of the branch to release
```

The branch starts at the tip of `main`: from step 2 on it is not rebased any more, since a rebase gives its commits new hashes and the draft would no longer be built from the branch. A phase branch that is behind is rebased with `git rebase --rebase-merges origin/main` and pushed with `--force-with-lease`, when no PR into it is open; if possible nothing else goes into `main` while the release is tested.

```
git fetch origin && git merge-base --is-ancestor origin/main <SHA> && echo "up to date with main"
```

The tag is `vMAJOR.MINOR.PATCH`. To know whether the release changes the database or the backup format (which decides how much the update and the backup tests are worth), list the changed files and look for a schema JSON or `BackupManifest.kt`: `gh api repos/andreashuber69/sliptrail/compare/<last tag>...<SHA> --jq '[.files[].filename]'`.

### Step 2: Start the release run

```
gh workflow run release.yml --ref main -f tag=$TAG -f commit=<full SHA>
```

**You should see** in Actions, `release`, the jobs `previous`, `compat` (the flows on Android 33 and 36), `upgrade` (the update from the last release) and then `release`, which tests, builds and signs both APKs, checks that the last release has the same signing key and creates the draft. Beside them the `screenshots` jobs make the pictures and the report files of step 3; the draft does not wait for them, and their failure does not fail the run. The draft is there after about half an hour (31 minutes for 1.5.0), the pictures after about 45 minutes (a screenshot run takes 42 to 44). The draft is titled `$TAG.<run number>`, which is the full version, and holds two APKs, of the app and of the OCR helper.

```
gh api repos/andreashuber69/sliptrail/releases --jq '.[] | select(.tag_name == "'$TAG'") | {name, draft, target_commitish, assets: [.assets[].name]}'
```

**If it fails**: `compat` or `upgrade` is a real finding: read the failing job's log (`gh api repos/andreashuber69/sliptrail/actions/jobs/<id>/logs`; a failed flow ends with the screen it left) and fix it with a PR. A job that failed for a reason outside the repository (Maven Central answering 429, an emulator image that did not download) gets one re-run: `gh api -X POST repos/andreashuber69/sliptrail/actions/runs/<run id>/rerun-failed-jobs`. "$TAG exists already" means the tag is published: take the next one. "Release signing secrets are missing" and "signed with another key" are the owner's to fix ([`ENVIRONMENT.md`](ENVIRONMENT.md), "Secrets"). A new run for the same tag deletes its draft and makes a new one with a new build number, which is how a fix is released; the phone then holds the old draft's build and steps 3 to 6 start again for what the fix changed.

### Step 3: Check what needs no phone

The lines that no test ran, how the reports look (O1) and how the screens look (L1). None of it needs the phone or the draft.

**The lines that no test ran** can be checked while the release run works. CI's `maestro` run of the commit has the lines: its `coverage` job adds up what the flows ran on the coverage build and what the unit tests ran, and its summary ends with the lines that no test ran (Actions, `maestro`, the run of the commit, Summary; an agent reads the job's log). A run that found its content passed before ran nothing and names the run to read; a commit that changed only docs has no run, so read the one before it.

```
gh api "repos/andreashuber69/sliptrail/actions/workflows/maestro.yml/runs?head_sha=<full SHA>" --jq '.workflow_runs[].html_url'
```

Each line is expected or a gap: the expected ones are listed under "What the numbers mean" in [Coverage](#coverage). Compare with the last release's list: lines that are new or that a test can reach are gaps. **Open an issue** for each (a flow or a unit test closes it, a manual test where neither can reach it); whether one holds up the release is the owner's to say. An agent can write the comparison: the lines by file with the cause of each.

**The reports and the pictures** are on the release run's page in Actions once its `screenshots` jobs are done, to look at on any computer:

- `sliptrail-reports-de`, the files of O1 ([Reports](#reports-o)), needed only when the report code changed.
- `sliptrail-screens-de.html`, the pictures for L1 ([The look](#the-look-l)), needed only when a screen changed. It opens in the browser.

Both are kept for one day. To make them again, or English pictures for changed English texts (L1), run the workflow on the branch whose head is the release's commit:

```
gh workflow run screenshots.yml --ref <branch> -f language=de   # or en
```

**You should see** a run of about 45 minutes with both on its page. A walk that fails leaves its later pictures out, which the page says at its top: run it again, or look at those screens on the phone.

### Step 4: Check out the commit, check the phone

The flows and scripts that run are the checkout's, so it must be the commit that the draft was built from.

```
SHA=$(gh api repos/andreashuber69/sliptrail/releases --jq '.[] | select(.tag_name == "'$TAG'") | .target_commitish')
git fetch origin && git switch --detach $SHA
adb devices
```

**You should see** one device with the state `device`. Step 5 needs the main profile in front and a pristine phone (see [The phone](#the-phone-and-the-emulator)): no screen lock, the system language English (United States) and no other receipts or PDFs in the picker. It removes SlipTrail from the phone, from every profile (it asks first if another profile than the one in front has it). **If not**: `unauthorized` means that the phone has not trusted the computer yet (confirm the prompt on the phone); no device, or two: [Part 3](#part-3-setting-up). Something missing on the computer shows at the first flow; check Part 3's list once before a first run.

### Step 5: Run the flows on the release pair

```
scripts/maestro-device.sh --build release --release $TAG
```

The runner fetches the release pair of the draft, installs it in place of what the phone holds and runs every flow. About 1¾ hours (the sum of `maestro/durations.txt`, and about 100 seconds for a flow that it does not list); leave the phone alone and plugged in, and with no screen lock.

**You should see** a line per flow and, last, `0 of N flows failed`, N being the number of flows; the exit status is the number of failed flows. **If a flow fails**, the runner prints the screen it left. Run it alone: `scripts/maestro-device.sh --release $TAG --no-install maestro/flows/<flow>.yaml`. `--release` keeps the flows that install an APK again (28 and 32) on the release's pair; without it they take the checkout's own build. A flow that fails twice in the same place is a real failure: an issue, and the PR that fixes it, then step 2 again (the runner runs a flow again by itself when the phone's USB connection dropped). The other tools it may need and troubleshooting are in [Running the flows](#running-the-flows) and "Maintaining the flows".

One more check with the same build, which stays installed:

- **The live rate lookup**, the one flow that asks the service. The phone must be online. `scripts/maestro-device.sh --release $TAG --no-install maestro/rates/live-rate.yaml`. **If it fails** and the post script could not ask the service (api.frankfurter.dev), the service is down, which is not the release's: try again later.

### Step 6: Do the manual tests on the release pair

The release pair stays on the phone after the flows. Do the tests of [Part 2](#part-2-manual-tests) on it. O1 and the pictures of L1 were done in step 3: on the phone, L1 is only what the pictures cannot show ([The look](#the-look-l)). **S2 goes last**, since it needs a screen lock; take the lock off afterwards, or the runner refuses the phone the next time. Write each result down as you go ([step 7](#step-7-record-the-result)).

### Step 7: Record the result

Comment the result on the PR of the release (the PR `phase-N` into `main`, or the top PR of the stack), as a table:

| ID | Result | Note |
| --- | --- | --- |
| flows (release build) | n of n | |
| live rate flow | pass or fail | |
| C1 | pass, fail or skipped | what was seen, an issue number |

Add the coverage table of step 3 and the build that was tested (`$TAG.<run number>` and the commit). A failure becomes an issue; a misread becomes a fixture (see AGENTS.md); what is skipped or deferred is written beside the gate in `PLAN.md`. A failure that the release must not carry gets a PR, and the release goes back to step 2.

### Step 8: Merge

Merge with **Create a merge commit**, the only method that `main` allows. A merge commit keeps the commits of the branch, so the commit that was built and tested should be in the history of `main` afterwards, and the tag will point at it: the draft's target stays as it is (step 9 checks it).

The ruleset of `main` requires the branch to be up to date with it. If GitHub says that it is not, `main` has moved on since step 1: rebase the branch (never merge `main` into it) and build a new draft, since the rebase gave its commits new hashes and the draft was built from commits that will not be in `main`: step 2 again with the new SHA, then the steps from 3 on for what changed.

- **A phase**: merge the PR `phase-N` into `main`, after the gate's result is on it. Every package of the phase is merged by then (AGENTS.md). A PR that is stacked on the phase PR and not part of the release may stay open: merge the phase PR from its own page, and GitHub rebases the other one onto `main` (#339, 2027-01-01).
- **One PR**: merge it, after the result is on it.
- **A stack of PRs**: the draft was built from the head of the topmost PR that belongs to the release. GitHub merges a stack as a group that starts at the lowest PR that is not merged yet, in one operation, with one merge commit per PR: choose that topmost PR and merge it, and everything below it goes in with it. Do not merge the bottom PR alone first: GitHub then rebases the PRs above it, and the built commit is lost. The PRs above the group, which are not part of the release, are rebased by GitHub afterwards.

### Step 9: Check that `main` holds the built commit

```
git fetch origin && git merge-base --is-ancestor $SHA origin/main && echo "the built commit is in main"
```

**You should see** the line. Go on to step 10.

**If not**, the commits did not keep their hashes (GitHub rebased them, or the branch was rebased after the draft was built). The tag would point at a commit that is not on `main`. Compare what `main` holds with what was built; the two trees must be equal:

```
gh api repos/andreashuber69/sliptrail/git/commits/$SHA --jq .tree.sha
gh api repos/andreashuber69/sliptrail/commits/main --jq .commit.tree.sha
```

If they are equal, `main` holds exactly what was tested: publish in step 10 with the target set to `main`. If they differ, `main` holds something that the draft was not built from: `git diff --stat $SHA origin/main` says what. If it is only docs, treat them as equal; anything else is not what was tested, so do not publish: start again at step 2 with the commit that is in `main` now.

### Step 10: Publish the draft

On GitHub, Releases, the draft, Edit, then **Publish release**. Leave the target as it is, the built commit: publishing creates the tag `$TAG` there. If step 9 had to compare trees, set **Target** to `main` first, right after step 9, so that `main` has not moved.

**You should see** a release titled `$TAG.<run number>` with its two APKs, and the tag on `main`:

```
git fetch --tags origin && git merge-base --is-ancestor $TAG origin/main && echo "$TAG is on main"
```

**If it is not on `main`**, step 9 was skipped or misread, and the tag stays where it is: a published tag is not reused (AGENTS.md).

### Step 11: Record the release in the docs

An agent records the result beside the gate in `PLAN.md` (what passed, what the owner skipped or deferred, the coverage numbers) and the release in NOTES.md ("After 1.0"). For a phase the first docs PR of the next one checks off the gate (AGENTS.md).

## Part 2: Manual tests

### Before you start

Each test has an ID, steps and the expected result. **R** marks the tests of the release smoke list. The tests run on the release pair (step 6 of Part 1); O1 and the pictures of L1 need no phone (step 3). Receipts for the tests are invented ones from `maestro/data` (print `cafe.png` or open it on a second screen) and the owner's real ones, which stay on the phone.

**The invented files** are committed in `maestro/data`, so nothing has to be drawn: PDFs `cafe-text.pdf` (one page with a text layer), `cafe-scanned.pdf` (one page that is a picture), `hotel-scanned.pdf` (two pages, pictures), `cafe-12-pages.pdf` (twelve pages; ten is the most), `cafe-turned.pdf` (on its side), `cafe-locked.pdf` (asks for a password), `cafe-cut-off.pdf` (ends too early) and `invoice-slip.pdf` and `invoice-logo.pdf` (invoices with a text layer whose logo is a picture, with and without the payment slip of a Swiss QR-bill), the receipts `cafe.png`, `hotel-1.png`, `hotel-2.png` and `dates.png`, and two files that cannot be used: `cafe-damaged.png` (a picture cut off in its data) and `not-a-backup.zip` (a ZIP file without a manifest). To use one on a phone, push it, tell the media scanner and pick it in the file picker through the side menu, Downloads:

```
adb push maestro/data/cafe-text.pdf /sdcard/Download/
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/cafe-text.pdf
```

A file copied over USB shows too. To draw them anew: `python3 maestro/data/generate.py` (Pillow and the font DejaVu Sans Mono) for the receipts, `cafe-text.pdf`, `cafe-scanned.pdf`, `hotel-scanned.pdf` and the two invoices, and `python3 maestro/data/odd_pdfs.py` (also pypdf and cryptography) for the four odd ones.

#### Capture (C)

| ID | Steps | Expected |
| --- | --- | --- |
| C1 R | Account, Add expense, Scan a receipt (allow the camera permission). Lay a receipt on a darker surface and take the photo. Save | A live outline follows the receipt, the status reads "The photo will be cropped to the outline"; "Hold still: photo 1 of 2", then the review with date, time, total and currency read right; Save puts it in the list |
| C3 R | Add expense, Use the camera app, take a photo | The Pages screen follows; Done leads to the review |
| C8 | Scan 15 or more of your own receipts (shops, restaurants, fuel, hotels, trains, foreign currencies, thermal print that has faded, creased ones) in the live camera, and read any PDF receipts of your own with Choose a PDF; keep a note of the fields that needed a correction | Each misread is reported with "Report misread" (masked text, no photo) in an issue, and becomes a fixture and a fix |

#### Rates (R)

No manual test is left (R1, R2 and R4 were tests by hand): `RateFetcherTest`, `EcbFixingTest` and `FrankfurterClientTest` cover the lookup, its retries and the 17:00 rule, flow 29 the offline side, `rates.yml` asks the service once a week and step 5 of Part 1 asks it from the phone.

#### Reports (O)

Flows 17 to 19, 23, 33, 43, 44 and 46 make the reports of the demo account (33 and 43 in German as well, 43 and 46 in the language that the app is not in, 44 in Swiss German with its numbers) and check what is in them (text, images and captions of every page, paper, margins, CSV cells, an overwritten file). Flow 37 makes the report of a month of 400 expenses with a large photo each. Flow 17 also checks that a bill of several pages is captioned "#7, page 2 of 3", that the photos follow the table's order, pair up and that the bill with fine print has a page of its own. `scripts/check-report.py` also fails when two words of a page lie on one another. What stays for a person is how a report looks and a spreadsheet, and only when the report code changed since the last release (`GermanReportTexts`, `ReportTexts`, `ReportLayout`, `PdfReport`, `ExpenseCsv`, `AppLocale`, `reportLocale`, the starter categories, `values-de-rCH`).

| ID | Steps | Expected |
| --- | --- | --- |
| O1 | Open the files of `sliptrail-reports-de` (step 3 of Part 1): the PDFs in a PDF viewer, `Demo-2026-11.csv` (comma) and `Demo-2026-10.csv` (semicolon) in your spreadsheet. The reports are German, and the November PDF is also there in English | The November PDF reads well: nothing overlaps or is cut off, the table's header repeats on page 2, the photos are sharp and in pairs, the bill with fine print is larger on a page of its own, the comment stands under its photo. The Letter and A4 PDFs lay out on their paper, the margins show, the header names the tag. In the spreadsheet umlauts read right, the merchant `=1+1` shows as text, not 2, the share is a decimal and the amounts add up. The German reports fit their pages and read naturally |

#### Backup (B)

Every flow that restores the demo account also checks that a restore does not count as a backup. `BackupArchiveTest` checks that a v1.0 backup is refused with the older-version text. Flows 14, 16 and 24 do the plain and the encrypted round trip, the strength of a password, two passwords that differ, a wrong password and a backup picked behind the lock, on the release pair too. No manual test is left (B1 and B2 were flows 14 and 16 by hand).

#### Privacy and security (S)

Flows 20 to 22, 24 and 54 do the screenshot block, the app lock with the phone's PIN, a phone that loses its PIN (S3) and what arrives behind the lock (S4: a share, a picked backup and a saved report). What a flow cannot do stays here.

| ID | Steps | Expected |
| --- | --- | --- |
| S1 R | Settings, Block screenshots on; press the phone's screenshot keys on a list and in the photo viewer; open Recents; switch it off | A black picture from the keys, "Can't take screenshot" from the screenshot button in Recents; Recents shows nothing of the app; off, all three work |
| S2 R | Last of the tests of a session: the runner refuses a phone that has a screen lock, so take it off again afterwards. Settings, App lock on (a screen lock is needed); with a scan open, then with the photo viewer open, leave for two minutes (it locks after more than one, counted from when Android stops the app) and return; unlock | The lock screen covers everything, Recents shows nothing; after the unlock the scan or the viewer is as it was. Flow 40 checks the viewer above the lock screen after the phone killed the app (#203); note anything else that shows above it |

#### Apps and the system (A)

A2 to A6 were tests by hand until automated ones took them over (flows 11, 28, 32 and 39, `PhotoViewerTest` and the upgrade test; step 5 of Part 1 runs the flows on the phone, a GrapheneOS one included), and A4 is part of L1, so the numbering skips them.

| ID | Steps | Expected |
| --- | --- | --- |
| A1 R | From the gallery share three images to SlipTrail at once and pick an account (flows 12 and 38 share one image and one PDF; `am start` cannot send several) | They go to the Pages screen; Recents holds one SlipTrail task (the share's own task with its spinner is not in it), and neither Back nor Recents brings the spinner or the share back. Whether the gallery still has the images selected is the gallery's own affair |

#### The look (L)

The German is written by Claude and read at G11 by the owner, who corrects it in `app/src/main/res/values-de/strings.xml` and `GermanReportTexts.kt`. The terms are in NOTES.md, "Languages (phase 11)". Flows 9, 33, 43, 44, 45 and 46 check on every PR that the words and formats are there, that the report reads back and that a language change keeps an open form; whether the German reads well and fits is for a person, since a clumsy translation or a text cut off at the largest font fails no test.

**L1 is the one look at the screens that are new or changed** since the last release, in German, at the largest font and in dark mode (`git diff --stat <last release tag> -- app/src/main/kotlin/app/sliptrail/ui app/src/main/kotlin/app/sliptrail/selftest app/src/main/res` names the files, and the screens that they show are the ones to look at); skip it when no screen changed. It is done on the pictures of [`screenshots.yml`](WORKFLOWS.md), which show the screens, dialogs and menus with made-up data in dark mode, the normal font beside the largest one; the phone is only for what they cannot show. L2 to L7 were tests by hand until automated tests took them over (flows 33 and 43 to 46, and `StringsTest` for the Swiss texts), and the German report of L3 is part of O1, so the numbering skips them.

| ID | Steps | Expected |
| --- | --- | --- |
| L1 | In `sliptrail-screens-de.html` (step 3 of Part 1) look at each new or changed screen; for a first round, or a new language, look at all of them. Only when English texts changed, look at their screens in English pictures too (step 3 says how to make them). Then on the phone, only what a new or changed screen has that the pictures cannot show: the camera and its picture, Android's own pickers and prompts, what passes in a moment (toasts, spinners, progress bars) and how the phone's own screen draws a page. For that, choose the largest font and dark mode in the phone's settings, and in SlipTrail Settings, Language, Deutsch | Everything is German and in "du"; no text is cut off; status bar icons stay light on the green bars and the camera; the only English left is the app's name, the self-test's output, the license texts and what a misread report holds; the German reads naturally and uses the terms Konto, Auslage, Beleg, Kategorie, Label, Anteil, Seite, Bericht, Erstattung, Rückzahlung |

### Release smoke list

On the release APKs of the commit (step 6 of Part 1), after the flows have passed on them (step 5), in this order: **C1, C3, A1, S1, S2.** The flows on the release pair cover what R8 and signing could break in the screens: the helper's binding (the OCR self-test flow), the PDF and CSV writers (flows 17 to 19), the backup's cryptography (flows 14, 16 and 24) and, with `maestro/rates`, the exchange-rate lookup. The five smoke tests cover what no flow can do on a phone: the camera and the camera app, other apps' Share menu with three images, Recents and the hardware screenshot keys, and the app lock after a real minute away. A smoke test stays manual even where a flow covers part of it (flows 20, 21 and 40 do the screenshot block and the lock without the keys and Recents). The flows run first, on emulators in CI and on the phone. Then a person does the manual tests on the release APKs, the smoke list among them.

## Part 3: Setting up

### The computer

A Linux computer, as in CI (Ubuntu 24.04 here): the runner, the flows' scripts and the build are bash and Python 3, and nothing else has been tried. Once per computer; step 4 of Part 1 checks what is needed each time.

1. **The tools of the distribution**, Ubuntu and Debian:

   ```
   sudo apt-get install git curl tar unzip python3 adb openjdk-21-jdk poppler-utils
   ```

   `adb` runs everything the runner does on the device (any other install of the Android platform tools will do, on the `PATH`). The JDK is a full 21 (a JRE is not enough): Maestro needs 17 or later, the Gradle build exactly 21. poppler's `pdftotext`, `pdfinfo` and `pdfimages` serve the flows that read the PDFs the app saved (17, 18, 23, 33, 43, 44, 46 and 57): `scripts/check-report.py` stops when one is missing. Python 3 needs only its standard library; `tar` pulls the coverage, `curl` asks the live rate service and `unzip` unpacks the downloads of Maestro (step 4) and of the Android SDK (step 5).
2. **The GitHub CLI**, signed in: install it from <https://cli.github.com>, then `gh auth login`. The runner downloads the APKs of a release, a draft too, with it, and only an account with write access to the repository sees a draft.

   ```
   gh api repos/andreashuber69/sliptrail --jq .permissions.push
   ```

   **You should see** `true`. **If not**, the account cannot see drafts: ask the owner of the repository for write access.
3. **The repository**:

   ```
   git clone https://github.com/andreashuber69/sliptrail.git
   cd sliptrail
   ```
4. **Maestro 2.13.0**, the version that CI downloads (`.github/actions/maestro-emulator`):

   ```
   curl -fsSL https://get.maestro.mobile.dev | MAESTRO_VERSION=2.13.0 bash
   ~/.maestro/bin/maestro --version
   ```

   **You should see** `2.13.0`. The runner finds Maestro in `~/.maestro/bin`, so it needs no `PATH` entry.
5. **To try your own changes as well** (a release only downloads its APKs, so skip this for one): without `--apks`, `--release` or `--no-install` the runner builds the checkout, which takes the Android SDK, once, with `scripts/setup-android-sdk.sh`, and a JDK 21 that Gradle finds (it looks in `JAVA_HOME`, the `PATH` and the usual install folders, and downloads none): `./gradlew -q javaToolchains` must list a 21 with `Is JDK: true`. After installing a JDK, run `./gradlew --stop`, since a running daemon keeps the old answer.

A flow that needs a tool the computer lacks fails in its post script, after the app part has passed: when only the flows that read PDFs fail, check poppler first. The invented receipts and PDFs in `maestro/data` are committed, so the flows need nothing to make them; only to draw them anew (`generate.py`, `report_data.py`, `odd_pdfs.py`) takes Pillow, pypdf, cryptography and the DejaVu Sans Mono font (`pip install pillow pypdf cryptography`).

### The phone and the emulator

A **pristine** device is assumed: no SlipTrail data, no other receipts or PDFs in the picker, the system language English (United States) and no screen lock. A phone has to have its main profile in front, or the runner stops. It removes SlipTrail before it installs, which on Android removes it from every profile with its data, so it asks first if another profile has it (without a terminal it stops instead); `scripts/install-release-apks.sh --uninstall` asks the same. It closes the notification shade before each flow, and leaves what is in it out of the screens that it prints. The runner sets the three animation scales to 0 and "Stay awake" (the screen stays on while the phone is plugged in) for the run and puts them back, and gives the phone the PIN 1234 for the app-lock flows 21, 22, 24, 40 and 54 and removes it after each flow; it refuses a phone that has a screen lock already, so as never to remove one that is not its own. If a run is killed hard (kill -9) the PIN stays: `adb shell locksettings clear --old 1234`.

**The phone**, the dedicated test phone (the default build is arm64-v8a, which the phones run):

1. Turn on developer options (Settings, About phone, tap the build number seven times) and, in them, **USB debugging**.
2. Connect it to the computer with a data cable and allow the computer on the phone ("Allow USB debugging?", and "Always allow from this computer").

   ```
   adb devices
   ```

   **You should see** the phone with the state `device`. **If not**: `unauthorized` means that the prompt on the phone has not been confirmed (unplug, plug in, look at the screen); an empty list is the cable (one for charging only has no data) or USB debugging. With several devices attached, name one: `export ANDROID_SERIAL=<serial from adb devices>`.
3. Make it pristine: remove the app and the helper if they are installed (`adb uninstall app.sliptrail; adb uninstall app.sliptrail.ocr`), set the system language to English (United States), take off the screen lock (in Settings, Security; the menus differ by phone) and remove other receipts and PDFs, which would show in the pickers. The manual test S2 needs a screen lock: set one for that test, and take it off again before the next flow run.
4. Try it with one flow, with the tag of a release (a draft too):

   ```
   scripts/maestro-device.sh --build release --release v1.5.0 maestro/flows/03-expense-by-hand.yaml
   ```

   **You should see** the two apps installed, `passed 03-expense-by-hand` and `0 of 1 flows failed`. Maestro puts its driver app on the phone (`dev.mobile.maestro`) and may ask to allow it. **If not**, the runner says what it lacks (adb, Maestro, a device) or prints the screen the flow left; "Running the flows" and "Maintaining the flows" in Part 4 have the troubleshooting.

**An emulator** instead of a phone, for your own builds only (the APKs of a release are arm64, which it cannot run): an API 35 `google_apis` x86_64 image (`sdkmanager "system-images;android-35;google_apis;x86_64"`, `avdmanager create avd -n sliptrail -k "system-images;android-35;google_apis;x86_64" -d pixel_6`), on a computer with KVM, HAXM or Hyper-V, with 4 GB of RAM and 3 cores or more for it (with less, CI's emulators went offline after 15 minutes). The APKs must contain x86_64: the runner builds them for the device's ABI; a build by hand takes `-Pabi=x86_64`. CI does this; the cloud sessions have no KVM and cannot.

## Part 4: Reference

### Levels

| Level | What | Where it runs |
| --- | --- | --- |
| Unit tests | `:core` (parser, money, report model, backup envelope, search, lock rules, who is out of pocket) and `:app` (DAOs on the JVM, state logic, the photo viewer's gestures on Robolectric) | `./gradlew test`, on every PR (`test.yml`) |
| Flows | Maestro flows in `maestro/flows`: YAML files that tap through the installed app over adb | An emulator in CI (`maestro.yml`), and any emulator or phone with `scripts/maestro-device.sh` |
| Upgrade | The app of the PR's base updated to the PR's app, with data and a backup of the old build: `maestro/upgrade` | An emulator in CI (`upgrade.yml`), and any emulator or phone (below) |
| Other Android versions | The flows of the release build on Android 33 and 36 (below) | Emulators in CI (`compat.yml`) |
| Live rate | Two CHF receipts against what the live service answers: `maestro/rates` (below) | An emulator in CI (`rates.yml`) |
| Pictures and reports | The screens, dialogs and menus with made-up data, and the report files of O1: `maestro/screenshots`. A person looks at them; only a walk that fails is noticed by itself | Emulators in CI (`screenshots.yml`: the release run, or by hand), or an emulator with `scripts/screenshots.sh` |
| Manual tests | The tests of Part 2 that no flow can do: camera, real receipts, the owner's own photos, a spreadsheet, how things look, other apps | A phone, by a person; O1 and the pictures of L1 on any computer |

When each workflow runs, on which PRs and pushes, is in [`WORKFLOWS.md`](WORKFLOWS.md).

Maestro runs on the host and sees the app from outside, so the same flow runs unchanged against the coverage build, the release build and any phone. It was chosen over Android's own UI tests (Espresso, Compose test), which give coverage out of the box but are awkward against a minified, signed release APK. The price is that coverage needs help from the build (below).

### Two builds

| Build | What it is | Tested with |
| --- | --- | --- |
| Coverage | `:app:assembleCoverage` with `:ocr:assembleDebug`: the debug build with JaCoCo counters in the classes of `:app` and `:core`, signed with the debug key; the `CoverageProvider` writes the counters to the app's files | CI's `maestro` run, which counts what the flows run; on an emulator or phone, a try of a change |
| Release | The two signed APKs of a release (the draft that `release.yml` makes), R8-shrunk | Every flow, the live rate flow and the manual tests of Part 2, on the phone, to see that shrinking and signing broke nothing |

The lines of `PdfRenderService` count as uncovered: it runs in an isolated process that has no file to write counters to, though flows 11, 28, 38, 39 and 48 run it. Neither build installs over the other, since they carry different keys: uninstall both apps first, as `scripts/maestro-device.sh` does itself. `scripts/install-release-apks.sh TAG` fetches the pair of a release, a draft too, and installs it over what is there, keeping its data; with `--uninstall` it removes both apps first. The coverage build has the same application IDs as the release, so a phone holds one of them at a time. The `CoverageProvider` is only in the coverage build; the release carries no test code.

### Running the flows

```
scripts/maestro-device.sh                                      # every flow, coverage build of the checkout
scripts/maestro-device.sh maestro/flows/03-expense-by-hand.yaml
scripts/maestro-device.sh --build release --release v1.5.0                                   # the APKs of a release, a draft too (needs gh)
scripts/maestro-device.sh --apks <folder with the APKs of a release>                         # the same from a folder
scripts/maestro-device.sh --shard 2/9                          # the second of 9 shares of the flows: what one of CI's emulators runs
scripts/screenshots.sh --language de --font both               # pictures of every screen, on an emulator (a phone is refused)
```

Without `--apks`, `--release` and `--no-install` the APKs are those of the checkout, and the runner first has Gradle bring them up to date: Gradle builds what changed since the last build, or nothing, for the ABI of the device (arm64-v8a of a phone, x86_64 of an emulator). A failed build leaves the device as it was. A release build is signed with `KEYSTORE_FILE` and the variables that go with it (README.md) when they are set, and otherwise with a throwaway key that the runner makes in `build/` (`scripts/test-key.sh`), since Android installs no unsigned APK.

The script uninstalls both apps, installs the build, runs each flow on its own (every flow clears the app's data first), pulls the coverage after each one (coverage build), prints a line per flow, and leaves the JUnit files and Maestro's own output in `build/maestro`. The coverage build is the default, for trying a change; a release is tested with `--build release` (step 5 of Part 1). Its exit status is the number of failed flows. On an emulator it first switches off the dialogs for crashes and not-responding apps, and a flow that fails with the launcher or such a dialog on screen instead of the app (a slow emulator loses the app) is run again, up to three times. After a failed flow it prints the screen it left: one line per element with a text, a description or an id, which is what a flow can tap or assert. `scripts/maestro-device.sh --explore` runs `maestro/explore` instead, small steps that print the screen after each, to find what a new flow can use.

The flows do not depend on each other, so `--shard I/N` lets N devices share them: it runs the Ith of N shares that take about the same time (the flows' durations are in `maestro/durations.txt`), and `scripts/coverage-pull.sh` of each device leaves counters that the report adds up. CI builds the APKs of each build once, in a job of its own, and runs 9 shards of it on 9 emulators as soon as it is built (`SHARDS` in `maestro.yml`); a run takes about 23 minutes, where one emulator needs about 1¾ hours for the flows of one build. The checks of a PR are `build (...)`, `flows (<build>, <shard>)` and `coverage`.

A flow that needs files on the device has a `<flow>.pre.sh` beside it; the script runs it first. The files are in `maestro/data` (invented receipts and PDFs, drawn by `generate.py` from `receipts/*.txt`; real receipts never go in).

### The upgrade check

`upgrade.yml` builds the app and the OCR helper of the PR's base branch (the old build) and of the PR (the new one; in the release run the last release and the commit to release) with one key made for the run, and installs the old pair. `maestro/upgrade/update.yaml` restores the demo account and makes a backup; its post script installs the new pair over the old one, as an update, and `update-2.yaml` checks that the updated helper passes the self-test, that the account, its 69 expenses of November and the photos are still there, deletes the account and restores the old build's backup into the new build. A schema change without a Room migration, or a changed backup format that the new build cannot read, fails it. A PR that drops the data on purpose (owner's decision, as schema 4 did) gets the label `breaking-upgrade`, which skips the job.

By hand, with any two builds that carry one key (a release's APKs and a build of your own signed with the same key): `NEW_APK=<the new app's APK> NEW_OCR_APK=<the new helper's APK> scripts/maestro-device.sh --build release --apks <folder with the old app's and the helper's APKs> maestro/upgrade/update.yaml`.

### The live rate check

`rates.yml` is the one test that asks the live service, api.frankfurter.dev, the only host the app talks to; the request carries a date and two currency codes. `maestro/rates/live-rate.yaml` saves two receipts of 100.00 CHF in a EUR account, one dated Friday 2026-11-20 and one the Sunday after; its post script asks the service for the same two days (past rates do not change), works out what 100.00 CHF makes in EUR and runs `live-rate-2.yaml`, which waits for those amounts and their total in the list. The Sunday has no rate of its own: the service answers with the Friday's. A service that is down fails the job for a reason that is not the PR's, so the workflow is not a check of ordinary PRs. By hand on a phone or emulator that is online: `scripts/maestro-device.sh --build release maestro/rates/live-rate.yaml`.

### Other Android versions

`maestro.yml` tests Android 35. `compat.yml` runs the flows of the release build on 9 emulators each of Android 33, the minimum, and 36, the newest, as a workflow of its own: it is not a check of a PR into a work or phase branch, so that a system picker that differs between versions does not hold up one. By hand on a phone, the runner runs the flows on whatever version it finds.

Where the versions differ, the flows cover both: the photo picker of 33 to 35 lists "Photo taken on" frames and counts with the button "Add (N)", that of 36 is a bottom sheet (pulled up first, so that its bar of the chosen images covers nothing) and counts "N photos or videos selected" (flow 26); Android 13 keeps the keyboard open after the currency list, so the flows close it before they scroll the form (29, 30), refuses the screenshot of a window that blocks screenshots instead of returning a black one (20) and takes longer to restore a backup (14, 16). The language flows (33 and 43) set German for the app alone with `app_locale` of the runner (`cmd locale set-app-locales`, Android 13 and later; the runner clears the app's language after every flow) and read the German words as well as the number and date formats; flow 9 chooses the language in Settings. The first run found two bugs of Android 13 in the app, fixed in the same PR (NOTES.md, "How the app works").

### Coverage

CI makes the report of every `maestro` run (below). The counters of a run on your own phone or emulator go into a report on your computer like this.

1. Install the coverage build and run the flows on it and/or tap through it. Do not clear the app's storage or uninstall it before the next step.
2. `scripts/coverage-pull.sh` pulls the counters (`maestro-device.sh` already does after every flow) into `app/build/coverage/*.exec`. The files from several sessions and devices can lie together: the report adds them up. Clearing the app's data wipes the counters too (every flow does): pull before it.
3. `./gradlew :app:coverageReport` writes `app/build/reports/coverage/html/index.html` and `coverage.xml` (JaCoCo's XML, which IntelliJ, Android Studio, Codecov, SonarQube and most CI tools read). The report covers `:app` and `:core`; generated Room code and the `CoverageProvider` are left out.
4. To add what the unit tests cover, run `./gradlew test` and copy `core/build/jacoco/test.exec` and `app/build/outputs/unit_test_code_coverage/coverageUnitTest/testCoverageUnitTest.exec` into `app/build/coverage/`; `./gradlew :core:jacocoTestReport` reports the first alone.
5. To add what CI counted of the same commit, download the artifact `coverage` of the PR's `maestro` run (the counters of the flows, from 9 emulators, and of the unit tests; from the run's page in Actions, or `gh run download <run id> -n coverage`) and copy its `*.exec` files into `app/build/coverage/`. When it holds no `test.exec` and `testCoverageUnitTest.exec`, the run is older or its `test` run left none: take `unit-test-counters` of that `test` run too. Counters from CI, from a phone and from the unit tests fit one report when they come from builds of one commit and that commit is checked out for the report: JaCoCo matches counters to classes by a checksum of the class file, and the Kotlin compile gives the same classes everywhere (CI's coverage job compiles them again for its report, on another runner than the build that ran the flows, and they match; the version is in no class). Counters of an older commit count only for the classes that did not change since, and the report logs a warning for each class whose counters do not match.

In CI the `coverage` job collects the counters of the coverage build's shards and the unit tests' (`scripts/fetch-artifact.sh` takes `unit-test-counters` from the `test` run of the same commit, which is long done by then; without them the summary says that the report is of the flows alone), prints the table of the run and the lines that no test ran to its summary and keeps the files as an artifact for 14 days; the `test` job of `test.yml` keeps the counters of the unit tests the same way. A PR that changes only docs has no `maestro` run, and so no report. A run that finds the same content passed before (a rebase, the push of a merge) runs no flows and names the run that passed, which has the report.

What the numbers mean: the flows exercise the screens and the data layer, the unit tests the parser and the arithmetic, so neither is expected near 100 % alone. A screen that stays at 0 % in CI, or a branch of the PDF code that no test reaches, is a gap in this protocol, to be closed with a flow or a unit test, or with a manual test where neither can reach it.

The lines that no test ran are mostly expected: `PdfRenderService`, whose counters cannot be pulled and which is always listed; the failure paths of the PDF pages (the renderer dying, timing out or answering nonsense, a failed copy, no text layer on Android 14 and earlier); the live camera's errors and failed writes; what only a manual test runs, the phone's camera app (C3) and a share of several files (A1); cancellation rethrows; failures of I/O and memory; system callbacks such as `OcrConnection`'s; the rollback of a migration; closing lines of constructors, which JaCoCo counts apart; and a few lines left out on purpose. Step 3 of Part 1 looks for the others.

### Automated flows

Every flow starts from a pristine app (`subflows/start.yaml`) and assumes EUR accounts. A flow in `maestro/flows` never needs the rate lookup, which would make it depend on a live API; the one test that does is `maestro/rates` ("The live rate check").

| Flow | What it checks |
| --- | --- |
| 01-ocr-self-test | The helper is installed, bound by the app (same signing key), reads the bundled sample, cannot open a socket; a photo picked in the self-test is read, and its report is copied |
| 02-accounts | Create, refuse a second account of the same name, rename, delete with its confirmation; the report screen of an account without expenses says "No expenses yet." for a month and for a year |
| 03-expense-by-hand | An expense typed in, list and total, back asks only when something would be lost, edit, delete |
| 04-categories-and-tags | The four starter categories; add, rename, delete a category and a tag in Settings, and the empty screen once the last category is deleted |
| 05-category-and-tag-on-expense | A new category made on the form, a category and a new tag chosen on it, shown in the list, filter by category |
| 06-search-and-filter | Search by a word, the total of what is shown, the amount filters, the date filters (an end before the start is refused), a search that finds nothing, clearing |
| 07-duplicate-warning | The warning on a second identical save, Cancel and Save anyway |
| 08-copy-and-move | Copy and Move to another account |
| 09-settings | The entries of Settings and the About lines; the backup screen opens and closes; the language row (System default, English, Deutsch): Deutsch changes the open screen at once ("Fotos pro Scan"), System default brings the English back |
| 10-photo-import | A photo from the photo picker: the OCR helper reads it, the review shows amount, date, time and merchant, saved |
| 11-pdf-import | A scanned PDF from the file picker is read like a photo and saved; a PDF with a text layer is read; Back asks "Discard this scan?" |
| 12-share | An image shared to the app asks for the account and is read like a photo (the script sends the share, as another app's Share menu would) |
| 13-report-files | The report saved as a PDF, as a ZIP with photos and as a CSV through the file picker; the post script checks the three files on the device |
| 14-backup-restore | A backup saved through the file picker, the account deleted, the restore from that file brings it back |
| 15-several-photos | Two photos from the picker are the two pages of one receipt: the Pages screen lists "Page 1" and "Page 2", a page opens in the photo viewer, Add photo adds a third and Remove takes it away, the review reads the two as one (the total is on the second), and Report misread asks which page and shows its masked text, which Close ends and Copy copies |
| 16-encrypted-backup | A backup with a password that the field rates weak, fair and strong and that the repeat must match, the account deleted, a wrong password is refused and changes nothing, the right one restores everything; Android destroys the activity while a file picker is open, as a rotation does, and the typed password is still there |
| 17-report-pdf | The demo backup (below) restored, the PDF of November 2026 with photos; the post script reads the file back: every row with its amounts, the header on each table page, total, by-category block, footnotes, footers, an image and a caption for each photo, the bill with fine print on a page of its own, the comment below the photo |
| 18-report-periods | A year on A4; a month with one tag on Letter paper with other margins; days of one's own on A4 with others; an end before the start is refused; the post script checks each PDF's paper size, margins, rows and totals |
| 19-report-csv | The CSV with the comma and with the semicolon, and the ZIP with the photos; the post script checks the byte-order mark, the header, every cell (a merchant `=1+1` guarded, quotes and a line break, the share, the rates), that the amounts add up, and the ZIP's files |
| 20-screenshots | Block screenshots on: the screen is black in an `adb screencap`, also after the app was started anew; off: the screenshot shows the app |
| 21-app-lock | App lock on with the phone's PIN: after more than a minute away Android's prompt covers the app, canceling it leaves the app's own lock screen, Unlock asks again, the PIN brings Settings back as it was; the phone then loses its PIN and the lock switches itself off, and Settings says to set a screen lock |
| 22-lock-share | A share (an image) that arrives while the app is locked waits behind the lock: the prompt first, the account question after the PIN |
| 23-report-overwrite | A short report saved over a longer file of the same name, picked in the save dialog (which asks "Overwrite ...?" or "Replace file?"): one file, a clean PDF without the long one's tail |
| 24-lock-backup | An encrypted backup picked in the file picker after more than a minute away: the app is locked when the file comes back, and its password dialog opens only after the PIN |
| 25-camera-permission | The camera permission denied: the camera app and the live camera each answer with the snackbar; once Android no longer asks, the snackbar offers Settings, which opens the app's permission page, and allowing it opens the live camera |
| 26-eleven-photos | Eleven images in the picker: ten can be chosen, and the Pages screen lists ten; Back asks "Discard these photos?" |
| 27-rotation | The phone turned on the photo viewer, the Pages screen, the review and the form, and Android destroying the activity when the app is left: the viewer stays open and Back closes it, the pages, the fields and the comment are still there, and the expense saves |
| 28-remove-helper | Settings, Remove OCR helper, Android's prompt; the self-test and a scan then say that the helper is missing, but on Android 15 and later a PDF with a text layer is read without it; installing the helper again brings scanning back |
| 29-offline-rate | A CHF receipt saved in airplane mode: the row says "rate pending" and the summary leaves it out of the total |
| 30-typed-rate | A receipt in AED, a currency the ECB does not publish: the rate typed in is shown, kept and counted in the total; with a second currency in the account the filter by receipt currency finds it |
| 31-backup-reminder | The "No backup yet" line: it opens the backup screen, Never hides it, an interval brings it back, a backup removes it; a restore is no backup (every flow that restores the demo account sees the line) |
| 32-install-order | The app installed before the OCR helper (the runner installs the helper first): the helper is found and reads the sample |
| 33-german | The app's language set to German for the app alone (the pickers stay English): the words of the list, the report screen and the form in German, dates as 05.11.2026 and amounts as 1.234,50 EUR in the list; the PDF report follows the app (German words, "November 2026", amounts like 1.234,50 EUR, dates still 2026-11-05) and is read back against the data (`check-report.py --language de`); an amount typed with a comma is read as one and listed as 1.234,50 EUR with its date as 05.11.2026 (the app takes its locale from the activity, not from the process's default); a pristine app that starts in German has the starter categories Essen, Unterkunft, Transport and Sonstiges |
| 34-clock | The system's clock setting: the time of an expense is "6:05 PM" with the 12-hour clock and "18:05" with the 24-hour clock, after the app starts again |
| 35-dark-mode | Flow 3 with dark mode on, then a look at the screen's pixels (dark), and again with dark mode off (light) |
| 36-large-font | Flow 3 with the largest font (scale 2.0): every field and button it uses can be reached; the form puts the currency under the amount, the report screen the margins under each other and the filter dialog its dates and its amounts, so that no label breaks (#206) |
| 37-large-report | A month of 400 expenses that each show the large A4 bill (`large_report.py` draws the backup, the pre script restores it): the PDF report is made or the app says "Not enough memory for the photos", and does not crash |
| 38-share-pdf | A PDF shared from another app's Share menu (through the media store) asks for the account and goes the way of the image of flow 12 |
| 39-odd-pdfs | Through the file picker: a PDF that asks for a password ("The PDF is protected by a password"), a file that is cut off, one of twelve pages (ten are taken, "2 more pages did not fit and were left out") and one turned on its side (read like the others); none crashes the app |
| 40-lock-restart | The review's photo viewer open and the app lock on; after more than a minute in the background the process is killed (`am kill`), and the task comes back locked: no restored dialog lies above the lock screen (#203); after the PIN the viewer is there again |
| 41-form-pickers | The date picker (a day of the month is picked) and the time picker (12:00, then "No time" again), a custom share (above 1/1 refused, 2/5 says what counts), and with two expenses in the account the swipe from one to the other ("Expense 1 of 2"), which an unsaved edit blocks with a note |
| 42-broken-files | A picture cut off in its data, shared from another app ("Cannot read this file") and chosen from the photo picker ("Cannot read this image"); a ZIP file that is no backup, chosen to restore ("This is not a SlipTrail backup, or it is damaged"); the backup's password switch turned on and off again; the post script shares a file without a content Uri, which the app refuses without a question (its toast is not in the screen dump) |
| 43-report-language | The report's own language: with the app in English, the report of November in German (PDF and the CSV in a ZIP with the German headings and the same values); with the app German, the choice stays German until another is made, and the report of October in English (PDF and CSV), which reads the number format of the app's region, since the flow sets the app to de-DE (1.234,50 EUR; Deutsch chosen in Settings has no region and gives 1,234.50 EUR); the post script reads every file back against the data |
| 44-swiss-german | Deutsch (Schweiz) chosen in Settings (the row lists it next to Deutsch and shows it afterwards): the German words, but "Belegfotos einschliessen" with ss; amounts in the list as 1’234.50 EUR (Android's own de-CH format, with a straight apostrophe on some phones) and dates as 05.11.2026; the PDF report and the CSV in a ZIP follow the app (German words, amounts like 1’234.50 EUR) and are read back against the data (`check-report.py --language de --swiss`); an amount typed with a point is read as one and listed as 1’234.50 EUR; an amount typed with a comma is read as well; the filter says that the largest amount is below the smallest, with ss |
| 45-language-form | The app's language changed while an expense form is open, as Android's own page for the app does it (the post script sets de-DE): the form is still open, now German ("Neue Auslage"), with the merchant and the comment typed before, and it saves with the amount typed before, listed as 12,50 EUR (L2 of the manual tests) |
| 46-german-english-report | German chosen in Settings (the app's locale has a language and no region), the report made in English: PDF and CSV in a ZIP, read back against the data (`check-report.py`, no `--decimal-comma`): English words and months, amounts as 1,234.50 EUR (L4 of the manual tests; flow 43 does it with de-DE, which reads 1.234,50 EUR) |
| 47-camera-pages | The in-app camera on the emulator's (or the phone's) camera: with Multi-page on, two photos are two pages of one receipt on the Pages screen, which move down and up and can be removed, Back asks "Discard these photos?", Add photo opens the camera again and the review reads the pages |
| 48-invoice-pdf | The merchant of a PDF invoice whose logo is a picture and whose text names the customer first: the payee of its Swiss payment slip, marked "Not sure", and without a slip the logo, which the OCR helper reads |
| 49-reimbursements | Tracking reimbursements, switched on from the account's menu: "Paid by" on the form starts with "Me", an expense that the account paid is not named and not owed, the account says what it owes, also after who paid a saved expense is changed, and switched off again nothing about it shows |
| 50-submit-report | Submitting a report: an account where the user pays starts the report screen with "Not submitted yet", asks after saving whether the report was submitted ("No" changes nothing), after "Yes" offers what is still owed as "Owed to me", leaves the submitted expenses out of the next report and asks nothing about a month that has them |
| 51-reimbursements-screen | The Reimbursements screen, opened from the line above the list: a submitted report is rejected (which says what was not resubmitted), set back to open, marked as paid and set back to open again; changing or deleting one of its expenses warns first, and it cannot move to another account |
| 52-not-reimbursed | "Mark as not reimbursed" in the menu of an expense: the form and the list say so, the account no longer owes it, the next report leaves it out and the filter's field "Reimbursement" finds it; taking the mark off once the report was paid says that the expense leaves that report, which then cannot be set back to open |
| 53-hide-reimbursed | "Hide reimbursed expenses", offered when a report is marked as paid and from the Reimbursements screen: the confirmation names the photos, the hidden expenses leave the list and a report of the month unless it includes them, the filter shows them, a form says that the photo was deleted, and a backup and its restore count no photo as missing |
| 54-lock-report | A report saved in the file picker after more than a minute away: the app is locked when the file comes back, and the question whether the report is being submitted comes only after the PIN |
| 55-people | People who pay with their own money, in an account that usually pays itself: one is added from "Paid by", the list, the accounts screen and the Reimbursements screen name who is owed what, the report screen offers "Owed to me" and no "Not submitted yet", Settings lists the people once there is one, one is renamed and, having paid, cannot be deleted, another is deleted, and switched off none of it shows |
| 56-paybacks | Recording paybacks: in a household, a child's expense is paid back in cash by a parent and then from the family account until it is settled, the latest payback is deleted, the way to the screen stays and leads to hiding, and deleting the payback of a hidden expense shows it again; in an employee's account, an expense that a spouse paid is settled in both orders, and marking its report as paid asks who received the money |
| 57-owed-report | The report of what is owed to a person, in a household: the report screen offers "Owed to Mia" and "Owed to me" while each is owed, the PDF and the CSV of Mia's hold only her expenses and their total, under a PDF heading that says "Owed to Mia" (read by the post script), the filter's "Reimbursement" finds what is owed to her, and after paying back neither period is offered |

The report flows restore `maestro/data/report-data.zip`, a format-3 backup of the invented account Demo (99 expenses over four months, five with photos, a CHF and an AED receipt, a split one, umlauts), so that nobody types a month in. `maestro/data/report_data.py` draws it from the schema JSON of version 4 and the invented receipts, and `scripts/check-report.py` reads the same file to say what a report of it must hold. Schema 5 is newer, so every flow that restores it also restores a backup of an older version, which the app migrates.

A flow that must act between two of its steps (wait a minute, take a screenshot, remove the PIN, send a share) ends where the action is due: its post script acts and runs the next part, a flow file in `maestro/parts`, with `run_maestro`. A part never clears the app's data, so the state carries on. The runner's functions for this are `set_pin`, `send_share`, `push_media` and `run_maestro` (see the top of `scripts/maestro-device.sh`).

A flow may change the phone's settings (a PIN, airplane mode, rotation, "Don't keep activities", the camera permission, the clock, dark mode, the font size, the app's language) or remove the OCR helper: the runner puts every one back after the flow, also when it fails, and the settings when the run is interrupted.

Not automated, and why: what the camera sees, that is the live outline, the crop and the reading of a real receipt on a real surface (the emulator's camera shows none, so flow 47 takes photos but reads nothing from them; flow 25 does the permission), the live rate lookup (a flow must not depend on a service; `rates.yml` asks it once a week, step 5 asks it from the phone, and unit tests cover the lookup and the 17:00 rule), the hardware screenshot keys, the list of recent apps, other apps' Share menus, and the second phone. They are the manual tests of Part 2.

### Maintaining the flows

- Selectors are the texts and descriptions the user sees, so a changed string in the app breaks the flows that name it: grep `maestro/` for the old text in the same PR. A text field is tapped by its label.
- A phone's screen can be much smaller than the Pixel 6's (411 × 914 dp) of CI's emulators, so CI runs the coverage build's flows at 360 × 780 dp (`scripts/emulator-small-screen.sh`). A flow scrolls to what may lie below the edge before it taps or checks it (`scrollUntilVisible`; with `centerElement: true` before a tap on an entry in the middle of a list, so that the tap is not on a sliver), and closes the keyboard before it taps a field that the keyboard may cover.
- A system picker opens where it was last used, so a flow never assumes its start: it goes to the file through the picker's side menu (`maestro/subflows/open-downloads.yaml`).
- A pre or post script has to be executable (`chmod +x`, and `git update-index --chmod=+x` on a system that has no such bit); the runner stops when one is not, since it would be skipped without a word. A file that a picker has to list goes through `push_media`, which starts the media scan: after a plain `adb push` the picker shows "No items".
- A message that stays for a few seconds (a snackbar) is waited for with `extendedWaitUntil` before anything that stays on the screen is asserted: a phone's slower screen reads can lose it between two commands. A button or a note that a system or version may not show is tapped with `optional: true`.
- A new flow gets a line in `maestro/durations.txt` once CI has timed it (the "passed" lines of a flows job); until then it counts as 100 seconds.
- The screenshot walks (`maestro/screenshots`) name the app's texts by their resource names and run on a PR only when they change, so a new screen has no picture until a walk takes one, and a walk that a change of the app broke shows in the next release run.
- Prefer a new flow to a new manual test. When a flow cannot be proven (a picker that differs between images), say why here and list the manual test.
- The flows must pass on the emulator (CI) and the phone; avoid waits that only suit one, and use `extendedWaitUntil` with a timeout for anything that reads a photo.
- Troubleshooting: a phone's USB connection may drop for a few seconds and fail the flow that runs (the kernel log, `dmesg -w`, shows "USB disconnect" and a new device): the runner waits for the phone and runs that flow again, up to three times in all; Maestro's driver may need longer to start on a slow emulator (`MAESTRO_DRIVER_STARTUP_TIMEOUT` in milliseconds); an animation scale above 0 makes taps miss (the runner sets them to 0); `--explore` shows what the screen offers.
