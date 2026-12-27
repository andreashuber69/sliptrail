# Test protocol

How SlipTrail is tested and released, from the JVM tests to the checks that only a person with a phone can do. The document has four parts:

1. [Releasing](#part-1-releasing): the steps from a branch that passed CI to a published release, in order.
2. [Manual tests](#part-2-manual-tests): the tests that no flow can do, and the smoke list that the release pair gets.
3. [Setting up](#part-3-setting-up): the computer and the phone.
4. [Reference](#part-4-reference): the levels of testing, the two builds, the flows and what they check, coverage, and the rest.

[`PLAN.md`](PLAN.md) has phase 8, which built this protocol, and its gate G8; [`NOTES.md`](NOTES.md) has what was learned about the tools; [`ENVIRONMENT.md`](ENVIRONMENT.md) says what the cloud sessions can and cannot run. [`WORKFLOWS.md`](WORKFLOWS.md) says when each GitHub workflow runs and what it takes.

## Part 1: Releasing

The steps from a branch that passed CI to a published release. A release is a draft that `release.yml` builds from one commit, tested on the phone, merged, then published. Two kinds of work end in one: a phase (the work PRs are merged into `phase-N`, and the PR `phase-N` into `main` carries the gate's steps as a comment: the gate's test is this part) and small PRs or a stack of them into `main`. The steps are the same for both; step 12 says where they differ.

In this part **you** are the owner, at the computer with the phone attached ([Part 3](#part-3-setting-up) sets both up); an agent can do steps 1, 2, 7 and 15. Every command runs in the checkout of the repository, in a terminal where `TAG` is set to the new version, such as `TAG=v1.4.0`.

| Step | What | Takes |
| --- | --- | --- |
| 1 | Pick the commit and the tag | 5 minutes |
| 2 | Start the release run, which makes the draft | 40 minutes, unattended |
| 3 | Check out the commit, check the phone | 5 minutes |
| 4 | Install the coverage build | 5 minutes |
| 5 | Do the manual tests on the coverage build | 1 to 2 hours |
| 6 | Send the manual coverage | 5 minutes |
| 7 | Check the lines that no test ran | 15 minutes |
| 8 | Run the flows on the release pair, with the live rate and O1 | 1½ hours, unattended, and 15 minutes |
| 9 | Update from the last release (A3) | 15 minutes |
| 10 | Run the smoke list on the release pair | 15 minutes |
| 11 | Record the result | 10 minutes |
| 12 | Merge | |
| 13 | Check that `main` holds the built commit | 2 minutes |
| 14 | Publish the draft | 2 minutes |
| 15 | Record the release in the docs | |

Three orders matter, and the steps name them: the counters are pulled before a test that clears the app's data (step 5), the manual coverage is sent before the flows replace the coverage build (steps 6 and 8), and the screen lock of S2 comes off before the flows run (steps 5 and 8). The flows run on the release pair, not on the coverage build: CI's `maestro` run of the commit has their counters, and the phone adds only those of the manual tests.

### Step 1: Pick the commit and the tag

Everything meant for the release is merged into the branch that is released, and CI is green on its head: `test`, and `maestro` with the flows of both builds (`compat` and `upgrade` run in the release run itself). The branch is `phase-N` for a phase, the top branch of the stack for small PRs, `main` when all of it is merged already. Agents cannot delete a tag or a release and a tag cannot be reused once it is published, so start only when nothing more is meant for it.

```
gh api repos/andreashuber69/sliptrail/releases/latest --jq .tag_name   # the last release; the new tag is the next version
gh api repos/andreashuber69/sliptrail/commits/phase-11 --jq .sha        # the full SHA of the branch to release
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

**You should see** in Actions, `release`, the jobs `previous`, `compat` (the flows on Android 33 and 36), `upgrade` (the update from the last release) and then `release`, which tests, builds and signs both APKs, builds the coverage pair and creates the draft. It takes about 40 minutes (38 for 1.4.0). The draft is titled `$TAG.<run number>`, which is the full version, and holds four APKs: the release pair and the coverage pair.

```
gh api repos/andreashuber69/sliptrail/releases --jq '.[] | select(.tag_name == "'$TAG'") | {name, draft, target_commitish, assets: [.assets[].name]}'
```

**If it fails**: `compat` or `upgrade` is a real finding: read the failing job's log (`gh api repos/andreashuber69/sliptrail/actions/jobs/<id>/logs`; a failed flow ends with the screen it left) and fix it with a PR. A job that failed for a reason outside the repository (Maven Central answering 429, an emulator image that did not download) gets one re-run: `gh api -X POST repos/andreashuber69/sliptrail/actions/runs/<run id>/rerun-failed-jobs`. "$TAG exists already" means the tag is published: take the next one. "Release signing secrets are missing" is the owner's to fix ([`ENVIRONMENT.md`](ENVIRONMENT.md), "Secrets"). A new run for the same tag deletes its draft and makes a new one with a new build number, which is how a fix is released; the phone then holds the old draft's build and steps 4 to 10 start again for what the fix changed.

### Step 3: Check out the commit, check the phone

The flows and scripts that run are the checkout's, so it must be the commit that the draft was built from.

```
SHA=$(gh api repos/andreashuber69/sliptrail/releases --jq '.[] | select(.tag_name == "'$TAG'") | .target_commitish')
git fetch origin && git switch --detach $SHA
adb devices
```

**You should see** one device with the state `device`. Step 4 removes SlipTrail from it; by step 8 it must be pristine (see [The phone](#the-phone-and-the-emulator)): no screen lock, the system language English (United States) and no other receipts or PDFs in the picker. **If not**: `unauthorized` means that the phone has not trusted the computer yet (confirm the prompt on the phone); no device, or two: [Part 3](#part-3-setting-up). Something missing on the computer shows at the first flow; check Part 3's list once before a first run.

### Step 4: Install the coverage build

```
scripts/install-release-apks.sh $TAG coverage --uninstall
```

The script fetches the draft's coverage pair, removes the app and the helper from the phone (and with them their data, and `app/build/coverage`, so that the session starts with no counters) and installs the pair. The flows do not run on this build.

**You should see** `Installed sliptrail-ocr-…-debug.apk` and `Installed sliptrail-…-coverage.apk`. **If not**: "Release $TAG has no APKs of the coverage build" means that `gh` is not signed in to an account with access, or that step 2 has not made the draft; "Connect exactly one device, or set ANDROID_SERIAL" is the phone ([Part 3](#part-3-setting-up)).

### Step 5: Do the manual tests on the coverage build

The coverage build is on the phone now, and it records every test, the ones by hand too. Do the tests of [Part 2](#part-2-manual-tests), in any order but these:

- **Pull the counters before L5**: `scripts/coverage-pull.sh`. L5 clears the app's data, and the counters live in it: whatever the earlier tests counted since the last pull is lost with it.
- **S2 last**, since it needs a screen lock and the runner refuses a phone that has one. Take the lock off again before step 8.

Which tests are in the run: all of Part 2 except A3 (step 9) and O1 (step 8), which need the release pair, the L tests that "Languages" says to skip for this release, S5 and A6 when the phone is not a GrapheneOS one, and R4 on a day on which the ECB publishes no rates (a weekend or a bank holiday). Write each result down as you go ([step 11](#step-11-record-the-result)).

### Step 6: Send the manual coverage

```
scripts/coverage-manual.sh $TAG
```

Do it before step 8: the runner installs the release pair there, which removes the coverage build and with it the counters. The script checks that the phone holds this draft's coverage build, pulls the counters, packs those that the phone wrote after the coverage APK was uploaded and starts `coverage-manual.yml` with them and the draft's commit. The run takes a few minutes; its summary (Actions, `coverage-manual`, the run, Summary) has the table of the flows, the unit tests and the manual tests together, the lines that only the manual tests ran and the lines that no test ran.

**You should see** `Started for commit <SHA>`, a green run, and 0 in the summary's line "Classes of the phone's counters that are of another build". **If not**: "the phone holds build N, but ... is build M" means the tests ran on another build: install the right one with `scripts/install-release-apks.sh $TAG coverage --uninstall` and repeat the tests that matter. "The phone has no counters" means that nothing ran on it. Counters of a draft that a fix has replaced are left out by themselves. The by-hand variant and what the report holds are in [Coverage](#coverage).

### Step 7: Check the lines that no test ran

Read the list of lines that no test ran in the run's summary. Each line is expected or a gap: the expected ones are the isolated PDF renderer (`PdfRenderService`, always listed), the failure paths of the PDF pages, the camera's errors and failed writes, cancellation rethrows, failures of I/O and memory, system callbacks, the rollback of a migration and closing lines that JaCoCo counts apart ("What the numbers mean" in [Coverage](#coverage)). Compare with the last release's list: lines that are new or that a test can reach are gaps. **Open an issue** for each (a flow or a manual test closes it); whether one holds up the release is the owner's to say. An agent can write the comparison: the lines by file with the cause of each, as in the earlier coverage reports.

### Step 8: Run the flows on the release pair

```
scripts/maestro-device.sh --build release --release $TAG
```

The runner fetches the release pair of the draft, replaces the coverage build on the phone with it and runs every flow. About 1½ hours (the sum of `maestro/durations.txt`); leave the phone alone and plugged in, and with no screen lock (take off the one of S2).

**You should see** a line per flow and, last, `0 of N flows failed`, N being the number of flows; the exit status is the number of failed flows. **If a flow fails**, the runner prints the screen it left. Run it alone: `scripts/maestro-device.sh --build release --no-install maestro/flows/<flow>.yaml`. A flow that fails twice in the same place is a real failure: an issue, and the PR that fixes it, then step 2 again (the runner runs a flow again by itself when the phone's USB connection dropped). The other tools it may need and troubleshooting are in [Running the flows](#running-the-flows) and "Maintaining the flows".

Two more checks with the same build, which stays installed:

- **R1, the live rate lookup**, the one flow that asks the service. The phone must be online. `scripts/maestro-device.sh --build release --no-install maestro/rates/live-rate.yaml`. **If it fails** and the post script could not ask the service (api.frankfurter.dev), the service is down, which is not the release's: try again later.
- **O1, how the reports look.** Each flow deletes the files of the one before, and the run above leaves only those of its last flow, so run flows 17, 18 and 19 again, one by one, and look at what each saved ([O1](#reports-o) says what to look for): `scripts/maestro-device.sh --build release --no-install maestro/flows/17-report-pdf.yaml`, then 18 and 19 the same way.

### Step 9: Update from the last release

A3 needs the signed release pair: the update must go from one release to the next, not from the coverage build, which carries another key.

```
PREV=$(gh api repos/andreashuber69/sliptrail/releases/latest --jq .tag_name)
scripts/install-release-apks.sh $PREV release --uninstall    # the last release, over nothing: this deletes the release pair of step 8 and its data
# use it a little: an account, an expense
scripts/install-release-apks.sh $TAG release                 # the update, with the data kept
```

Always `--uninstall` for the last release: the phone holds a newer build, which Android does not downgrade. The script installs with `adb`, which shows no prompt. To see the prompt that A3 expects, do the update as a user would: the APKs are in `build/release-apks/$TAG` (the script fetched them), copy them to the phone and open them there.

**You should see** after the update: the app starts with the account and the expense, and the helper is found (Settings, About: "OCR helper" with a version, not "OCR helper not installed"). **If not**: "Installing ... failed (another key than the installed one?)" means a coverage build is still on the phone, or an APK of another key: use `--uninstall`. Anything lost on the update fails A3; the CI `upgrade` job checks the data on an emulator, this checks the phone's own installer.

### Step 10: Run the smoke list on the release pair

On the release APKs, in the order of [Release smoke list](#release-smoke-list): C1, C3, A1, S1, S2. The smoke tests record no coverage.

### Step 11: Record the result

Comment the result on the PR of the release (the PR `phase-N` into `main`, or the top PR of the stack), as a table:

| ID | Result | Note |
| --- | --- | --- |
| flows (release build) | n of n | |
| R1, the live rate flow | pass or fail | |
| C1 | pass, fail or skipped | what was seen, an issue number |

Add the coverage table (the summary of step 6, of the manual tests and CI together) and the build that was tested (`$TAG.<run number>` and the commit). A failure becomes an issue; a misread becomes a fixture (see AGENTS.md); what is skipped or deferred is written beside the gate in `PLAN.md`. A failure that the release must not carry gets a PR, and the release goes back to step 2.

### Step 12: Merge

Merge with **Create a merge commit**, the only method that `main` allows. A merge commit keeps the commits of the branch, so the commit that was built and tested should be in the history of `main` afterwards, and the tag will point at it: the draft's target stays as it is (step 13 checks it).

The ruleset of `main` requires the branch to be up to date with it. If GitHub says that it is not, `main` has moved on since step 1: rebase the branch (never merge `main` into it) and build a new draft, since the rebase gave its commits new hashes and the draft was built from commits that will not be in `main`: step 2 again with the new SHA, then the steps from 4 on for what changed.

- **A phase**: merge the PR `phase-N` into `main`, after the gate's result is on it. No PR into `phase-N` may be open (AGENTS.md).
- **One PR**: merge it, after the result is on it.
- **A stack of PRs**: the draft was built from the head of the topmost PR that belongs to the release. GitHub merges a stack as a group that starts at the lowest PR that is not merged yet, in one operation, with one merge commit per PR: choose that topmost PR and merge it, and everything below it goes in with it. Do not merge the bottom PR alone first: GitHub then rebases the PRs above it, and the built commit is lost. The PRs above the group, which are not part of the release, are rebased by GitHub afterwards.

### Step 13: Check that `main` holds the built commit

```
git fetch origin && git merge-base --is-ancestor $SHA origin/main && echo "the built commit is in main"
```

**You should see** the line. Go on to step 14.

**If not**, the commits did not keep their hashes (GitHub rebased them, or the branch was rebased after the draft was built). The tag would point at a commit that is not on `main`. Compare what `main` holds with what was built; the two trees must be equal:

```
gh api repos/andreashuber69/sliptrail/git/commits/$SHA --jq .tree.sha
gh api repos/andreashuber69/sliptrail/commits/main --jq .commit.tree.sha
```

If they are equal, `main` holds exactly what was tested: publish in step 14 with the target set to `main`. If they differ, `main` holds something that the draft was not built from: `git diff --stat $SHA origin/main` says what. If it is only docs, treat them as equal; anything else is not what was tested, so do not publish: start again at step 2 with the commit that is in `main` now.

### Step 14: Publish the draft

On GitHub, Releases, the draft, Edit, then **Publish release**. Leave the target as it is, the built commit: publishing creates the tag `$TAG` there. If step 13 had to compare trees, set **Target** to `main` first, right after step 13, so that `main` has not moved.

**You should see** a release titled `$TAG.<run number>` with its four APKs, and the tag on `main`:

```
git fetch --tags origin && git merge-base --is-ancestor $TAG origin/main && echo "$TAG is on main"
```

**If it is not on `main`**, step 13 was skipped or misread, and the tag stays where it is: a published tag is not reused (AGENTS.md).

### Step 15: Record the release in the docs

An agent records the result beside the gate in `PLAN.md` (what passed, what the owner skipped or deferred, the coverage numbers) and the release in NOTES.md ("After 1.0"). For a phase the first docs PR of the next one checks off the gate (AGENTS.md).

## Part 2: Manual tests

### Before you start

Each test has an ID, steps and the expected result. **R** marks the tests of the release smoke list. Use the coverage build for the full run (step 5 of Part 1), the release pair for O1 (step 8), A3 (step 9) and the smoke run (step 10). A test that clears the app's data wipes the coverage counters of the coverage build: pull them first with `scripts/coverage-pull.sh` (L5 says so). Receipts for the tests are invented ones from `maestro/data` (print `cafe.png` or open it on a second screen) and the owner's real ones, which stay on the phone.

**The invented files** are committed in `maestro/data`, so nothing has to be drawn: PDFs `cafe-text.pdf` (one page with a text layer), `cafe-scanned.pdf` (one page that is a picture), `hotel-scanned.pdf` (two pages, pictures), `cafe-12-pages.pdf` (twelve pages; ten is the most), `cafe-turned.pdf` (on its side), `cafe-locked.pdf` (asks for a password) and `cafe-cut-off.pdf` (ends too early), the receipts `cafe.png`, `hotel-1.png`, `hotel-2.png` and `dates.png`, and two files that cannot be used: `cafe-damaged.png` (a picture cut off in its data) and `not-a-backup.zip` (a ZIP file without a manifest). To use one on a phone, push it, tell the media scanner and pick it in the file picker through the side menu, Downloads:

```
adb push maestro/data/cafe-text.pdf /sdcard/Download/
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/cafe-text.pdf
```

A file copied over USB shows too. To draw them anew: `python3 maestro/data/generate.py` (Pillow and the font DejaVu Sans Mono) for the receipts, `cafe-text.pdf`, `cafe-scanned.pdf` and `hotel-scanned.pdf`, and `python3 maestro/data/odd_pdfs.py` (also pypdf and cryptography) for the four odd ones.

#### Capture (C)

| ID | Steps | Expected |
| --- | --- | --- |
| C1 R | Account, Add expense, Scan a receipt (allow the camera permission). Lay a receipt on a darker surface and take the photo. Save | A live outline follows the receipt, the status reads "The photo will be cropped to the outline"; "Hold still: photo 1 of 2", then the review with date, time, total and currency read right; Save puts it in the list |
| C2 | In the live camera switch Multi-page on, take two photos of a two-page bill (Add photo for the second), then Done | The Pages screen shows both ("2 of 10 pages"), Up, Down and Remove work, Back asks "Discard these photos?", the review shows one reading (total from the last page) |
| C3 R | Add expense, Use the camera app, take a photo | The Pages screen follows; Done leads to the review |
| C8 | Scan 15 or more of your own receipts (shops, restaurants, fuel, hotels, trains, foreign currencies, thermal print that has faded, creased ones) in the live camera and keep a note of the fields that needed a correction | Each misread is reported with "Report misread" (masked text, no photo) in an issue, and becomes a fixture and a fix |

#### Rates (R)

| ID | Steps | Expected |
| --- | --- | --- |
| R1 | In a EUR account enter a CHF receipt dated a working day, save (`rates.yml` does so against the service, and step 8 of Part 1 runs that flow on the release pair; by hand on the coverage build it counts the lookup's lines) | The rate is looked up while the app is open ("rate pending" for a moment), the list shows the converted amount; the PDF shows the rate |
| R2 | Airplane mode on, save a CHF receipt (flow 29 does so); leave airplane mode with the app open | Within about a minute the rate fills in and the summary no longer leaves the receipt out |
| R4 | A receipt dated today, before and after 17:00 in Berlin (`rates.yml` does the Sunday), on a day on which the ECB publishes rates: not on a weekend or a bank holiday, where there is nothing to see | Today's rate only from 17:00 Berlin time, also in an app that stayed open past it |

#### Reports (O)

Flows 17 to 19, 23, 33, 43, 44 and 46 make the reports of the demo account (33 and 43 in German as well, 43 and 46 in the language that the app is not in, 44 in Swiss German with its numbers) and check what is in them (text, images and captions of every page, paper, margins, CSV cells, an overwritten file). Flow 37 makes the report of a month of 400 expenses with a large photo each. Flow 17 also checks that a bill of several pages is captioned "#7, page 2 of 3", that the photos follow the table's order, pair up and that the bill with fine print has a page of its own. What stays for a person is how a report looks and a spreadsheet.

| ID | Steps | Expected |
| --- | --- | --- |
| O1 | On the release pair, after the flows of step 8 (the run leaves only the files of its last flow): run flow 17 on its own (`scripts/maestro-device.sh --build release --no-install maestro/flows/17-report-pdf.yaml`) and open `Download/Demo-2026-11.pdf` in a PDF viewer; run flow 18 on its own and open its three PDFs; run flow 19 on its own and open `Demo-2026-11.csv` (comma) and `Demo-2026-10.csv` (semicolon) in your spreadsheet (each flow clears the files of the one before) | The November PDF reads well: nothing overlaps or is cut off, the table's header repeats on page 2, the photos are sharp and in pairs, the bill with fine print is larger on a page of its own, the comment stands under its photo. The Letter and A4 PDFs lay out on their paper, the margins show, the header names the tag. In the spreadsheet umlauts read right, the merchant `=1+1` shows as text, not 2, the share is a decimal and the amounts add up |

#### Backup (B)

That a restore is no backup is a check of every flow that restores the demo account; that a backup of v1.0 is refused with the older-version text is `BackupArchiveTest`'s. Flows 14, 16 and 24 do the plain and the encrypted round trip, the wrong password and a backup picked behind the lock, on the release pair too; B2 keeps what they do not: the strength bars, the message for two passwords that differ, and the time that creating and restoring take on the phone.

| ID | Steps | Expected |
| --- | --- | --- |
| B1 | Create a backup without a password, uninstall nothing, restore it | "Restored" with counts; accounts, expenses, photos, categories, tags and pages are as before |
| B2 | Create an encrypted backup: type "abc", then a long phrase; repeat it wrongly; time the creation and the restore; restore it; try a wrong password; restore a plain backup too | The bars turn red, amber, green and "Weak. …" never blocks; "The passwords differ"; a wrong password says "Wrong password, or the backup is damaged" and changes nothing; the round trip restores the same data |

#### Privacy and security (S)

Flows 20 to 22 and 24 do the screenshot block, the app lock with the phone's PIN, a phone that loses its PIN (S3) and what arrives behind the lock (S4: a share, and a picked backup). What a flow cannot do stays here.

| ID | Steps | Expected |
| --- | --- | --- |
| S1 R | Settings, Block screenshots on; press the phone's screenshot keys on a list and in the photo viewer; open Recents; switch it off | A black picture from the keys, "Can't take screenshot" from the screenshot button in Recents; Recents shows nothing of the app; off, all three work |
| S2 R | Last of the tests of a session: the runner refuses a phone that has a screen lock, so take it off again before the flows of step 8 of Part 1. Settings, App lock on (a screen lock and a fingerprint are needed); with a scan open, then with the photo viewer open, leave for two minutes (it locks after more than one, counted from when Android stops the app) and return; unlock with the fingerprint | The lock screen covers everything, Recents shows nothing; after the unlock the scan or the viewer is as it was. Flow 40 checks the viewer above the lock screen after the phone killed the app (#203); note anything else that shows above it |
| S5 | On GrapheneOS take the Network permission from SlipTrail; scan, save a EUR receipt, make a report | Everything works but the rate lookup, which stays pending; the helper has no network permission at all (the self-test flow) |

#### Apps and the system (A)

| ID | Steps | Expected |
| --- | --- | --- |
| A1 R | From the gallery share three images to SlipTrail at once and pick an account (flows 12 and 38 share one image and one PDF; `am start` cannot send several) | They go to the Pages screen; Recents holds one SlipTrail task (the share's own task with its spinner is not in it), and neither Back nor Recents brings the spinner or the three images back |
| A2 | On Android 15 or later remove the OCR helper (Settings, Remove OCR helper), Add expense, Choose a PDF of your own with selectable text, such as a bill with columns (flow 28 does the invented `cafe-text.pdf`, flows 11 and 39 the other PDFs) | The PDF is read without OCR, and its date and total are right |
| A3 | On the release pair, not the coverage build: install the next release over the two APKs of the one before (step 9 of Part 1; flow 32 does the order of the two) | Android's prompt for installing from a file; the helper is found; nothing is lost on the update |
| A4 | With dark mode and with the largest font, open the lists, forms, the photo viewer and the camera, on a phone (flows 33 to 36 do the clock, the German words and formats, and flow 3 in dark mode and with the largest font) | No text is cut off; status bar icons stay light on the green bars and the camera |
| A5 | The photo viewer: pinch, let go, double tap, swipe between pages, rotate, Close | The photo stays where it was after a pinch (no black screen), zoom resets on rotation, Back closes the viewer |
| A6 | GrapheneOS: hardened malloc and exploit protection as shipped | Scanning, reports and backups work |

#### Languages (L)

The German is written by Claude and read at G11 by the owner, who corrects it in `app/src/main/res/values-de/strings.xml` and `GermanReportTexts.kt`. The terms are in NOTES.md, "Languages (phase 11)". Flows 9, 33, 43, 44, 45 and 46 check on every PR that the words and formats are there, that the report reads back and that a language change keeps an open form; whether the German reads well and fits is for a person, since a clumsy translation or a text cut off at the largest font fails no test.

Run **L1 for the screens with a text that is new or changed** since the last release (`git diff <last release tag> -- app/src/main/res/values/strings.xml app/src/main/res/values-de/strings.xml` names the texts, and the screens that show them are the ones to open), not for every screen every time. **L3, L5, L6 and L7 only when the language or report code changed** (`GermanReportTexts`, `ReportTexts`, `ReportLayout`, `PdfReport`, `AppLocale`, `reportLocale`, the starter categories, `values-de-rCH`): the flows and the unit tests guard them otherwise. L2 and L4 were tests by hand until flows 45 and 46 took them over, so the numbering skips them.

| ID | Steps | Expected |
| --- | --- | --- |
| L1 | In Settings choose Language, Deutsch. Open the screens that show a new or changed text, then once more at the largest font, with the English next to it on a second phone or after switching back. For a first round, or a new language, every screen in turn: accounts, list, form, review with a "Nicht sicher" hint, pages, viewer, search and filter, categories, tags, report, backup, app lock, self-test, Settings | Everything is German and in "du"; nothing is cut off at the largest font; the only English left is the app's name, the self-test's output, the license texts and what a misread report holds; the German reads naturally and uses the terms Konto, Auslage, Beleg, Kategorie, Label, Anteil, Seite, Bericht |
| L3 | With the app in English, make the report of a month with photos in German (Language of the report, Deutsch) as a PDF on A4 and on Letter and as a CSV and a ZIP | The title is "Auslagenabrechnung", the headings, notes under the total, "Seite 1 von 3" and the captions are German and fit; the month is spelled in German, amounts read 1.234,50 EUR, dates stay 2026-11-05; the CSV headings are German, its values have dots |
| L5 | Pull the counters first (`scripts/coverage-pull.sh`). On a phone whose Android language for the app is set before the first start (or after clearing the data), start SlipTrail in German | The starter categories are Essen, Unterkunft, Transport and Sonstiges; the database of an existing install is not touched |
| L6 | Have a category and a tag of your own and make a report in each language | They print as typed in both |
| L7 | In Settings choose Language, Deutsch (Schweiz). Open the screens that have ß in German (the review's hints for a name or an amount, the filter's error, the viewer, the report screen), make a report as a PDF and a CSV, type an amount with a point and with a comma, enter an invalid rate for an expense in another currency, and look at the list | ss instead of ß everywhere (grösster Betrag, Schliessen, Foto vergrössern, Belegfotos einschliessen) and «…» instead of „…“ (the hint for a merchant read differently, "kr" with Swedish words) and the rate hint of a foreign expense with a point ("Eine positive Zahl wie 1.0710"), every other text as in German; amounts read 1’234.50 EUR in the list and the report, both ways of typing are understood; with the app in English, the report in Deutsch (Schweiz) reads the same |

### Release smoke list

On the release APKs of the commit (step 10 of Part 1), in this order, after the flows have passed on them (step 8): **C1, C3, A1, S1, S2.** The flows on the release pair cover what R8 and signing could break in the screens: the helper's binding (the OCR self-test flow), the PDF and CSV writers (flows 17 to 19), the backup's cryptography (flows 14, 16 and 24) and, with `maestro/rates`, the exchange-rate lookup (R1). These five are what no flow can do on a phone: the camera and the camera app, other apps' Share menu with three images, Recents and the hardware screenshot keys, and the fingerprint. A smoke test stays manual even where a flow covers part of it (flows 20, 21 and 40 do the screenshot block and the lock without the keys, Recents and the fingerprint): the flows run on emulators in CI and on the phone before the smoke list, the smoke list on the release APKs by a person.

## Part 3: Setting up

### The computer

A Linux computer, as in CI (Ubuntu 24.04 here): the runner, the flows' scripts and the build are bash and Python 3, and nothing else has been tried. Once per computer; step 3 of Part 1 checks what is needed each time.

1. **The tools of the distribution**, Ubuntu and Debian:

   ```
   sudo apt-get install git curl tar python3 adb openjdk-21-jdk poppler-utils
   ```

   `adb` runs everything the runner does on the device (any other install of the Android platform tools will do, on the `PATH`). The JDK is a full 21 (a JRE is not enough): Maestro needs 17 or later, the Gradle build exactly 21. poppler's `pdftotext`, `pdfinfo` and `pdfimages` serve the flows that read the PDFs the app saved (17, 18, 23, 33, 43): `scripts/check-report.py` stops when one is missing. Python 3 needs only its standard library; `tar` pulls the coverage and `curl` asks the live rate service.
2. **The GitHub CLI**, signed in: install it from <https://cli.github.com>, then `gh auth login`. The runner downloads the APKs of a release, a draft too, with it, and `scripts/coverage-manual.sh` starts a workflow, so the account needs write access to the repository.

   ```
   gh api repos/andreashuber69/sliptrail --jq .permissions.push
   ```

   **You should see** `true`. **If not**, the account cannot start workflows: ask the owner of the repository for write access.
3. **The repository**:

   ```
   git clone https://github.com/andreashuber69/sliptrail.git
   cd sliptrail
   ```
4. **Maestro 2.13.0**, the version that `maestro.yml` downloads:

   ```
   curl -fsSL https://get.maestro.mobile.dev | MAESTRO_VERSION=2.13.0 bash
   ~/.maestro/bin/maestro --version
   ```

   **You should see** `2.13.0`. The runner finds Maestro in `~/.maestro/bin`, so it needs no `PATH` entry.
5. **To build the app yourself as well** (a release only downloads its APKs, so skip this for one): the Android SDK, once, with `scripts/setup-android-sdk.sh`, and a JDK 21 that Gradle finds (it looks in `JAVA_HOME`, the `PATH` and the usual install folders, and downloads none): `./gradlew -q javaToolchains` must list a 21 with `Is JDK: true`. After installing a JDK, run `./gradlew --stop`, since a running daemon keeps the old answer.

A flow that needs a tool the computer lacks fails in its post script, after the app part has passed: when only the flows that read PDFs fail, check poppler first. The invented receipts and PDFs in `maestro/data` are committed, so the flows need nothing to make them; only to draw them anew (`generate.py`, `report_data.py`, `odd_pdfs.py`) takes Pillow, pypdf, cryptography and the DejaVu Sans Mono font (`pip install pillow pypdf cryptography`).

### The phone and the emulator

A **pristine** device is assumed: no SlipTrail data, no other receipts or PDFs in the picker, the system language English (United States) and no screen lock. The runner sets the three animation scales to 0 and "Stay awake" (the screen stays on while the phone is plugged in) for the run and puts them back, and gives the phone the PIN 1234 for the app-lock flows 21 and 22 and removes it after each flow; it refuses a phone that has a screen lock already, so as never to remove one that is not its own. If a run is killed hard (kill -9) the PIN stays: `adb shell locksettings clear --old 1234`.

**The phone**, the dedicated test phone (the default build is arm64-v8a, which the phones run):

1. Turn on developer options (Settings, About phone, tap the build number seven times) and, in them, **USB debugging**.
2. Connect it to the computer with a data cable and allow the computer on the phone ("Allow USB debugging?", and "Always allow from this computer").

   ```
   adb devices
   ```

   **You should see** the phone with the state `device`. **If not**: `unauthorized` means that the prompt on the phone has not been confirmed (unplug, plug in, look at the screen); an empty list is the cable (one for charging only has no data) or USB debugging. With several devices attached, name one: `export ANDROID_SERIAL=<serial from adb devices>`.
3. Make it pristine: remove the app and the helper if they are installed (`adb uninstall app.sliptrail; adb uninstall app.sliptrail.ocr`), set the system language to English (United States), take off the screen lock (in Settings, Security; the menus differ by phone) and remove other receipts and PDFs, which would show in the pickers. The manual test S2 needs a screen lock and a fingerprint: set them for that test, and take the lock off again before the next flow run.
4. Try it with one flow, with the tag of a release (a draft too):

   ```
   scripts/maestro-device.sh --build release --release v1.4.0 maestro/flows/03-expense-by-hand.yaml
   ```

   **You should see** the two apps installed, `passed 03-expense-by-hand` and `0 of 1 flows failed`. Maestro puts its driver app on the phone (`dev.mobile.maestro`) and may ask to allow it. **If not**, the runner says what it lacks (adb, Maestro, a device) or prints the screen the flow left; "Running the flows" and "Maintaining the flows" in Part 4 have the troubleshooting.

**An emulator** instead of a phone, for your own builds only (the APKs of a release are arm64, which it cannot run): an API 35 `google_apis` x86_64 image (`sdkmanager "system-images;android-35;google_apis;x86_64"`, `avdmanager create avd -n sliptrail -k "system-images;android-35;google_apis;x86_64" -d pixel_6`), on a computer with KVM, HAXM or Hyper-V, with 4 GB of RAM and 3 cores or more for it (with less, CI's emulators went offline after 15 minutes). The APKs must contain x86_64: build with `-Pabi=x86_64`. CI does this; the cloud sessions have no KVM and cannot.

## Part 4: Reference

### Levels

| Level | What | Where it runs |
| --- | --- | --- |
| Unit tests | `:core` (parser, money, report model, backup envelope, search, lock rules) and `:app` (DAOs on the JVM, state logic) | `./gradlew test`, on every PR (`test.yml`) |
| Flows | Maestro flows in `maestro/flows`: YAML files that tap through the installed app over adb | An emulator in CI (`maestro.yml`), and any emulator or phone with `scripts/maestro-device.sh` |
| Upgrade | The app of the PR's base updated to the PR's app, with data and a backup of the old build: `maestro/upgrade` | An emulator in CI (`upgrade.yml`), and any emulator or phone (below) |
| Other Android versions | The flows of the release build on Android 33 and 36 (below) | Emulators in CI (`compat.yml`: a PR into `main`, the release run, weekly and by hand) |
| Live rate | Two CHF receipts against what the live service answers: `maestro/rates` (below) | An emulator in CI (`rates.yml`: weekly and by hand, not a check of a PR) |
| Manual tests | The tests of Part 2 that no flow can do: camera, fingerprint, real receipts, the owner's own photos, a spreadsheet, other apps | A phone, by a person |

Maestro runs on the host and sees the app from outside, so the same flow runs unchanged against the coverage build, the release build and any phone. It was chosen over Android's own UI tests (Espresso, Compose test), which give coverage out of the box but are awkward against a minified, signed release APK. The price is that coverage needs help from the build (below).

### Two builds

| Build | What it is | Tested with |
| --- | --- | --- |
| Coverage | `:app:assembleCoverage` with `:ocr:assembleDebug`: the debug build with JaCoCo counters in the classes of `:app` and `:core`, signed with the debug key; the `CoverageProvider` writes the counters to the app's files. The draft release carries this pair too (arm64, the release's version, one debug key), so a phone needs no local build | The manual tests of the full run: the counters of the flows come from CI's `maestro` run of the same commit, which runs them on this build. On a phone the flows run on it only to try a change |
| Release | The two signed APKs of a release (the draft that `release.yml` makes), R8-shrunk | Every flow, the live rate flow and the smoke list of Part 2, on the phone, to see that shrinking and signing broke nothing |

The lines of `PdfRenderService` count as uncovered: it runs in an isolated process that has no file to write counters to, though flows 11, 28, 38 and 39 run it. Neither build installs over the other, since they carry different keys: uninstall both apps first (`scripts/maestro-device.sh` does, and `scripts/install-release-apks.sh TAG coverage|release --uninstall` does for a manual test session: it fetches the pair of a release, a draft too, and installs it; without `--uninstall` it updates what is installed, data kept; with it, the coverage build also deletes `app/build/coverage`, the counters pulled so far). The coverage build has the same application IDs as the release, so a phone holds one of them at a time. Coverage is registered only in the coverage build; the release carries no test code.

### Running the flows

```
./gradlew :app:assembleCoverage :ocr:assembleDebug            # add -Pabi=x86_64 for an emulator
scripts/maestro-device.sh                                      # every flow, coverage build
scripts/maestro-device.sh maestro/flows/03-expense-by-hand.yaml
scripts/maestro-device.sh --release v1.3.0                                                   # the coverage pair of a release, a draft too (needs gh)
scripts/maestro-device.sh --build release --release v1.3.0                                   # its release pair
scripts/maestro-device.sh --apks <folder with the APKs of a release>                         # the same from a folder
scripts/maestro-device.sh --shard 2/8                          # the second of 8 shares of the flows: what one of CI's emulators runs
```

The script uninstalls both apps, installs the build, runs each flow on its own (every flow clears the app's data first), pulls the coverage after each one (coverage build), prints a line per flow, and leaves the JUnit files and Maestro's own output in `build/maestro`. The coverage build is the default, for trying a change; a release is tested with `--build release` (step 8 of Part 1). Its exit status is the number of failed flows. On an emulator it first switches off the dialogs for crashes and not-responding apps, and a flow that fails with the launcher or such a dialog on screen instead of the app (a slow emulator loses the app) is run again, up to three times. After a failed flow it prints the screen it left: one line per element with a text, a description or an id, which is what a flow can tap or assert. `scripts/maestro-device.sh --explore` runs `maestro/explore` instead, small steps that print the screen after each, to find what a new flow can use.

The flows do not depend on each other, so `--shard I/N` lets N devices share them: it runs the Ith of N shares that take about the same time (the flows' durations are in `maestro/durations.txt`), and `scripts/coverage-pull.sh` of each device leaves counters that the report adds up. CI builds the APKs of each build once, in a job of its own, and runs 8 shards of it on 8 emulators as soon as it is built (`SHARDS` in `maestro.yml`); a run takes about 19 minutes, where one emulator needed 50. The checks of a PR are `build (...)`, `flows (<build>, <shard>)` and `coverage`.

A flow that needs files on the device has a `<flow>.pre.sh` beside it; the script runs it first. The files are in `maestro/data` (invented receipts and PDFs, drawn by `generate.py` from `receipts/*.txt`; real receipts never go in).

### The upgrade check

`upgrade.yml` runs for a PR into `main` that changes the app, `:core` or the build, for a PR into another branch that changes the schema or its migrations, and in the release run, where the old build is the last release and the new one the commit to release. It builds the app of the PR's base branch (the old build) and of the PR (the new one) with one key made for the run, and installs the old one next to the PR's OCR helper. `maestro/upgrade/update.yaml` restores the demo account and makes a backup; its post script installs the new build over the old one, as an update, and `update-2.yaml` checks that the account, its 69 expenses of November and the photos are still there, deletes the account and restores the old build's backup into the new build. A schema change without a Room migration, or a changed backup format that the new build cannot read, fails it. A PR that drops the data on purpose (owner's decision, as schema 4 did) gets the label `breaking-upgrade`, which skips the job.

By hand, with any two builds that carry one key (a release's APKs and a build of your own signed with the same key): `NEW_APK=<the new app's APK> scripts/maestro-device.sh --build release --apks <folder with the old app's and the helper's APKs> maestro/upgrade/update.yaml`.

### The live rate check

`rates.yml` is the one test that asks the live service, api.frankfurter.dev, the only host the app talks to; the request carries a date and two currency codes. `maestro/rates/live-rate.yaml` saves two receipts of 100.00 CHF in a EUR account, one dated Friday 2026-11-20 and one the Sunday after; its post script asks the service for the same two days (past rates do not change), works out what 100.00 CHF makes in EUR and runs `live-rate-2.yaml`, which waits for those amounts and their total in the list. The Sunday has no rate of its own: the service answers with the Friday's. A service that is down fails the job for a reason that is not the PR's, so the workflow is not a check of ordinary PRs: it runs once a week, by hand (Actions, rates, Run workflow) and for a PR that changes it. By hand on a phone or emulator that is online: `scripts/maestro-device.sh --build release maestro/rates/live-rate.yaml`.

### Other Android versions

`maestro.yml` tests Android 35. `compat.yml` runs the flows of the release build on 8 emulators each of Android 33, the minimum, and 36, the newest, as a workflow of its own: it is not a check of a PR into a work or phase branch, so that a system picker that differs between versions does not hold up one. It runs for a PR into `main`, in the release run, once a week and by hand (Actions, compat, Run workflow). By hand on a phone, the runner runs the flows on whatever version it finds.

Where the versions differ, the flows cover both: the photo picker of 33 to 35 lists "Photo taken on" frames and counts with the button "Add (N)", that of 36 is a bottom sheet (pulled up first, so that its bar of the chosen images covers nothing) and counts "N photos or videos selected" (flow 26); Android 13 keeps the keyboard open after the currency list, so the flows close it before they scroll the form (29, 30), refuses the screenshot of a window that blocks screenshots instead of returning a black one (20) and takes longer to restore a backup (14, 16). The language flows (33 and 43) set German for the app alone with `app_locale` of the runner (`cmd locale set-app-locales`, Android 13 and later; the runner clears the app's language after every flow) and read the German words as well as the number and date formats; flow 9 chooses the language in Settings. The first run found two bugs of Android 13 in the app, fixed in the same PR (NOTES.md, "How the app works").

### Coverage

How the counters get from the phone into a report. A release sends the phone's counters to CI with step 6 of Part 1; the steps below are the same by hand, and the only way to make a report on your own computer.

1. Install the coverage build and run the flows and/or do the manual tests on it (for a release only the manual tests: the counters of the flows come from CI). Do not clear the app's storage or uninstall it before the next step.
2. `scripts/coverage-pull.sh` pulls the counters (`maestro-device.sh` already does after every flow) into `app/build/coverage/*.exec`. The files from several sessions and devices can lie together: the report adds them up. A test that clears the app's data wipes the counters too (every flow does, and so does a manual test such as L5 that clears it): pull before it; for flows of a manual test (O1) give `maestro-device.sh` `--no-install`, or it installs the build anew.
3. `./gradlew :app:coverageReport` writes `app/build/reports/coverage/html/index.html` and `coverage.xml` (JaCoCo's XML, which IntelliJ, Android Studio, Codecov, SonarQube and most CI tools read). The report covers `:app` and `:core`; generated Room code and the `CoverageProvider` are left out.
4. To add what the unit tests cover, run `./gradlew test` and copy `core/build/jacoco/test.exec` and `app/build/outputs/unit_test_code_coverage/coverageUnitTest/testCoverageUnitTest.exec` into `app/build/coverage/`; `./gradlew :core:jacocoTestReport` reports the first alone.
5. To add what CI counted of the same commit, download the artifact `coverage` of the PR's `maestro` run (the counters of the flows, from 8 emulators, and of the unit tests; from the run's page in Actions, or `gh run download <run id> -n coverage`) and copy its `*.exec` files into `app/build/coverage/`. When it holds no `test.exec` and `testCoverageUnitTest.exec`, the run is older or its `test` run left none: take `unit-test-counters` of that `test` run too. Counters from CI, from a phone and from the unit tests fit one report when they come from builds of one commit and that commit is checked out for the report: JaCoCo matches counters to classes by a checksum of the class file, and the Kotlin compile gives the same classes everywhere (CI's coverage job compiles them again for its report, on another runner than the build that ran the flows, and they match; the version is in no class). Counters of an older commit count only for the classes that did not change since, and the report logs a warning for each class whose counters do not match.

6. To add the manual tests of a phone to what CI counted, run `scripts/coverage-manual.sh TAG` with the tag of the release whose coverage pair is on the phone (a draft too; needs `gh` signed in to an account that may run workflows). It checks that the phone holds that release's coverage build, pulls the counters (step 2), packs those in `app/build/coverage` that the phone wrote after the coverage APK was uploaded (so the ones pulled earlier in the session are added up, while a file of an earlier build or from CI is left out, and it says how many) and starts the workflow `coverage-manual.yml` with them and the commit that `release.yml` built the release from. By hand, for a phone with a build of another commit, start the workflow with the commit that the build was built from and the counters packed into one line of text:

   ```
   gh workflow run coverage-manual.yml -f commit=<full SHA> -f counters="$(scripts/coverage-pack.py app/build/coverage/*.exec)"
   ```

   The run takes a few minutes. It fetches the counters of that commit's `maestro` and `test` runs (CI keeps them for 14 days), adds those of the phone and writes to its summary the table of all of them, the lines that only the manual tests ran, the lines that no test ran (by file and as ranges; those of `PdfRenderService` are always among them; a commit from before the option `--missed` of `scripts/coverage-summary.py` has no list) and how many classes of the phone's counters are of another build; the HTML report is the artifact `coverage-manual`. Only the coverage build records anything, so the flows and the smoke list on the release pair do not count. The report is for the commit given: a class that changed since the phone's build was made counts as not run (a comment above it is enough, since the checksum includes line numbers), which the count of classes of another build shows. The packed text holds the names and checksums of the app's classes that ran and which of their instructions and branches did, and no session, so no host name and no time of the test; it has no receipt text, amounts or file names. The repository is public, and so are a run's inputs and artifacts.

In CI the `coverage` job collects the counters of the coverage build's shards and the unit tests' (`scripts/fetch-artifact.sh` takes `unit-test-counters` from the `test` run of the same commit, which is long done by then; without them the summary says that the report is of the flows alone), prints the table of the run to its summary and keeps the files as an artifact for 14 days; the `test` job of `test.yml` keeps the counters of the unit tests the same way. A PR that changes only docs has no `maestro` run, and so no report. A run that finds the same content passed before (a rebase, the push of a merge) runs no flows and copies the files of that run's `coverage` artifact.

What the numbers mean: the flows exercise the screens and the data layer, the unit tests the parser and the arithmetic, so neither is expected near 100 % alone. A screen that stays at 0 % after the full run, or a branch of the PDF code that no test reaches, is a gap in this protocol, to be closed with a flow or a manual test.

The lines that no test ran in a full run are mostly expected (at G10, 252 of 5,311, 95.3 % covered): `PdfRenderService`, whose counters cannot be pulled and which is always listed; the failure paths of the PDF pages (the renderer dying, timing out or answering nonsense, a failed copy, no text layer on Android 14 and earlier); the live camera's errors and failed writes, and the phone's camera app when no run took a photo with it (C3 on the release pair leaves no trace); cancellation rethrows; failures of I/O and memory; system callbacks such as `OcrConnection`'s; the rollback of a migration; closing lines of constructors, which JaCoCo counts apart; and a few lines left out on purpose. Step 7 of Part 1 looks for the others.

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
| 16-encrypted-backup | A backup with a password, the account deleted, a wrong password is refused and changes nothing, the right one restores everything |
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
| 27-rotation | The phone turned on the Pages screen, the review and the form, and Android destroying the activity when the app is left: the pages, the fields and the comment are still there, and the expense saves |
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
| 44-swiss-german | Deutsch (Schweiz) chosen in Settings (the row lists it next to Deutsch and shows it afterwards): the German words, but "Belegfotos einschliessen" with ss; amounts in the list as 1’234.50 EUR (Android's own de-CH format, with a straight apostrophe on some phones) and dates as 05.11.2026; the PDF report and the CSV in a ZIP follow the app (German words, amounts like 1’234.50 EUR) and are read back against the data (`check-report.py --language de --swiss`); an amount typed with a point is read as one and listed as 1’234.50 EUR |
| 43-report-language | The report's own language: with the app in English, the report of November in German (PDF and the CSV in a ZIP with the German headings and the same values); with the app German, the choice stays German until another is made, and the report of October in English (PDF and CSV), which reads the number format of the app's region, since the flow sets the app to de-DE (1.234,50 EUR; Deutsch chosen in Settings has no region and gives 1,234.50 EUR); the post script reads every file back against the data |
| 45-language-form | The app's language changed while an expense form is open, as Android's own page for the app does it (the post script sets de-DE): the form is still open, now German ("Neue Auslage"), with the merchant and the comment typed before, and it saves with the amount typed before, listed as 12,50 EUR (L2 of the manual tests) |
| 46-german-english-report | German chosen in Settings (the app's locale has a language and no region), the report made in English: PDF and CSV in a ZIP, read back against the data (`check-report.py`, no `--decimal-comma`): English words and months, amounts as 1,234.50 EUR (L4 of the manual tests; flow 43 does it with de-DE, which reads 1.234,50 EUR) |

The report flows restore `maestro/data/report-data.zip`, a format-3 backup of the invented account Demo (99 expenses over four months, five with photos, a CHF and an AED receipt, a split one, umlauts), so that nobody types a month in. `maestro/data/report_data.py` draws it from the schema JSON and the invented receipts, and `scripts/check-report.py` reads the same file to say what a report of it must hold. It restores like a backup of an older version once the schema moves on, which tests that too.

A flow that must act between two of its steps (wait a minute, take a screenshot, remove the PIN, send a share) ends where the action is due: its post script acts and runs the next part, a flow file in `maestro/parts`, with `run_maestro`. A part never clears the app's data, so the state carries on. The runner's functions for this are `set_pin`, `send_share`, `push_media` and `run_maestro` (see the top of `scripts/maestro-device.sh`).

A flow may change the phone's settings (a PIN, airplane mode, rotation, "Don't keep activities", the camera permission, the clock, dark mode, the font size, the app's language) or remove the OCR helper: the runner puts every one back after the flow, also when it fails, and the settings when the run is interrupted.

Not automated, and why: the camera and the live scan (no camera on the emulator, and a real receipt on a real surface is the test), the fingerprint (App lock), the live rate lookup (a flow must not depend on a service; `rates.yml` asks it once a week, and only the rate of today before and after 17:00 Berlin time stays manual), the hardware screenshot keys, the list of recent apps and the photo viewer (it has no text for a flow to find), other apps' Share menus, and the second phone. They are the manual tests of Part 2.

### Maintaining the flows

- Selectors are the texts and descriptions the user sees, so a changed string in the app breaks the flows that name it: grep `maestro/` for the old text in the same PR. A text field is tapped by its label.
- A system picker opens where it was last used, so a flow never assumes its start: it goes to the file through the picker's side menu (`maestro/subflows/open-downloads.yaml`).
- A pre or post script has to be executable (`chmod +x`, and `git update-index --chmod=+x` on a system that has no such bit); the runner stops when one is not, since it would be skipped without a word. A file that a picker has to list goes through `push_media`, which starts the media scan: after a plain `adb push` the picker shows "No items".
- A message that stays for a few seconds (a snackbar) is waited for with `extendedWaitUntil` before anything that stays on the screen is asserted: a phone's slower screen reads can lose it between two commands. A button or a note that a system or version may not show is tapped with `optional: true`.
- A new flow gets a line in `maestro/durations.txt` once CI has timed it (the "passed" lines of a flows job); until then it counts as 100 seconds.
- Prefer a new flow to a new manual test. When a flow cannot be proven (a picker that differs between images), say why here and list the manual test.
- The flows must pass on the emulator (CI) and the phone; avoid waits that only suit one, and use `extendedWaitUntil` with a timeout for anything that reads a photo.
- Troubleshooting: a phone's USB connection may drop for a few seconds and fail the flow that runs (the kernel log, `dmesg -w`, shows "USB disconnect" and a new device): the runner waits for the phone and runs that flow again, up to three times in all; Maestro's driver may need longer to start on a slow emulator (`MAESTRO_DRIVER_STARTUP_TIMEOUT` in milliseconds); an animation scale above 0 makes taps miss (the runner sets them to 0); `--explore` shows what the screen offers.
