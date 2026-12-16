# Receipt app: build plan for a coordinating Claude instance

Dec 4, 2026 · @Andreas

## Summary

The project in Claude Code built the app in phases 0 to 5: its coordinator (Opus 5.5) started threads that wrote the code, mostly on Sonnet 5.5, and the owner tested on the phone at each gate. Version 1.0.0 was published on 2026-12-13. This plan is the record of that build; since 1.0, work goes as small PRs straight into `main` without rows here (see [`NOTES.md`](NOTES.md), "After 1.0").

The app:

- Scans a paper receipt and reads date, time, total and currency on the phone, with ML Kit's bundled text recognition.
- Asks which account the expense belongs to; every account has its own currency.
- Converts foreign amounts with the ECB reference rate for the receipt date; you can override the rate per receipt.
- Keeps an optional comment per receipt.
- Exports one account's expenses for a month, a year or a custom period as a PDF: a chronological table with totals, then the receipt photos.
- Stores everything on the phone, with ZIP backup and restore.

| Decision | Choice |
| --- | --- |
| Text recognition | ML Kit bundled model in a separate OCR helper app without the INTERNET permission; the planned isolated process of the app failed at G0 (see [`NOTES.md`](NOTES.md)) |
| Network use | Only the main app goes online, and only to fetch exchange rates from Frankfurter |
| Distribution | Sideloaded APK for you on GrapheneOS; no store listing, no translations |
| Receipts | Any ISO currency (package 2.6; the plan began with the euro area plus CHF, GBP, PLN, CZK, HUF, RON, SEK, NOK, DKK and ISK); Latin script only, so Greek and Cyrillic receipts are out of scope |
| Reports | One account per report, receipt photos appended, switchable per export |
| Stack | Kotlin, Jetpack Compose, Room, Android's built-in PDF renderer; no WorkManager and no background work; minSdk 33, since every Pixel that GrapheneOS supports runs a newer Android |
| Repository | `andreashuber69/sliptrail`, public since 2026-12-16; Claude works as `andreashuber69-agents` with write access, and only you merge into `main` |
| App identity | Display name SlipTrail (helper: SlipTrail OCR), chosen by the owner on 2026-12-12; application ID `app.sliptrail` (helper `app.sliptrail.ocr`) since package 5.1, the last change before 1.0; the test builds before it used `ledger.receipt` |

## What you provide, and when

Your part is about 30 minutes of setup, one pasted prompt per phase, and 2–4 hours of phone testing spread over the gates. Everything else runs without you unless the coordinator stops to ask.

### Before and during Phase 0 (once)

- [ ] Set up the project: in Project settings → General, choose Opus 5.5 for the coordinator and Sonnet 5.5 at Extra for threads; paste the brief from the kickoff section into Memory → Project instructions.

  The coordinator's effort is fixed by design; effort applies to threads, which do the actual work.
- [ ] Open the build hosts: in the project's environment, keep network access Limited with Allow package managers checked, and add `dl.google.com` under Allowed domains.

  The default list already covers Maven Central, Google Maven and the Gradle hosts; the Android SDK downloads from `dl.google.com`. Threads use this list, not Settings → Capabilities.
- [x] Create the repo and give Claude access.

  Done: `andreashuber69/sliptrail` (private, created as `receipt-ledger`), `andreashuber69-agents` as collaborator with write access, the Claude GitHub app installed from `andreashuber69` on this repo only, and Claude connected to GitHub as the agent account.
- [x] Choose the display name (SlipTrail, 2026-12-12) and the final application ID (`app.sliptrail`, 2026-12-12; the domain sliptrail.app is being reserved).

  The ID is fixed from the first real install; package 5.1 moves the test builds from `ledger.receipt` to `app.sliptrail` before 1.0, and the new ID installs as a separate app. The display name can change any time without a reinstall.
- [ ] During Phase 0, create the signing key and add it as four repo secrets; the coordinator posts the exact commands.

  A stable key lets each new APK install over the previous one. Keep a copy of the keystore outside the repo.
- [ ] Optional: install Obtainium on the phone and point it at the repo's releases.

  It installs new versions from GitHub releases; a private repo needs a read-only GitHub token.

### At the start of each phase

- [ ] Note your weekly usage in Settings → Usage; Project settings → Usage also shows what each thread used.
- [ ] Send the phase's kickoff message in the receipt-ledger project conversation.

### At each gate

| Gate | What you do | Your time |
| --- | --- | --- |
| G0, end of Phase 0 | Install the test APK, run the isolation self-test, comment the result on the phase PR | 15 min |
| G1, end of Phase 1 | Create your accounts, scan 15–20 real receipts in several currencies, file misreads with the in-app export | 45–60 min |
| G2, end of Phase 2 | Export monthly, yearly and custom-period PDFs with and without photos; test backup and restore | 30 min |
| G3, each hardening round (2–4) | Install the new release, rescan problem receipts, file new issues or close fixed ones | 15–30 min |
| G4, end of Phase 4 | Before installing, clear the app's storage (App info → Storage → Clear storage), because the new database drops the old expenses but keeps their photos. Install the release, give receipts a share and check the list and the PDF totals, back up and restore, rescan the Wise receipt of issue #28 | 20–30 min |
| G5, end of Phase 5 (release candidate) | Remove the old SlipTrail and OCR helper (the ID has changed), install the two APKs of the v1.0.0 draft release and go through the app once on that release build: scan (live, camera app, photo picker), edit, move and copy, share, delete an account, settings, PDF with its letter spacing (4.20) and, in a report of more than one page, the table header repeated on page 2 (deferred since G2), back after Home (4.21), backup and restore, the Wise receipt of issue #28 | 45–60 min |
| Done | Merge the final PR into `main`, then publish the v1.0.0 draft release (Edit, then Publish release); its tag is created at the commit that was built | 5 min |

Keep GrapheneOS's Network permission on for the main app, which needs it for exchange rates. The OCR process can't use the network either way.

## Roles, models and effort

The project's coordinator runs on Opus 5.5 at a fixed effort, which suits its job: it routes work, tracks threads and merges. Threads do the heavy lifting and default to Sonnet 5.5 at Extra, the level Anthropic designs for long-running coding work ([effort guide](https://support.claude.com/en/articles/8664678-change-the-model-effort-and-thinking-settings)). Where the table says Opus, the coordinator asks for it in the thread's task; Sonnet uses noticeably less of your quota ([model guide](https://support.claude.com/en/articles/14552983-models-usage-and-limits-in-claude-code)).

| Work | Model | Effort | Why |
| --- | --- | --- | --- |
| Coordination: plan the phase, start threads, merge PRs, release, write test notes | Opus 5.5, project coordinator | Fixed | Routing and tracking; the code is written in threads |
| Review of risky PRs: OCR service, parser, database schema | Opus 5.5 thread | Extra | Fresh eyes on the code that matters most |
| OCR isolation spike and helper-app fallback | Opus 5.5 thread | Extra | ML Kit in Android's process sandbox is untested ground |
| Receipt parser design and first version | Opus 5.5 thread | Extra | The hardest logic in the app |
| Everything else: scaffolding, CI, data layer, screens, capture, rates, PDF, backup, debug export | Sonnet 5.5 thread | Extra | Standard Android work |
| Parser fixes from issues | Sonnet 5.5 thread | Extra | A fixture plus a targeted fix; structural changes go to Opus |
| Escalation after two failed attempts | Opus 5.5 thread | Extra, or Max via the thread's model picker | One more try, then ask you |

### Delegation rules

- The repo owner asks for this split: each thread's task names its model from the table; otherwise threads use the project default.
- One work package per thread, each on its own branch. Threads are whole cloud sessions and may still use subagents for side tasks.
- Run at most three threads at once. Packages that touch shared files (Gradle files, navigation, database schema) run one after another.
- A thread ends with its PR link, a summary of at most ten lines, the test result and open questions; no file dumps or full build logs.
- New work goes to a fresh thread rather than one that has sat idle, which would re-read its whole conversation.

## Repository setup and conventions

The repo's `AGENTS.md` carries these rules, so the coordinator and every thread work the same way. Phase 0 writes it; later changes go through a phase PR.

Next to it, a one-line `CLAUDE.md` holds just `@AGENTS.md`, because some Claude sessions can't read `AGENTS.md` directly.

### Layout

- `:core`: pure Kotlin/JVM, no Android. Receipt parser, currency detection, money and rate arithmetic, report model. Its tests run in seconds without the Android SDK.
- `:app`: Android. Compose UI, Room, PDF rendering, backup.
- `:ocr`, `:ocr-api`: the OCR helper app without the INTERNET permission (package 0.3), and the AIDL interface it shares with `:app`.
- `docs/PLAN.md`: this plan plus a status checklist. From Phase 0 on, the repo copy is the source of truth.
- `scripts/setup-android-sdk.sh`: installs the Android SDK in a fresh workspace; every new session runs it once.
- `.github/workflows/`: unit tests on every PR; a signed release APK for every `v0.*` tag, or when the release workflow is started by hand (from v1.0.0 as a draft release).
- `.github/ISSUE_TEMPLATE/misread.md`: the misread report that the app's debug export fills in.

### Stack and code

- Kotlin, Jetpack Compose with Material 3, Room; dependencies wired by hand, no Hilt. No WorkManager and no background work: missing exchange rates are fetched only while the app is open.
- minSdk 33; every Pixel that GrapheneOS supports runs a newer Android.
- Money as `Long` minor units plus an ISO currency code; exchange rates as `BigDecimal`.
- Few dependencies; each new one is justified in its PR.
- Code and config stay short; no settings that only restate a default.

### Git and PRs

- Branches: `main` ← `phase-N` ← `wp/<id>-<slug>`. Subagents open PRs into `phase-N`, the coordinator merges them, and you merge `phase-N` into `main` after the gate.
- Commits as small as possible, with Conventional Commits prefixes (`feat:`, `fix:`, `refactor:`, `test:`, `docs:`, `build:`, `ci:`, `chore:`).
- Formatting, comments, docs and behaviour-neutral refactors go in commits of their own, separate from functional changes.
- Merge with rebase or merge commits, never squash, so the small commits survive.
- PR descriptions are a short summary; nothing the diff already shows.
- Nobody pushes to `main` or force-pushes a shared branch.

The default branch is `main`. The empty repo still shows `develop`, so Phase 0 pushes `main` first; afterwards you check the default branch in the repo's settings and switch it to `main` if needed.

### Privacy

- The only network request is the exchange-rate lookup (a date and currency codes). No analytics, crash reporting or other SDKs.
- ML Kit runs only in the OCR helper app, which has no INTERNET permission.
- Real receipt photos are never committed. Test fixtures hold text only, with names and long digit runs masked.

### Commands

- `./gradlew :core:test` for parser work; `./gradlew test assembleDebug` before every PR.
- Build output is trimmed to the errors before it goes into a conversation.

## Phases, work packages and test gates

Four phases, each ending in a release and a phone test; a phase starts only after you've reported on the previous gate. Phase 1 is the largest, and Phase 3 repeats until your receipts read reliably.

&#91;embedded content: phase roadmap · 4 phases, 4 gates\]

Only G0 can change the plan's shape: if ML Kit won't run isolated, package 0.3 adds the helper app before Phase 1 starts.

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 0.1 | Repo skeleton: Gradle modules, `AGENTS.md`, `docs/PLAN.md`, SDK script, CI with unit tests and signed releases | Sonnet, Extra | An empty app builds in CI and the test job is green |
| 0.2 | OCR isolation spike: ML Kit in an `isolatedProcess` service, image passed as a file descriptor, self-test screen | Opus, Extra | The test APK shows OCR text for a bundled sample and a picked photo, plus a failed connection attempt from the OCR process |
| 0.3 | Only if G0 fails: OCR helper app without the INTERNET permission, its service behind a signature permission | Opus, Extra | The same self-test passes with the helper |
| 1.1 | Data layer: accounts, expenses and cached rates in Room, with repositories | Sonnet, Extra | DAO tests green |
| 1.2 | Screens: accounts, expense list grouped by month, expense detail and edit | Sonnet, Extra | Builds; the manual flows are listed in the PR |
| 1.3 | Capture and review: system camera or photo picker, downscaling, OCR call, review screen with account picker | Sonnet, Extra | A scanned receipt saves with every field editable |
| 1.4 | Receipt parser v1 in `:core`: date, time, total and currency, each with confidence and evidence | Opus, Extra | 40+ synthetic fixtures across the target countries pass |
| 1.5 | Exchange rates: Frankfurter's ECB rate for the receipt date, cache, retry when offline, manual override | Sonnet, Extra | Tests against a fake server pass; an offline save shows "rate pending" |
| 1.6 | Debug export: recognized text as a masked misread report, plus the issue template | Sonnet, Extra | The export pastes cleanly into a new issue |
| 2.1 | PDF report: account and period picker (month, year, custom), table with original amount, rate and converted amount, totals, page numbers, photos appended | Sonnet, Extra | Sample PDFs are attached to the PR; a year with photos stays a manageable size |
| 2.2 | Backup and restore: ZIP of database and photos through the system file picker | Sonnet, Extra | A round trip restores identical data |
| 2.3 | Parser fixes from G1 issues | Sonnet, Extra | Every issue has a passing fixture |
| 2.4 | Live scan: in-app camera (CameraX) with a live receipt outline; the photo is cropped to it and straightened; the camera app and photo picker stay; every photo is turned to read top to bottom | Sonnet, Extra | On the phone the outline follows the receipt and the crop reads as well as an uncropped photo |
| 2.5 | Release workflow that an agent can start by hand with a tag and a commit, because agents cannot push tags | Sonnet, Extra | A hand-started run publishes the release and its tag |
| 2.6 | Any ISO currency: a searchable currency picker for accounts and receipts, ISO codes in the parser; currencies without an ECB rate use a typed rate | Sonnet, Extra | A receipt in a currency without an ECB rate saves with a typed rate; parser fixtures for extra codes pass |
| 2.7 | Date choice: no date after today, the latest of several dates wins, and the review screen offers the other dates found | Sonnet, Extra | A receipt with several dates reads the latest and one tap picks another |
| 3.1 | Cut-off year: a date whose year lacks its last digit (OCR "28-11-202", issue #34) reads as the latest matching year up to today, with LOW confidence and the reason "the year may be cut off" | Sonnet, Extra; Opus reviews the parser diff | The fixture from issue #34 reads 2026-11-28 with LOW confidence; all other fixtures still pass |
| 3.2 | PDF page per large receipt: a receipt whose text would print under about 9 pt in the two-per-page layout gets a page of its own, judged from the saved OCR line boxes (character-weighted low percentile, so fine print does not trigger it), photo at about 150 dpi, a fallback for photos without OCR lines | Sonnet, Extra | The A4 bill from G2 (#13) gets its own page, ordinary receipts still pair up, the size rule has unit tests |
| 3.3 | Paper format A4 or Letter on the report screen, Letter by default where CLDR lists it as the usual paper (US, CA, MX, PH, CL, CO, VE, GT, CR, PA, SV, NI, BZ, PR) (low priority) | Sonnet, Extra | A Letter report lays out on Letter pages; A4 reports are unchanged |
| 3.4 | Remove OCR helper: a menu entry on the accounts screen opens Android's uninstall prompt for the helper app (permission `REQUEST_DELETE_PACKAGES`, approved by the owner), shown only while the helper is installed, with a dialog that says scanning stops without it | Sonnet, Extra | With the helper installed the entry opens the prompt and disappears once the helper is gone |
| 3.x | Hardening round: triage new issues, fix, release | Sonnet, Extra | A round ends with no new misreads from you |
| 4.1 | Receipt share: each expense has a share of its receipt, 1/1 by default, presets 1/2, 1/3, 2/3, 1/4, 3/4 and a custom fraction (numerator and denominator, not a float); the PDF report counts only the share in the totals, shows the full receipt total next to it and still includes the photo; the database schema changes without a migration (the owner agreed that old data is dropped) and the backup format carries the share and refuses older backups | Sonnet, Extra; Opus reviews the schema and backup | A share of 1/3 on a receipt shows in the list and the report total counts a third of it; a backup round trip keeps the share |
| 4.2 | Parser fixes from G3 and later misreads, starting with issue #28 (Wise transfer confirmation: the largest amount rule did not apply, and the receipt currency should be pickable from the currencies found) | Sonnet, Extra; Opus reviews the parser diff | Every issue has a passing fixture |
| 4.3 | Fixes from the November report check: a decimal read with a space ("8. 40") and EFT-POS as a card word (#52), a time whose last digit OCR read as a letter or slash (#55, #56), and the full-page PDF rule firing on ordinary till slips, threshold from 9 pt to 6.5 pt (#53); #54 (a leading 1 lost by OCR in the date and time) is checked for what the text can still tell | Sonnet, Extra; Opus reviews the parser diff | Every issue with a fixture passes and all earlier fixtures read as before; a November report has one page per two slips again, and the A4 bills still get their own page |
| 5.1 | App ID and icon: application ID `app.sliptrail` (helper `app.sliptrail.ocr`, signature permission `app.sliptrail.permission.OCR`, with the AIDL constants and the manifest query), the Kotlin packages, namespaces and the Room schema folder renamed to match in a commit of their own, the adaptive icon 2a (green `#14573D` background, white slip, amber scan frame, with a monochrome layer for themed icons) for the app, and the same background with a badge for the helper, and the identity text in `AGENTS.md` and this plan | Opus, Extra (the permission and binding lines are the OCR service's); the package rename is mechanical | Both debug APKs build and the tests pass; nothing but history and the old schema files still says `ledger.receipt`; the phone test shows the helper binding, a scan and the icon |
| 5.2 | Scan record (#78): each scanned expense stores its scan time, the app version (name and code) and the number of photos taken with the one kept; manual expenses and their copies leave them empty, copies of scans keep them; the misread report header shows the stored values instead of the installed version. Schema version 3 without a migration, because the new application ID starts with no database and old backups need no upgrade before 1.0 (owner, 2026-12-12); restore keeps refusing a backup of another schema | Opus, Extra (schema) | `3.json` is committed; a scan stores the fields and the misread report shows them; a manual expense stores none; a backup round trip keeps them |
| 5.3 | Move or copy an expense, and no account pickers (#74): the account is a label on the review screen, the add form and the report screen; the review screen after a scan has Save and Discard (Discard asks first); a saved expense has Save (greyed while nothing changed) and a ⋮ menu with Copy, Move and Delete, Copy and Move greyed while there are unsaved changes; a copy gets its own photo file; the rate is looked up again only when the target account's currency differs | Sonnet, Extra | A moved expense is in the other account, a copy opens with its own photo file, deleting one leaves the other's photo; unit tests cover the rate rule and the unchanged check |
| 5.4 | Delete an account that still has expenses (#77): the confirmation names the account and the number of its expenses; the expenses and the account go in one transaction, the photo files afterwards; no schema change | Sonnet, Extra | An account with expenses is deleted after the confirmation, its photo files are gone, the other accounts are untouched; DAO tests cover the count and the delete |
| 5.5 | Settings page and report options (#75): one entry on the accounts screen opens Settings with Photos per scan, Backup and restore, Remove OCR helper (only while it is installed), OCR self-test and About (app and helper version, the libraries' open-source licences as a fixed list, ML Kit named under Google's terms); the report screen keeps its options and remembers them, with margins for left and right and for top and bottom, 1 in on Letter and 25 mm on A4 by default; no report language, which waits for a second language (#76) | Sonnet, Extra | Every item that was in the accounts menu or the top bar is reachable from Settings and works as before; a report lays out with the chosen margins and the footer stays inside the bottom margin; no new dependency or permission |
| 5.6 | Brand colours: a Material 3 colour scheme from the icon's green, in place of the system's dynamic colours, for light and dark as the system selects, so that the floating buttons, the top bar and the chips take the brand colour; the colours are fixed values, no runtime dependency | Sonnet, Extra | Text and icons on the brand colours have a computed contrast of at least 4.5:1 in both themes (the PR lists the ratios); the look is checked on the phone at G5 |
| 5.7 | R8 for release builds: shrinking and resource shrinking for the app and the helper, without renaming classes so that the helper's error reports stay readable, with keep rules only for what breaks; the test workflow also builds the release variant, so R8 errors show in the PR and not at release time | Sonnet, Extra | `assembleRelease` passes in CI; the PR lists the flows to try on a release APK (G5) |
| 5.8 | Draft releases from v1.0.0: the release workflow turns a `v1.*` or later tag into a draft release with both APKs, the tag created only when the owner publishes the draft, at the built commit; `v0.*` stay pre-releases; a new run for a tag that has a draft replaces that draft; `AGENTS.md` says so | Sonnet, Extra | A run for `v1.0.0` on the phase head leaves a draft with both APKs and no tag; a second run replaces the draft; a `v0.*` run still publishes a pre-release |
| 5.9 | README with the install steps for both APKs: what the app is and does with the network, installing the app and the OCR helper from a release (same key, either order, Android's prompt for installing from a file, the camera permission), updating, building from the source, and a licence section: free software under the GNU GPL, version 3 or any later version, with the ML Kit linking exception and a pointer to `LICENSE` and `LICENSE-EXCEPTION` | Sonnet, Extra | A person with a phone and the release page can install and start scanning; the README names the licence |
| 5.10 | R8 fix found at G5: ML Kit creates its component registrars by name from the manifest, R8's full mode removed their constructors, no text recognizer was registered and every scan failed in the helper; a keep rule for the constructors, and a check of the helper's release APK in `test.yml` and `release.yml` that fails when a registrar has no constructor | Sonnet, Extra | `scripts/check-ocr-apk.sh` fails on the v1.0.0 draft's `ocr-release.apk` and passes on the rebuilt one; the OCR self-test passes on the phone |
| 5.11 | G5 fix: a report or backup saved over an existing file of the same name was a mix of the old and the new file, because the output stream was opened without truncating; open it with `"wt"` | Sonnet, Extra | Replacing a longer report with a shorter one gives a clean PDF; a backup replacing a longer one restores |
| 5.12 | G5 fix: the table columns are tighter, so the note column is about twice as wide at the usual margins (Date 78 pt, Amount 66 pt, In CHF 66 pt, Rate and Share closer together) | Sonnet, Extra | The December report at the default margin shows a note in one or two lines; a long amount is still readable |
| 5.13 | G5 fix: the status bar icons were dark on the black camera in light mode (the top bar effect restored the system colour there); a static light-icons theme attribute replaces it, and the OCR self-test gets a top bar and back arrow | Sonnet, Extra | In light mode the clock and icons are light on the camera and on every green bar, including the self-test |
| 5.14 | G5 fix: the form of an expense entered by hand has a Discard button like a scan has, greyed out until something is entered, with a confirmation | Sonnet, Extra | New expense: Discard is grey on the empty form, active after typing an amount or note or changing the date, and asks before leaving |
| 5.15 | G5 fix (owner, 2026-12-13): filled buttons and the selected share chip are the icon's green in light and dark, as the top bar and the floating button are; the lighter green stays for small text and outlines in dark mode | Sonnet, Extra | Dark mode: Take photo, Create PDF, Create backup and the selected share chip are the dark green, with a light outline on the chip; light mode looks as before |
| 5.16 | G5 change (owner, 2026-12-13): Copy to another account saves the copy at once and returns to the list with a "Copied to <account>" note instead of opening the copy; Move is unchanged | Sonnet, Extra | Copy an expense: the list shows the note, the account list of the target has the copy with its own photo |
| 5.17 | G5 change (owner, 2026-12-13): a receipt's time is rounded to the nearest minute (23:50:53 is 23:51; the last minute of the day stays) and the latest of several times wins, as the latest date does; the Wise confirmation's two times, 23:50:44 and 23:50:53, are one HIGH time; known limits: 14:37:29 and 14:37:31 round to different minutes, and a later printed time on its own row (reprint, delivery) is offered as the default, LOW | Opus review (parser), Sonnet | The Wise receipt reads 23:51 without a doubt; a slip with an order time and a later payment time takes the payment time |
| 5.18 | G5 retest (owner, 2026-12-13): the Discard button is gone (5.14 added it for new expenses, the scan review had it); the back arrow, now on the scan review too, and the system Back are the one way to say never mind, and they ask first when something would be lost: "Discard this scan?", "Discard this expense?" (new expense with something entered), "Discard changes?" (saved expense with edits); with nothing to lose they leave at once | Sonnet, Extra | Scan review: arrow and Save only, Back asks. New expense: type an amount, Back asks; empty, Back leaves. Saved expense: change the comment, Back asks; unchanged, Back leaves |
| 5.19 | G5 retest (owner, 2026-12-13): the primary container is the icon's green with white text in light and dark, so standard controls that use it (a time picker's selected hour, the floating button) follow the brand; the top bar, BrandButton and BrandFilterChip read it instead of repeating the colours, and BrandFab goes | Sonnet, Extra | Time picker: the selected hour is white on dark green in both modes; the floating buttons, bars, buttons and the chip look as before |

- G0 passes: the app stays one APK. ML Kit fails in the isolated process: package 0.3, then G0 again.
- Gate results arrive as PR comments and issues; each phase's coordinator reads them before anything else.

## Coordinator operating rules

The coordinator runs one phase at a time in the project conversation and stops at that phase's gate. Its loop:

1. Check through a first thread that the repo is reachable, the build hosts respond, and the thread has push but not admin rights on the repo (it should work as andreashuber69-agents). Anything wrong: stop and tell the user.
2. Read what came in since the last phase: gate comments on the previous phase PR and new issues.
3. Have `phase-N` created from `main` and this phase's checklist in `docs/PLAN.md` marked as started.
4. Start threads for the phase's work packages, in dependency order and at most three at a time, each told its model, branch and check.
5. Have an Opus thread review the risky PRs (OCR service, parser, database schema); check the rest by diff. Send fixes back to the thread, or merge into `phase-N`.
6. Build and test `phase-N`, release the pre-release `v0.N.0` (see `AGENTS.md`), and open the PR `phase-N` → `main`.
7. Post the gate's test steps on that PR, tick the plan's checklist, and stop.

### Thread task

Every thread starts from the project instructions, so its task only adds:

- Work package ID, goal and model; the plan sections to read.
- Branch name, target branch and the exact check that must pass.
- Limits: stay inside the package's scope; no new dependency without a reason in the PR.

### Stop and ask the user when

- A choice can't be undone or changes scope: the application ID, a new permission, a non-open-source dependency, another rate source.
- A work package failed twice, the second time in an Opus thread.
- A gate result is missing or unclear.

### Never

- Push to `main`, force-push a shared branch, or merge the phase PR into `main`.
- Add network requests, analytics or SDKs beyond the exchange-rate lookup.
- Commit real receipt photos or unmasked receipt text.

## Kickoff message and project instructions

Each phase starts with this message in the receipt-ledger project conversation, with the phase number filled in:

```
Run Phase <N> of docs/PLAN.md following its coordinator rules. I explicitly ask you to start one thread per work package with the model the plan lists. Stop at the phase's gate.
```

For Phase 0, export this doc as Markdown, attach it to the message or add it to the project's files, and add: "This is the plan; have the first thread commit it as docs/PLAN.md." Edit this doc before Phase 0; after that, change the plan in the repo.

The project instructions, pasted once into Project settings → Memory → Project instructions, reach the coordinator and every new thread:

```
This project builds SlipTrail, a personal Android receipt-scanning app, in andreashuber69/sliptrail. The plan is docs/PLAN.md and the rules are AGENTS.md; read both before any work. Until Phase 0 has committed them, the plan is the Markdown file the owner gave with the Phase 0 kickoff.

- Each phase runs on branch phase-N from main. Threads branch from phase-N as wp/<id>-<slug> and open a PR into phase-N. Never push to main, force-push a shared branch, or merge into main.
- Use Opus 5.5 for work packages 0.2, 0.3 and 1.4, for reviews of the OCR service, parser and database schema, and for escalations; Sonnet 5.5 for everything else.
- Commits as small as possible, with Conventional Commits prefixes; formatting, comments, docs and behaviour-neutral refactors in separate commits. PR descriptions are a short summary only. Merge with rebase or merge commits, never squash.
- Before calling work done, run ./gradlew test assembleDebug (./gradlew :core:test for parser-only work) and paste only the summary lines.
- If something you need is missing, such as a blocked host, a secret or repo access, say exactly what in your first message and stop. Don't substitute, mock or guess.
- The app's only network request is the exchange-rate lookup. No analytics or other SDKs. Never commit real receipt photos or unmasked receipt text.
- End every thread with: PR link, at most ten lines of summary, test result, open questions.
- Ask the owner first about application ID changes, new permissions, non-open-source dependencies or a different rate source.
```

## Usage budget

The whole build should use roughly 5–10 times what this planning conversation used, and Phase 1 takes about a third of that. The multiples below are my estimates, with this conversation as 1×; they aren't measurements.

| Phase | Usage vs this conversation | Note |
| --- | --- | --- |
| 0 | about 1× | Skeleton and isolation spike |
| 1 | 2–4× | The largest phase |
| 2 | 1–2× | PDF, backup, first parser fixes |
| 3 | 0.5–1× per round | 2–4 rounds |
| Total | 5–10× | Less when Sonnet takes more of the work |

- Calibrate after Phase 0: compare Settings → Usage before and after it. Phase 1 needs about 2–4 times that; if it won't fit in what's left of your week, start Phase 1 after the weekly reset.
- Most plans also have a five-hour limit, so a phase may take two sittings. Continue in the same conversation when the window resets; the state is in the repo either way.
- Running out mid-phase: wait for the reset, or turn on usage credits, billed at standard API rates ([usage credits](https://support.claude.com/en/articles/12429409-manage-usage-credits-for-paid-claude-plans)).

## Risks and fallbacks

The biggest unknown is whether ML Kit runs in an isolated process; Gate G0 settles it in the first phase, before anything is built on top.

| Risk | Fallback |
| --- | --- |
| ML Kit won't run in an isolated process | Helper app without the INTERNET permission (package 0.3): two APKs, same self-test |
| ML Kit needs Google Play services on your profile after all | Shows at G0; swap in Tesseract behind the same isolated service, at lower accuracy |
| The parser misreads some receipt layouts | Every misread becomes a fixture plus a fix; the review screen always allows corrections before saving |
| Receipt text exposed in a public repo | Keep the repo private, or rely on the export's masking of names and long digit runs |
| Frankfurter is unreachable or shuts down | The rate stays pending and can be typed in; the rate client is one small class to swap |
| Signing keystore lost | No more updates over the installed app; restore a ZIP backup into a fresh install signed with a new key |
| Usage runs out mid-phase | State lives in the repo; continue after the reset or with usage credits |

## Status

The repo copy of this plan is the source of truth from Phase 0 on. The coordinator ticks items when their work is merged or their gate has passed.

### Phase 0 (started 2026-12-08)

- [x] 0.1 Repo skeleton
- [x] 0.2 OCR isolation spike
- [x] 0.3 OCR helper app (only if G0 fails)
- [x] G0 passed (v0.0.1, 2026-12-09)

### Phase 1 (started 2026-12-09)

- [x] 1.1 Data layer
- [x] 1.2 Screens
- [x] 1.3 Capture and review
- [x] 1.4 Receipt parser v1
- [x] 1.5 Exchange rates
- [x] 1.6 Debug export
- [x] G1 passed (ticked 2026-12-10: its misreads were fixed in 2.3, its rate checks ran in G2)

### Phase 2

- [x] 2.1 PDF report
- [x] 2.2 Backup and restore
- [x] 2.3 Parser fixes from G1 issues
- [x] 2.4 Live scan
- [x] 2.5 Release workflow started by hand
- [x] 2.6 Any ISO currency
- [x] 2.7 Date choice
- [x] G2 passed (v0.2.2, 2026-12-10); deferred by the owner, not failed: the rate check for a Sunday receipt, the rate check for a receipt before and after 17:00 Berlin time, and the repeated table header on page 2 of the PDF

### Phase 3 (started 2026-12-10)

- [x] 3.1 Cut-off year in dates
- [x] 3.2 PDF page per large receipt
- [x] 3.3 Paper format A4 or Letter
- [x] 3.4 Remove the OCR helper from the app
- [ ] Hardening rounds (2 to 4) until a round ends with no new misreads
- [x] G3 passed (v0.3.0, 2026-12-10, steps 1 to 4); deferred by the owner, not failed: step 5, the optional checks left over from G2

### Phase 4 (started 2026-12-10)

- [x] 4.1 Receipt share
- [x] 4.2 Parser fixes from G3 and later misreads (issue #28 fixed in PR #50; further misreads get their own fixtures)
- [x] 4.3 Fixes from the November report check (issues #52, #53, #55, #56 fixed in PR #57; #54 is an OCR loss the parser cannot see)
- [x] 4.4 Larger ⋮ menu buttons (owner's screenshot, 2026-12-11): both overflow buttons on Accounts are 48 dp icon buttons with a 24 dp icon
- [x] 4.5 Date misreads from the v0.4.1 rescan: a month of 1 next to a two-digit day reads as January or November, the latest up to today, with the other as a date chip (#60); a colon for the second dot of a date (#61); #62 is an OCR loss ("11:39:39" read as "11:99:99")
- [x] 4.6 A cash total without a total row is confirmed by an equal subtotal row, which removes "Amount: not sure" on Osteria slips
- [x] 4.7 Date misread from the v0.4.2 rescan: a 1 glued to a four-digit year, as OCR read the bar between date and time, no longer hides the date, so the time beside it wins over the phone's clock (#65); #64 (19:42 read as 19:12) and #66 ("12:0" for 12:10) are OCR losses the parser cannot see
- [x] 4.8 The misread report masks IBANs (country code, check digits and groups, OCR look-alikes and spacing allowed) as it masks long digit runs, so a pasted issue shows no account number (#65)
- [x] 4.9 Multi-shot scan, an experiment (owner, 2026-12-11): "Scan a receipt" takes several photos back to back, 3 by default (changed to 2 in 4.11), set under "Photos per scan" in the Accounts ⋮ menu (1 is the single photo as before); each photo is read, and the one with the most HIGH fields, then the fewest missing ones, is kept; the misread report lists how the photos of the last scans differed, so that a test can show whether this helps; the v0.4.3 test showed that it does (the kept photo beat the first one in 8 of 33 scans), so it stays
- [x] 4.10 The share chips on the expense screen wrap onto a second line, so the Custom chip is no longer cut off at the screen edge (#69)
- [x] 4.11 Multi-shot settings for 1.0 (owner, 2026-12-12): the interval setting is gone, as a capture takes about 0.6 s anyway, and 2 photos are the default, because the third photo was the best in only 2 of 33 logged scans
- [x] 4.12 The PDF report shows an expense's comment below its photo, in up to three lines of small type, instead of at the end of the one-line caption, where a long comment was cut off; the photo is scaled down only if the page has no room left for the lines, and the photo tops stay aligned (owner, 2026-12-12)
- [x] 4.13 The PDF report table keeps a comment to one line, with an ellipsis, whenever the expense's photo is in the report, since the lines are below the photo; an expense without a photo, or a report without photos, still wraps it in the table, in up to six lines (owner, 2026-12-12)
- [x] 4.14 Tap the receipt photo on the review and expense screens to see it full screen on black (owner, 2026-12-12): pinch zooms up to 5 times, a drag moves it within the photo's edges, a double tap switches between fit and 2.5 times, Back or Close leaves; the photo is read at up to 4096 pixels on its longer edge, so small print stays sharp
- [x] 4.15 The expense list shows an expense's comment on a line of its own under the date, cut to one line with an ellipsis instead of wrapping over as many lines as it needs (owner, 2026-12-12)
- [x] 4.16 A back arrow replaces the Back button on every screen, and a saved expense can be swiped to the account's other expenses, in the order of the list, with its place in the title; swiping waits while the expense has unsaved changes, and a swipe that is blocked says so in a snackbar (owner, 2026-12-12)
- [x] 4.17 The date chips on the review screen wrap onto more lines like the share chips, so a receipt with many dates no longer has chips off the screen edge (owner, 2026-12-12)
- [x] 4.20 The PDF report's text is drawn with subpixel, linear glyph metrics, so the letters in the small comment under a photo, in the footer and in the note under the total are evenly spaced (owner, 2026-12-13)
- [x] 4.21 Going back from a screen discards its unsaved edits for good: they used to come back after the app had been stopped while the screen was open, because the saved copy of the screen was never removed (owner, 2026-12-13)
- [ ] Later, after G4 testing of v0.4.0 (owner, 2026-12-10): pick the receipt currency from those found, with the account's currency as the default; needs a total per currency from the parser, and perhaps the other totals as chips like the dates
- [ ] G4 passed (skipped by the owner, 2026-12-13: no Phase 4 test build; the fixes from 4.2 to 4.21 are tested in the first Phase 5 build)

### Phase 5: the 1.0 release (started 2026-12-13)

Order: 5.1 goes first and alone, because it renames every package and any branch cut before it would conflict. Then 5.2, 5.7 and 5.8, which touch different files; then 5.3, 5.4 and 5.6, after 5.2 so that a copy keeps the scan record; then 5.5, which moves items out of the screens that 5.3 and 5.4 change; the README last, so that it describes the final app.

- [x] 5.1 App ID app.sliptrail and the icon
- [x] 5.2 Scan record (#78): time, version, photos read and the one kept, shown in the misread report in place of the multi-shot log, which is gone; files of schema 1 and 2 are emptied on opening, as no release with the new ID had them
- [x] 5.3 Move or copy an expense, no account pickers (#74)
- [x] 5.4 Delete an account with its expenses (#77): the confirmation names the account and the number of its expenses; they go in one transaction with the account, their photo files afterwards
- [x] 5.5 Settings page and report margins (#75): the Settings button on Accounts opens Photos per scan, Backup and restore, Remove OCR helper, OCR self-test and About; the report screen has margins for left and right and for top and bottom, 25 mm on A4 and 1 in on Letter unless changed; no report language
- [x] 5.6 Brand colours: green and amber schemes in place of the system's colours, light or dark as the system selects; the top bars, the floating buttons and the chips wear them, and the scan outline is amber
- [x] 5.7 R8 for release builds
- [x] 5.8 Draft releases from v1.0.0
- [x] 5.9 README with the install steps and the licence note (`LICENSE` and `LICENSE-EXCEPTION`, with the copyright line and the ML Kit exception, are already in the repo)
- [x] 5.10 R8 kept the helper's ML Kit registrars without their constructors, so every scan failed on the v1.0.0 draft; keep rule and a CI check of the helper's release APK
- [x] 5.11 Reports and backups are written with the truncating mode, so replacing an existing file leaves no old tail (G5, step 13)
- [x] 5.12 The report table has tighter columns and the note column about twice as wide at the usual margins (G5, step 14)
- [x] 5.13 Status bar icons are light on every screen (camera included) through the theme; the OCR self-test has a top bar (G5, step 18)
- [x] 5.14 The form of a new expense has a Discard button, greyed out until something is entered (G5, step 5)
- [x] 5.15 Filled buttons and the selected share chip use the icon's green in both modes (G5, step 4)
- [x] 5.16 Copy saves at once and stays on the list with a note (G5, step 11)
- [x] 5.17 Times are rounded to the minute and the latest of several times wins (G5, step 7)
- [x] 5.18 No Discard button: the back arrow on every form asks before it throws away a scan, input or edits (G5 retest, step 5)
- [x] 5.19 The primary container is the icon's green with white text, so standard controls follow the brand (G5 retest, step 18)
- [ ] Test build v0.5.0 once 5.1, 5.2 and 5.7 are in (the owner decides): the new ID, the icon and the shrunk build, plus the 4.20 and 4.21 checks
- [x] G5 passed on the v1.0.0 draft release (2026-12-13); it also covers what G4 skipped: the share on a receipt with the list and PDF totals, backup and restore, the Wise receipt of #28, the PDF letter spacing (4.20), the table header repeated on page 2 of the PDF (deferred since G2) and back after Home (4.21)
- [x] v1.0.0 published (the owner published the draft release on 2026-12-13, tag at f6586b5)

Not in 1.0: the receipt currency picker for receipts in several currencies (deferred by the owner; the "Later" line under Phase 4), and the language support of #76 (not on the owner's list for 1.0), which the report language of #75 waits for. Deferred earlier and still open: the rate checks for a Sunday receipt and for a receipt before and after 17:00 Berlin time. The table header repeated on page 2 of the PDF is checked at G5.
