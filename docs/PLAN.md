# Receipt app: build plan for a coordinating Claude instance

Dec 4, 2026 · @Andreas

## Summary

The project in Claude Code built the app in phases 0 to 5: its coordinator (Opus 5.5) started threads that wrote the code, mostly on Sonnet 5.5, and the owner tested on the phone at each gate. Version 1.0.0 was published on 2026-12-13. This plan is the record of that build; since 1.0, work goes as small PRs straight into `main`, without rows here (see [`NOTES.md`](NOTES.md), "After 1.0"). The exceptions are the larger batches, phases 6 to 14 below.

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
| Distribution | Sideloaded APK for you on GrapheneOS; no store listing; English only until phase 11, which adds German |
| Receipts | Any ISO currency (package 2.6; the plan began with the euro area plus CHF, GBP, PLN, CZK, HUF, RON, SEK, NOK, DKK and ISK); Latin script only, so Greek and Cyrillic receipts are out of scope |
| Reports | One account per report, receipt photos appended, switchable per export |
| Stack | Kotlin, Jetpack Compose, Room, Android's built-in PDF renderer; no WorkManager and no background work; minSdk 33, since every Pixel that GrapheneOS supports runs a newer Android |
| Repository | `andreashuber69/sliptrail`, public since 2026-12-16; Claude works as `andreashuber69-agents` with write access, and only you merge into `main` |
| App identity | Display name SlipTrail (helper: SlipTrail OCR), chosen by the owner on 2026-12-12; application ID `app.sliptrail` (helper `app.sliptrail.ocr`) since package 5.1, the last change before 1.0; the test builds before it used `ledger.receipt` |

## Gates

The owner tested on the phone at each gate, and the coordinator stopped there until the result was in.

| Gate | What you do | Your time |
| --- | --- | --- |
| G0, end of Phase 0 | Install the test APK, run the isolation self-test, comment the result on the phase PR | 15 min |
| G1, end of Phase 1 | Create your accounts, scan 15–20 real receipts in several currencies, file misreads with the in-app export | 45–60 min |
| G2, end of Phase 2 | Export monthly, yearly and custom-period PDFs with and without photos; test backup and restore | 30 min |
| G3, each hardening round (2–4) | Install the new release, rescan problem receipts, file new issues or close fixed ones | 15–30 min |
| G4, end of Phase 4 | Before installing, clear the app's storage (App info → Storage → Clear storage), because the new database drops the old expenses but keeps their photos. Install the release, give receipts a share and check the list and the PDF totals, back up and restore, rescan the Wise receipt of issue #28 | 20–30 min |
| G5, end of Phase 5 (release candidate) | Remove the old SlipTrail and OCR helper (the ID has changed), install the two APKs of the v1.0.0 draft release and go through the app once on that release build: scan (live, camera app, photo picker), edit, move and copy, share, delete an account, settings, PDF with its letter spacing (4.20) and, in a report of more than one page, the table header repeated on page 2 (deferred since G2), back after Home (4.21), backup and restore, the Wise receipt of issue #28 | 45–60 min |
| Done | Merge the final PR into `main`, then publish the v1.0.0 draft release (Edit, then Publish release); its tag is created at the commit that was built | 5 min |
| G6, end of Phase 6 (release candidate) | Before installing, make PDF reports with photos of what is worth keeping, and keep a backup ZIP from v1.0.0 (only v1.0.0 can restore it). Install the two APKs of the draft over v1.0.0 without clearing storage: the app starts empty with the four starter categories, and a v1.0 backup is refused with the older-version text. Then scan receipts and check the merchant, set categories and tags, add pages to a bill, copy and move it, delete a page, make a report with category subtotals, a tag choice and a multi-page receipt, and back up and restore in the new format | 45–60 min |
| G7, end of Phase 7 (release candidate) | Install the two APKs of the draft over the G6 build; nothing is emptied and G6 backups still restore. Make a CSV, with and without photos, and open it in a spreadsheet; search and filter the list and check the total shown; add receipts from the file picker (one- and several-page PDFs, one with text, a scanned one, a rotated one) and from another app's Share menu (an image, a PDF), then check the app's task and Recents after the share; scan a receipt twice and see the duplicate warning; make a backup with a password (the bars under the field turn red, amber and green as you type, and a weak password is still accepted), time how long creating and restoring it take, restore it, try a wrong password, and check that a backup without one still restores; check the backup reminder and its "Never"; switch screenshot blocking on and take a screenshot; switch the app lock on, leave the app for a minute and come back, with a scan open and with the photo viewer open, and unlock with the PIN; choose an encrypted backup, spend a minute in the picker, and check that its password dialog shows only after the unlock | 45–60 min |
| G8, end of Phase 8 (release candidate) | The protocol of [`TESTING.md`](TESTING.md) on the phone: install the coverage build, run the automated flows with `scripts/maestro-device.sh`, do the manual tests, pull the coverage and read its report; then install the two APKs of the draft release over a pristine phone, run the flows again and do the release smoke list | 90–120 min |
| G9, end of Phase 9 | `scripts/maestro-device.sh` on the phone with the coverage build, the new flows included (they change the phone's settings during the run and put them back), and the manual tests of [`TESTING.md`](TESTING.md) that are left | 45–60 min |
| G10, end of Phase 10 (release candidate) | `scripts/maestro-device.sh` on the phone with the coverage build, the new flows included, and the coverage pulled and read (the lines of the six groups are covered); the fixes by hand (the lock screen after the app was restarted, the labels at the largest font, the PDF that failed A2); then the two APKs of the draft release over the build before, and A3 | 45–60 min |
| G11, end of Phase 11 (release candidate) | The two APKs of the draft release over the build before; every screen with the app in German, once at the largest font, next to the English; a report in German from the English app and one in English from the German app, as PDF and CSV, with and without photos, on A4 and on Letter; Deutsch (Schweiz) with its ss and its numbers (L7); then `scripts/maestro-device.sh` on the phone with the coverage build, and the coverage pulled and read | 45–60 min |
| G12, end of Phase 12 (cleanup) | The two APKs of the draft release over the build before; save an encrypted backup over an existing one and turn the phone while the save dialog is open (the old file is still whole), turn the phone while a backup and a restore run, type a rate and then change the receipt's currency, rename and delete a category and a tag; then the flows on the release pair ([step 8 of the release](TESTING.md#step-8-run-the-flows-on-the-release-pair)) | 30–45 min |
| G13, end of Phase 13 (more cleanup) | The two APKs of the draft release over the build before; the flows on the release pair, the release smoke list and, of the phase's changes, only what no flow or test covers | 30 min |
| G14a, end of stage 1 of Phase 14 (the database) | On a phone that is not in daily use, because an update cannot be undone and v1.4.2 cannot read what the new build saved: install v1.4.2, restore a backup of your real data and save a CSV and a PDF of a year. Install the two APKs of the draft over it, save the same CSV and PDF and compare: the CSVs are the same file. Restore the same backup once more, now into the new build, then make a backup with the new build and restore that one. The draft is not published | 30 min |
| G14b, end of stage 2 of Phase 14 (the employee part; release candidate if you want a release) | The two APKs of a new draft over the build before; the flows on the release pair and the release smoke list; submit a report of a work account, mark it as paid, set it back to open, mark it as paid again and hide its expenses; look at an account that does not track reimbursements, which looks as before; then say whether this is released | 45 min |
| G14, end of Phase 14 (release candidate) | The two APKs of the draft release over the build before; the flows on the release pair and the release smoke list; the household case of #321 with a second person, and the report of what is owed to them | 45 min |

On GrapheneOS the Network permission stays on for the main app, which needs it for exchange rates. The OCR helper can't use the network either way.

## Roles and delegation

The model split is in the project instructions (a copy is in [`ENVIRONMENT.md`](ENVIRONMENT.md)): Opus 5.6 for the OCR service, the parser and the database schema, for reviews of those and for escalations, Sonnet 5.6 for everything else. The package table below lists the model and effort each package used.

### Delegation rules

- One work package per thread, each on its own branch. Threads are whole cloud sessions and may still use subagents for side tasks.
- Only one thread writes code at a time; the next package is stacked on the PR before it and does not wait for its CI. Research, reviews and other work without code changes can run in parallel (owner, 2026-12-26).
- A thread ends with its PR link, a summary of at most ten lines, the test result and open questions; no file dumps or full build logs.
- New work goes to a fresh thread rather than one that has sat idle, which would re-read its whole conversation.

## Repository conventions

`AGENTS.md` carries the rules for layout, stack, git and PRs, privacy and commands, so that the coordinator and every thread work the same way. A one-line `CLAUDE.md` holds just `@AGENTS.md`, because some Claude sessions can't read `AGENTS.md` directly.

## Phases, work packages and test gates

The work ran in phases 0 to 5, each ending in a gate where the owner tested a release on the phone; a phase started only after the owner had reported on the previous gate. The table lists the work packages with the model and effort each used.

G0 changed the plan's shape: ML Kit would not run in an isolated process, so package 0.3 added the helper app before Phase 1 started.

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
| 4.3 | Fixes from the November report check: a decimal read with a space ("8. 40") and EFT-POS as a card word (#52), a time whose last digit OCR read as a letter or slash (#55, #56), and the full-page PDF rule firing on ordinary register slips, threshold from 9 pt to 6.5 pt (#53); #54 (a leading 1 lost by OCR in the date and time) is checked for what the text can still tell | Sonnet, Extra; Opus reviews the parser diff | Every issue with a fixture passes and all earlier fixtures read as before; a November report has one page per two slips again, and the A4 bills still get their own page |
| 5.1 | App ID and icon: application ID `app.sliptrail` (helper `app.sliptrail.ocr`, signature permission `app.sliptrail.permission.OCR`, with the AIDL constants and the manifest query), the Kotlin packages, namespaces and the Room schema folder renamed to match in a commit of their own, the adaptive icon 2a (green `#14573D` background, white slip, amber scan frame, with a monochrome layer for themed icons) for the app, and the same background with a badge for the helper, and the identity text in `AGENTS.md` and this plan | Opus, Extra (the permission and binding lines are the OCR service's); the package rename is mechanical | Both debug APKs build and the tests pass; nothing but history and the old schema files still says `ledger.receipt`; the phone test shows the helper binding, a scan and the icon |
| 5.2 | Scan record (#78): each scanned expense stores its scan time, the app version (name and code) and the number of photos taken with the one kept; manual expenses and their copies leave them empty, copies of scans keep them; the misread report header shows the stored values instead of the installed version. Schema version 3 without a migration, because the new application ID starts with no database and old backups need no upgrade before 1.0 (owner, 2026-12-12); restore keeps refusing a backup of another schema | Opus, Extra (schema) | `3.json` is committed; a scan stores the fields and the misread report shows them; a manual expense stores none; a backup round trip keeps them |
| 5.3 | Move or copy an expense, and no account pickers (#74): the account is a label on the review screen, the add form and the report screen; the review screen after a scan has Save and Discard (Discard asks first); a saved expense has Save (grayed while nothing changed) and a ⋮ menu with Copy, Move and Delete, Copy and Move grayed while there are unsaved changes; a copy gets its own photo file; the rate is looked up again only when the target account's currency differs | Sonnet, Extra | A moved expense is in the other account, a copy opens with its own photo file, deleting one leaves the other's photo; unit tests cover the rate rule and the unchanged check |
| 5.4 | Delete an account that still has expenses (#77): the confirmation names the account and the number of its expenses; the expenses and the account go in one transaction, the photo files afterwards; no schema change | Sonnet, Extra | An account with expenses is deleted after the confirmation, its photo files are gone, the other accounts are untouched; DAO tests cover the count and the delete |
| 5.5 | Settings page and report options (#75): one entry on the accounts screen opens Settings with Photos per scan, Backup and restore, Remove OCR helper (only while it is installed), OCR self-test and About (app and helper version, the libraries' open-source licenses as a fixed list, ML Kit named under Google's terms); the report screen keeps its options and remembers them, with margins for left and right and for top and bottom, 1 in on Letter and 25 mm on A4 by default; no report language, which waits for a second language (#76) | Sonnet, Extra | Every item that was in the accounts menu or the top bar is reachable from Settings and works as before; a report lays out with the chosen margins and the footer stays inside the bottom margin; no new dependency or permission |
| 5.6 | Brand colors: a Material 3 color scheme from the icon's green, in place of the system's dynamic colors, for light and dark as the system selects, so that the floating buttons, the top bar and the chips take the brand color; the colors are fixed values, no runtime dependency | Sonnet, Extra | Text and icons on the brand colors have a computed contrast of at least 4.5:1 in both themes (the PR lists the ratios); the look is checked on the phone at G5 |
| 5.7 | R8 for release builds: shrinking and resource shrinking for the app and the helper, without renaming classes so that the helper's error reports stay readable, with keep rules only for what breaks; the test workflow also builds the release variant, so R8 errors show in the PR and not at release time | Sonnet, Extra | `assembleRelease` passes in CI; the PR lists the flows to try on a release APK (G5) |
| 5.8 | Draft releases from v1.0.0: the release workflow turns a `v1.*` or later tag into a draft release with both APKs, the tag created only when the owner publishes the draft, at the built commit; `v0.*` stay pre-releases; a new run for a tag that has a draft replaces that draft; `AGENTS.md` says so | Sonnet, Extra | A run for `v1.0.0` on the phase head leaves a draft with both APKs and no tag; a second run replaces the draft; a `v0.*` run still publishes a pre-release |
| 5.9 | README with the install steps for both APKs: what the app is and does with the network, installing the app and the OCR helper from a release (same key, either order, Android's prompt for installing from a file, the camera permission), updating, building from the source, and a license section: free software under the GNU GPL, version 3 or any later version, with the ML Kit linking exception and a pointer to `LICENSE` and `LICENSE-EXCEPTION` | Sonnet, Extra | A person with a phone and the release page can install and start scanning; the README names the license |
| 5.10 | R8 fix found at G5: ML Kit creates its component registrars by name from the manifest, R8's full mode removed their constructors, no text recognizer was registered and every scan failed in the helper; a keep rule for the constructors, and a check of the helper's release APK in `test.yml` and `release.yml` that fails when a registrar has no constructor | Sonnet, Extra | `scripts/check-ocr-apk.sh` fails on the v1.0.0 draft's `ocr-release.apk` and passes on the rebuilt one; the OCR self-test passes on the phone |
| 5.11 | G5 fix: a report or backup saved over an existing file of the same name was a mix of the old and the new file, because the output stream was opened without truncating; open it with `"wt"` | Sonnet, Extra | Replacing a longer report with a shorter one gives a clean PDF; a backup replacing a longer one restores |
| 5.12 | G5 fix: the table columns are tighter, so the note column is about twice as wide at the usual margins (Date 78 pt, Amount 66 pt, In CHF 66 pt, Rate and Share closer together) | Sonnet, Extra | The December report at the default margin shows a note in one or two lines; a long amount is still readable |
| 5.13 | G5 fix: the status bar icons were dark on the black camera in light mode (the top bar effect restored the system color there); a static light-icons theme attribute replaces it, and the OCR self-test gets a top bar and back arrow | Sonnet, Extra | In light mode the clock and icons are light on the camera and on every green bar, including the self-test |
| 5.14 | G5 fix: the form of an expense entered by hand has a Discard button like a scan has, grayed out until something is entered, with a confirmation | Sonnet, Extra | New expense: Discard is gray on the empty form, active after typing an amount or note or changing the date, and asks before leaving |
| 5.15 | G5 fix (owner, 2026-12-13): filled buttons and the selected share chip are the icon's green in light and dark, as the top bar and the floating button are; the lighter green stays for small text and outlines in dark mode | Sonnet, Extra | Dark mode: Take photo, Create PDF, Create backup and the selected share chip are the dark green, with a light outline on the chip; light mode looks as before |
| 5.16 | G5 change (owner, 2026-12-13): Copy to another account saves the copy at once and returns to the list with a "Copied to <account>" note instead of opening the copy; Move is unchanged | Sonnet, Extra | Copy an expense: the list shows the note, the account list of the target has the copy with its own photo |
| 5.17 | G5 change (owner, 2026-12-13): a receipt's time is rounded to the nearest minute (23:50:53 is 23:51; the last minute of the day stays) and the latest of several times wins, as the latest date does; the Wise confirmation's two times, 23:50:44 and 23:50:53, are one HIGH time; known limits: 14:37:29 and 14:37:31 round to different minutes, and a later printed time on its own row (reprint, delivery) is offered as the default, LOW | Opus review (parser), Sonnet | The Wise receipt reads 23:51 without a doubt; a slip with an order time and a later payment time takes the payment time |
| 5.18 | G5 retest (owner, 2026-12-13): the Discard button is gone (5.14 added it for new expenses, the scan review had it); the back arrow, now on the scan review too, and the system Back are the one way to say never mind, and they ask first when something would be lost: "Discard this scan?", "Discard this expense?" (new expense with something entered), "Discard changes?" (saved expense with edits); with nothing to lose they leave at once | Sonnet, Extra | Scan review: arrow and Save only, Back asks. New expense: type an amount, Back asks; empty, Back leaves. Saved expense: change the comment, Back asks; unchanged, Back leaves |
| 5.19 | G5 retest (owner, 2026-12-13): the primary container is the icon's green with white text in light and dark, so standard controls that use it (a time picker's selected hour, the floating button) follow the brand; the top bar, BrandButton and BrandFilterChip read it instead of repeating the colors, and BrandFab goes | Sonnet, Extra | Time picker: the selected hour is white on dark green in both modes; the floating buttons, bars, buttons and the chip look as before |

- Gate results arrive as PR comments and issues; each phase's coordinator reads them before anything else.

## After 1.0: phases 6 to 14

On 2026-12-16 the owner compared SlipTrail with other receipt apps (the report "SlipTrail: features to take from competing receipt apps", a document in the project's claude.ai workspace, ranked for private use) and planned two batches of work. Phase 6 holds every feature that changes the database schema, so that the schema changes only once; phase 7 holds the other must-haves, which build on the new fields, and (2026-12-18) the should-haves. Both follow the coordinator rules below, with `phase-6` and `phase-7` branches and a status list at the end of this file. The report's other ideas wait. On 2026-12-18, after v1.2.0, the owner asked for phase 8: a complete test protocol (below). On 2026-12-19, once phase 8 was merged, the owner asked for phase 9: more of its manual tests as flows. On 2026-12-21, after G9, the owner pulled the coverage of all flows and manual tests and asked for phase 10: flows for the lines that a flow can still reach and, in the same phase, the open issues, bugs first. On 2026-12-23, once phase 10 was merged, the owner asked for phase 11: the app and its reports in German next to English, the first language of #76. On 2026-12-26, after v1.4.0, the owner had `main` reviewed for bugs and for code and docs that say something twice or wrong, and asked for phase 12, a cleanup of what the two reviews found. On 2026-12-27, when phase 12 was tested, the owner asked for phase 13: more cleanup, above all that no manual test remains for code that an automated one can reach just as well. On 2026-12-29, after v1.4.2, the owner asked whether SlipTrail could also keep track of who has to be paid back, by an employer or within a household, and asked for phase 14, which adds it (#321).

### Phase 6: merchant, categories, tags and several photos

| Decision (owner, 2026-12-16) | Choice |
| --- | --- |
| Scope | The four features that need a schema change: merchant name, categories, tags and several photos per receipt. One schema version (4) and one backup change. Schema 4 has no migration: the update empties the database of v1.0.x and its backups no longer restore, because the owner is most likely the only user (owner, 2026-12-16). A one-time exception to the rule that a schema change since 1.0 needs a migration and a restore of older backups; the rule applies again from the next change |
| Merchant | The parser reads it from the top of the receipt (a generic heuristic, no chain rules, LOW when unsure) and the user can edit it; stored as text, empty when unknown |
| Categories | One list for the whole app that the user edits, starting with Meals, Lodging, Transport and Other so that a first-time user sees what categories are for; one category per expense, or none; picked on the review and expense screens, with the category of the latest expense of the same merchant (ignoring case) as the default, found by a query and not stored; deleting a category leaves its expenses without one; the PDF adds subtotals per category |
| Tags | One list for the whole app, several tags per expense, so Move and Copy keep them; filters and totals by tag stay inside one account, since each account has its own currency; an expense with two tags counts under both, so the PDF's subtotals add up by category, never by tag |
| Several photos | An expense has pages in order, each with its own photo and OCR lines (hotel bills have several); the parser reads every page and merges the readings; pages are added only while scanning, never to a saved expense (owner, 2026-12-16), on a Pages screen with Add photo and Done that comes before the review: always after the camera app, and otherwise only after a pick of several images or in the in-app camera's Multi-page mode; the report prints every page; the backup carries them; at most 10 pages per expense, to keep the PDF's memory use in check (see "PDF report" in NOTES.md) |
| Filters | Phase 6 filters only the report, by tag; filtering the expense list by tag or category comes with search and filter (7.2) |
| Currency | Unchanged: every account keeps its currency. A report in another currency is a later idea and needs no schema change |
| Unchanged | The OCR service and its AIDL (pages are read one at a time), permissions, dependencies and network use |

Schema 4 (package 6.1) adds `Expense.merchant` (text, empty by default) and `Expense.categoryId` (null for none, set to null when its category is deleted), and the tables `Category` and `Tag` (names unique ignoring case), `ExpenseTag` (expense and tag, a row goes with either) and `ExpensePhoto` (expense, position, path relative to the files directory, OCR lines; a row goes with its expense). `Expense.photoPath` and `Expense.ocrText` move into `ExpensePhoto`, one row per page. The scan record stays on `Expense`; its `shots` and `kept` describe the first page. No later package changes the schema: one that finds it must stops and asks, because the next schema change needs a migration again. Phase 7 needs none either: search reads merchant, comment and the pages' OCR lines, and the duplicate check is a query.

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 6.1 | Schema 4 without a migration: the columns and tables above (`TABLES` lists them, parents first), DAOs and repositories for them (a list row comes with its category name, tags and number of pages), `allowDroppingOldVersions` also dropping version 3, so that a v1.0.x database is emptied when the new build opens it and its photo files, which nothing refers to any more, are deleted then, the four starter categories inserted when a database is created (once: a category the user deletes stays gone), `ExpenseEdit` carries merchant and category without defaults so that an edit cannot reset them, `ExpensePhoto` in place of `photoPath` and `ocrText` wherever the data layer used them (save, copy, delete, delete account, the photo paths a backup lists), the screens showing the first page as before, and `4.json` committed | Opus, Extra; Opus reviews the schema | A schema 3 file with expenses and photos is emptied on opening, as `OldDatabaseTest` shows for versions 1 and 2, and its photo files are gone; a new database holds the four starter categories; DAO tests cover copy, delete and delete account with several pages; the `TABLES` guard test passes; the app behaves as before |
| 6.2 | Backup format 3: `BACKUP_FORMAT` 3 and `OLDEST_FORMAT` 3, so that a v1.0.x backup (format 2, schema 3) is refused with the older-version text, as format 1 is; the pages of every expense, its categories and its tags travel in the backup, and a page missing from the ZIP is counted as now | Sonnet, Extra | A format 2 backup is refused and changes nothing; a format 3 round trip keeps merchant, categories (a deleted starter category stays deleted), tags and several pages with their files; a missing page is counted |
| 6.3 | Merchant in the parser: `ParsedReceipt.merchant`, read from the first rows (the most prominent text lines that are no date, amount, address, phone, VAT or receipt-type row), LOW when no line stands out and null when nothing fits, with no rule keyed to one shop, slip number or barcode; `draftOf` passes it on; fixtures get an optional `merchant:` header and invented shop names; `scoreOf` stays on the four fields, so multi-shot keeps choosing as before; the misread report and its masking are unchanged | Opus, Extra; Opus reviews the parser diff | Fixtures with a merchant header pass; the four other fields of every earlier fixture read as before (the base-and-branch diff is in the PR); `MaskingTest` compares the four fields only, because masking turns a shop name into x letters, which also means real shop names can never become fixtures |
| 6.4 | Pages in the parser: `mergePages` in `:core` combines the readings of a receipt's pages: the total from the last page that has one (a bill's total is on its last page, a carried-forward subtotal on an earlier one), the merchant from the first, the latest date and time as on one page, the currency from the first page that has one, the evidence naming the page. The thread may stack the pages' lines into one tall receipt instead if its fixtures read better, and says why in the PR | Opus, Extra; Opus reviews the parser diff | Invented two- and three-page hotel bills (merchant and date on the first page, a carried-forward subtotal on a middle one, the total on the last) read right; a single page reads exactly as before; every earlier fixture is unchanged |
| 6.5 | Merchant and category on the screens: a merchant field on the review and expense screens with the check text when LOW, the merchant as the list row's title where there is one, a category picker with "Add category" and the default from the latest expense of the same merchant, Settings → Categories (add, rename, delete with the number of expenses in the confirmation), `hasChanges`, Copy and Move keep both | Sonnet, Extra | A scan fills the merchant; a second receipt of the same merchant offers the earlier category; a renamed category shows on all its expenses; a deleted one leaves them without; unit tests cover the default lookup and `hasChanges`; the manual flows are listed in the PR |
| 6.6 | Tags on the screens: tag chips on the review and expense screens (pick several, type a new one), tags under the list row, Settings → Tags (rename, delete with the number of expenses), Copy keeps the tags | Sonnet, Extra | Two tags on an expense show in the list; a renamed tag changes everywhere; a copy in another account has the same tags; a deleted tag leaves every expense; unit tests |
| 6.7 | Several photos on the screens: a Pages screen shows the pages so far as thumbnails with "Add photo" (the same source again) and "Done", lets the user remove and move pages, and is followed by the review, which shows one reading merged from all pages by 6.4. The camera app always ends on it, because it returns after every photo and has no Done of its own; the photo picker ends on it when it was given several images (up to the cap at once); the in-app camera ends on it when its Multi-page switch, on the camera screen and off for every new scan, is on. A single in-app photo or a single picked image goes straight to the review as now. Each page is read as soon as it is taken (with multi-shot as now); the pages survive process death as a scan does, and Back asks before it discards them; no page can be added to a saved expense. The full-screen viewer swipes between pages, "Report misread" names the page, save copies every page to `files/photos`, delete and delete account remove every page's file, Copy gives the copy its own files, at most 10 pages | Sonnet, Extra | A two-page bill from each of the three sources saves with both photos and one merged reading; a single in-app photo or picked image still goes straight to the review; a page removed on the Pages screen is not saved; deleting an expense removes all its files and its copy has files of its own; unit tests for the page rules |
| 6.8 | PDF with merchant, categories and tags: the merchant in the table's note column above the comment, so the columns stay as they are, the tags under it, a "By category" block after the total (each category's total in the account's currency and a line for what has none, shown only when some expense has a category), and a tag choice on the report screen that limits the report to one tag, named in its header | Sonnet, Extra | The subtotals of a report add up to its total; the tag choice shows only that tag's expenses and total; a report without any of the new fields looks as before (the layout tests pin it); sample PDFs are attached to the PR |
| 6.9 | PDF with several photos: every page of an expense is printed in order and captioned with its number and page ("No. 7, page 2 of 3"), each judged by its own OCR lines for a page of its own, the comment under the first page, the pages of one expense kept together where the layout allows | Sonnet, Extra | The three-page sample bill prints its pages in order and as large as their small print needs; a report of single photos is unchanged; sample PDFs are attached to the PR |
| 6.10 | README and NOTES.md: the README's feature list and a note that updating from 1.0.x empties the app's data and that v1.0 backups no longer restore (it can go once nobody is expected to be on 1.0.x), NOTES.md for schema 4 and its exception, backup format 3, the merchant heuristic and its limits, pages and categories, and the status list of this plan | Sonnet, Extra | The README names every new feature; NOTES.md states nothing that schema 4 made false, such as "Schema version 3", and says that the next schema change, to version 5, needs a `Migration(4, 5)` again |
| 6.11 | G6 fix (owner, 2026-12-17): the pages of a receipt with several are captioned "#7, page 2 of 3", as a single photo is "#7", instead of "No. 7, page 2 of 3" | Sonnet, Extra | The three-page sample bill reads "#3, page 1 of 3" to "#3, page 3 of 3"; single photos are captioned as before |
| 6.12 | G6 fix (owner, 2026-12-17): every scan said "A photo was no longer there and was left out." and lost its photo, because the callers of `gonePages` passed "is missing" where it expected "exists"; `gonePages` now takes the file of a page and checks it itself | Opus (escalation) | A scan from the in-app camera or the camera app keeps its photo and reads it; the test checks real files |
| 6.13 | G6 fix (owner, 2026-12-17): merchants read from a backup of 26 real receipts: a logo whose box reached into the slogan's first line was read together with it, MEDIUM; OCR's 0 for O and its space before 's kept the category default from finding the shop's earlier receipts. Each row counts with its largest print only, a 0 beside letters is an O and the space before 's goes | Opus, Extra; Opus reviews the parser diff | An invented fixture with the scan's positions reads the logo alone; the date, time, total and currency of every fixture read as before |
| 6.14 | G6 fix (owner, 2026-12-17): dates read from a backup of 26 real receipts: OCR read the first dot of a footer date as a space ("09 12. 26 18:41"), so no date was found and the scan day was filled in, and lost the 1 of a day ("4.11:26"), which read as the 4th, HIGH. A space counts as the first dot right before a time, on a receipt without any other date and within the last year; a one-digit day before a two-digit month and a two-digit year may have lost a 1, LOW, the later reading up to tomorrow | Opus, Extra; Opus reviews the parser diff | Invented fixtures read 9 Dec HIGH, 19 Nov LOW and 14 Nov LOW; the four fields of every earlier fixture read as before |
| 6.15 | G6 fix (owner, 2026-12-17): category and tag names are the same name ignoring case for every letter, so "Ärzte" and "ärzte" can no longer both exist; create and rename compare in Kotlin, as the form's "Add tag…" did, because SQLite's NOCASE folds only A to Z | Sonnet, Extra | Creating or renaming "ärzte" next to "Ärzte" is refused for categories and tags, in Settings and in the form |
| 6.16 | G6 fix (owner, 2026-12-17): the built-in camera has no "Camera app" button any more, as "Add expense" offers the camera app one tap earlier; without the camera permission, "Use the camera app" stays | Sonnet, Extra | The built-in camera shows Back and Take photo only; denying the camera permission still offers the camera app |
| 6.17 | G6 fix (owner, 2026-12-17): the camera app crashed SlipTrail without the camera permission, as Android refuses `ACTION_IMAGE_CAPTURE` to an app that declares CAMERA without holding it; it now asks for the permission first and says so when refused; once Android no longer asks, the message and the permission screen of the built-in camera open SlipTrail's page in Android's settings, and the camera opens by itself when the permission is allowed there; the permission screen no longer offers the camera app | Sonnet, Extra | Denying the permission, then "Use the camera app" or "Add photo" shows the prompt or a message, never a crash; after refusing for good, the snackbar's Settings and the screen's Open settings open the page, and allowing the permission there opens the live camera; the permission screen shows Allow camera (Open settings) and Back only |
| 6.18 | G6 fix (owner, 2026-12-17): the built-in camera has Back in the top left corner, as the other screens do, instead of beside Take photo; the status text and the Multi-page switch stay centered at the top | Sonnet, Extra | The built-in camera shows Back in the top left corner and Take photo alone at the bottom; a long status text does not run under the arrow |
| 6.19 | G6 fix (owner, 2026-12-17): letting go after pinching to zoom in the photo viewer no longer leaves a black screen; the event of the last finger lifting has no centroid (NaN) and moved the photo to NaN | Sonnet, Extra | Pinch to zoom, let go: the photo stays zoomed where it was; double-tap, swipe between pages and Close work as before; unit test for a centroid of no pointers |
| 6.20 | G6 fix (owner, 2026-12-17): "Scan a receipt" and the Pages screen's Add photo for in-app pages open the camera first and show a permission screen, unlike the camera app; both now ask for the permission before they open, and a refusal shows the same snackbar, with Settings once Android no longer asks | Sonnet, Extra | Without the permission, Scan a receipt and the Pages screen's Add photo for in-app pages show Android's prompt, open the live camera when allowed, and show the same snackbar as the camera app when refused, with Settings once Android no longer asks; no permission screen |

Order: 6.1 goes first and alone, because every other package builds on its tables and the schema files would conflict. Then 6.2, 6.3 and 6.4: 6.2 touches only the backup code and may run beside 6.3, but 6.3 and 6.4 both change `ParsedReceipt`, so 6.4 follows 6.3. The screens 6.5, 6.6 and 6.7 share the review and expense screens and run one after another (6.5 after 6.3, 6.7 after 6.4). 6.8 touches the report instead and may run beside them; 6.9 follows 6.7 and 6.8, because both change the layout; 6.10 comes last, so that the README and NOTES.md describe the final app. Every package opens its PR into `phase-6`.

G6 follows 6.10: a release build for the owner and the `phase-6` → `main` PR with the gate's test steps as a comment. Schema 4 has no migration, so the first start of the new build empties the database; before installing, the owner exports PDF reports of what is worth keeping and keeps a v1.0 backup ZIP, which only v1.0.0 can restore. What the owner skips or defers is written here.

### Phase 7: the other must-haves and the should-haves (v1.2.0 published 2026-12-18)

Starts after G6 and the merge of `phase-6`. On 2026-12-18 the owner asked for every other must-have and every should-have of the report. Phase 6 took merchant, categories, tags and several photos, so phase 7 holds what is left of both lists: CSV export, search and filter, PDFs and the Share menu (must-haves), the duplicate warning, an encrypted backup with a reminder, and screenshot blocking with an app lock (should-haves). The report's nice-to-haves (a report in another currency, payment method, image clean-up and the rest) wait.

| Decision | Choice |
| --- | --- |
| Scope (owner, 2026-12-18) | Every must-have and should-have of the report that phase 6 did not take, and nothing from the lower lists |
| Schema | None. A package that finds one must stop and ask, because the next schema change, to version 5, needs a `Migration(4, 5)`, a test of it and a restore that still reads older backups. Search has no index and no full-text table (both would be schema changes); the new settings and the time of the last backup go into preferences, outside backups, like the report options |
| Permissions and dependencies | None, except the app lock (7.8): the platform's `BiometricPrompt.authenticate` requires `USE_BIOMETRIC`, and the owner approved it on 2026-12-18; every other package needs no permission. No new dependency so far: `PdfRenderer`, `javax.crypto` and `BiometricPrompt` are part of Android; 7.3 may need a PDF library for text positions (see PDF and Share) |
| Network | Unchanged: the rate lookup only. Files leave the phone only through Android's pickers and share targets, when the user chooses |
| CSV (proposed) | One row per expense of the report's account, period and tag choice, as in the PDF. Columns: date, time, merchant, category, tags, comment, receipt amount and currency, share, rate, amount and currency of the account, and the page files. ISO dates, plain decimals with a dot, UTF-8 with a byte-order mark so that Excel reads umlauts, comma or semicolon as the report screen's choice. A text cell that starts with `=`, `+`, `-`, `@`, a tab or a line break gets a leading apostrophe, since OCR text can start that way and spreadsheets run it as a formula. With photos it is a ZIP of `expenses.csv` and `photos/<expense no>-<page>.jpg`, written as a stream |
| Search (proposed) | Within one account. Case and accents are ignored for every letter, as in the category and tag names (owner, 2026-12-17). The stored OCR lines hold box coordinates before each text (`OcrLine.format`), so a search reads the text after the bar, in app code and in chunks, never `LIKE` on the column |
| PDF and Share (proposed; text first, owner, 2026-12-18) | Each PDF page is drawn by `PdfRenderer` to a JPEG, which stays the page's photo. A page that has embedded text is read from it, without the helper: the parser works on line boxes and angles (NOTES.md), so the text's bounds become `OcrLine`s (box scaled to the JPEG, angle 0, one line each). A page without text, one whose text layer is garbage (hardly any letters or digits, or nothing the parser can read) and every phone without the API take the usual way: helper, parser, Pages screen. On Android 15 and later (API 35) `PdfRenderer.Page.getTextContents()` returns `PdfPageTextContent` with `getBounds()` and needs no dependency; the cloud cannot run it, so how its bounds map onto the text (per run or per line) is checked on the phone, and the code keeps the text source behind one small interface. No PDF library: the owner turned PDFBox-Android down, so Android 13 and 14 read every PDF by OCR, and if the bounds prove too coarse on Android 15 the owner decides at G7 (2026-12-18). More than 10 pages are cut at 10 with a message. Everything another app hands over is untrusted: size limits, copied at once, a damaged or password-protected PDF gives a message |
| Encrypted backup (proposed) | Optional, per backup, with a password; plain backups stay the default. The backup ZIP is unchanged and goes into an envelope with a magic number, a random salt and chunked AES-256-GCM, so `BACKUP_FORMAT` stays 3 and an older build says "not a backup" for an encrypted file. The key comes from PBKDF2-HMAC-SHA256 (`javax.crypto` has no scrypt or Argon2) with the rounds that OWASP currently advises, 600,000 in 2023, which the thread checks again. Chunks, not one GCM call, because one GCM message is checked only at its end, so a backup as large as its photos would have to be held whole, or released before it is checked; chunks bound to their place do neither (the construction of Tink's streaming AEAD, without the library). No password is stored and none can be recovered: the screen says so before it encrypts |
| Screenshots and lock (proposed) | Screenshot blocking (`FLAG_SECURE`, also hides the recent-apps view and blocks screen recording) is a Settings switch, off by default, since the owner sends screenshots with bug reports. The app lock is a Settings switch too: fingerprint, face or the device PIN, pattern or password, asked at start and when the app returns after more than a minute in the background. It is a gate on the screens, not encryption: the database and photos stay as they are, protected by Android's own file encryption. The lock covers the screens without destroying their state, so a scan or an edit survives it; a phone without a screen lock cannot switch it on, and one that loses its screen lock starts the app unlocked |

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 7.1 | CSV export: a "CSV" button beside "Create PDF" on the report screen, same account, period and tag choice, with a switch for the photos (then a ZIP); the writer, the quoting and the formula guard are in `:core`; the file goes through the system file picker, opened with `"wt"`; amounts and rates are the ones the PDF totals use | Sonnet, Extra | Unit tests cover quoting (comma, semicolon, quote, line break, umlauts), the formula guard, a pending rate, a share and an expense without a category or tags; a CSV with photos holds every page of every expense under the name its row gives; the rows add up to the PDF's total |
| 7.2 | Search and filter on the expense list: a search field, and filters for date range, amount range (in the account's currency; a pending row has none and stays out while a range is set), category, tag and receipt currency; the total of what is shown, counted as the report counts it, with its number of expenses; the choice survives opening an expense and coming back, not leaving the account | Sonnet, Extra | A search for a word that only an OCR line holds finds the expense, and one for a coordinate-sized number does not; "ärzte" finds "Ärzte"; each filter and a mix of them show the right rows and total; unit tests for the matching and for the total; no schema change |
| 7.3 | PDFs and the Share menu: "Choose a PDF" in Add expense (system file picker, no permission); an intent filter for `ACTION_SEND` and `ACTION_SEND_MULTIPLE` of `image/*` and `application/pdf`, handled also while the app is open and after process death; pages rendered at about 150 dpi to the scan cache and read from their embedded text where they have it, otherwise like any scan; a PDF of several pages, or several shared files, ends on the Pages screen, a single image or page goes to the review | Sonnet, Extra; Opus reviews the manifest and the handling of what other apps send | A one-page and a three-page PDF from the file picker, and an image and a PDF shared from another app, end as expenses with the right pages and one merged reading; a PDF with text reads without the helper, a scanned one with it; a corrupt, empty or password-protected PDF and an unreadable image give a message and no crash; no new permission; no dependency unless the owner agreed to one; unit tests for the page cap, the rendering size, the mapping of text bounds to lines and the garbage check |
| 7.4 | Duplicate warning: on saving a new expense, and on an edit that changes date, time, total, currency or merchant, a dialog when the account already holds one with the same date, time (none equals none), receipt total, currency and merchant (case and accents ignored, empty equals empty); "Save anyway" or "Cancel", never blocking; the query narrows by account, date, total and currency, the rest is compared in app code; Copy and Move are deliberate and not checked; no image fingerprints (owner, 2026-12-16) | Sonnet, Extra | A second save of the same receipt warns and names the earlier one; a different time, total, currency or merchant does not; saving an expense next to itself does not; unit tests for the match rules |
| 7.5 | Encrypted backup: "Password" on the backup screen with a repeat field and the warning that a lost password cannot be recovered, the envelope above in `:core` with a fixed test vector, restore that recognizes the envelope, asks for the password and unpacks to a temporary file before the usual restore | Opus, Extra; Opus reviews the cryptography and the restore path | A round trip with a password restores the same data; a wrong password, a changed byte, a cut-off file and swapped chunks are refused and change nothing; a plain backup of 1.1 and a backup made without a password still restore; the unit tests include a known-answer test; no new dependency |
| 7.6 | Backup reminder: the time of the last backup in preferences, shown on the backup screen and, when the account list has expenses and the last backup is older than the chosen days (Never, 7, 30 or 90, default 30), as a line on the accounts screen that opens the backup screen; no notification and no background work | Sonnet, Extra | A new install with expenses and no backup shows the line, a backup removes it, "Never" hides it; a restore does not count as a backup; unit tests for the due rule |
| 7.7 | Screenshot blocking: the switch in Settings sets `FLAG_SECURE` on the activity window and on the windows of the dialogs, the photo viewer among them, and takes effect at once | Sonnet, Extra | With the switch on, a screenshot and the recent-apps view show nothing of the app, the photo viewer included; with it off they work as before; the choice survives a restart |
| 7.8 | App lock: the switch in Settings, `USE_BIOMETRIC` in the manifest (approved by the owner, 2026-12-18), the platform's `BiometricPrompt` with biometrics or the device credential, an overlay that hides the screens and keeps their state, lock after more than a minute in the background, no lock on a phone without a screen lock; the Settings text says what the lock does not protect | Sonnet, Extra; Opus reviews the lock | With the lock on, start and return after a minute ask to unlock and show nothing behind it; a scan or edit open before the lock is still there after it; Back and the share target cannot get around it; the lock switches itself off when the phone loses its screen lock; the only new permission is `USE_BIOMETRIC` |
| 7.9 | README and NOTES.md: the README's feature list, NOTES.md for the CSV columns, search, PDF import, the envelope and its limits, the reminder and the lock, and the status list of this plan | Sonnet, Extra | The README names every new feature; NOTES.md states nothing that phase 7 made false |

Order: 7.1, 7.2 and 7.5 touch different files and may run together. 7.3 follows 7.2, since both change the list's menus and the add flow; 7.6 follows 7.5 (the backup screen); 7.4 may run beside either, as it touches only the save path. 7.7 and 7.8 come after 7.6, because all three add rows to Settings, and 7.8 after 7.7, since both change what the activity does at start. 7.9 comes last. Every package opens its PR into `phase-7`.

G7 follows 7.9: a release build for the owner and the `phase-7` → `main` PR with the gate's test steps as a comment. No schema change, so the build installs over the G6 build, nothing is emptied and G6 backups still restore.

### Phase 8: the test protocol (planned 2026-12-18)

Starts after v1.2.0. The owner asked for a complete test protocol: automated tests that run on a real phone and on emulators, and documents that say how to do by hand what cannot be automated. The build of the full run, automated and manual, registers code coverage that standard tools can show; the release build of the same commit is tested only by the automated tests and a short list of the manual ones that matter most. A pristine emulator or phone may be assumed. Phase 8 builds on issue #170 and adds no app feature.

| Decision | Choice |
| --- | --- |
| Tool (owner, 2026-12-18) | Maestro (Apache 2.0), version 2.13.0, installed on the host: flows are YAML files in `maestro/` that tap through the app over adb, so the same flow runs on an emulator, on the phone and against a minified, signed release APK; the app gains no dependency. Android's own UI tests (Espresso, Compose) give coverage out of the box but are awkward against the release build, which is the reason for Maestro |
| Levels | The JVM tests as before (`:core`, `:app`), the Maestro flows, and the manual tests in `TESTING.md` (camera, biometrics, real receipts, the rate lookup against the live API, a spreadsheet, other apps, GrapheneOS). A test that a flow can do is a flow, so the manual list stays short |
| Two builds | Full run: the `coverage` build (the debug build with JaCoCo counters, signed with the debug key), automated and manual. Release run: both signed APKs of the release, the same flows and the smoke list of manual tests (marked R in `TESTING.md`). Neither can update the other: the device is wiped between them |
| Coverage | AGP instruments the classes of `:app` and `:core` in the coverage build; its `CoverageProvider` (only in that build) writes the counters to `files/coverage` every few seconds and on `content call`; `scripts/coverage-pull.sh` pulls them, also after every flow; `:app:coverageReport` writes HTML and XML. Unit-test coverage of `:core` comes from the Gradle JaCoCo plugin; both sets of counters can go into one report. The OCR helper is not measured: it is a thin shell around ML Kit, which the self-test and the scan flows exercise |
| Emulator | An API 35 `google_apis` x86_64 image on GitHub's Linux runners with KVM (`reactivecircus/android-emulator-runner`, Apache 2.0), a build with `-Pabi=x86_64` (the APKs hold arm64-v8a only otherwise). The cloud sessions have no KVM: a flow can be tried only in CI, and the runner script prints the screen after a failed flow so that a selector can be fixed from the log |
| Data | Invented receipts and PDFs in `maestro/data` (text-only sources, a generator, outputs committed), all checked against the parser; never a real receipt. The flows use EUR accounts and receipts, so none needs the rate lookup, and Android's English (US) language |
| Not automated | The camera (a virtual scene is no receipt), fingerprint and device-credential prompts, real receipts and their misreads, the exchange-rate API, how a PDF or CSV looks in another program, and anything that needs a second app. They are in `TESTING.md` with steps and expected results |
| Unchanged | The app, its permissions, dependencies and network use, the OCR service and the schema. A package that finds it must change one stops and asks |

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 8.1 | Coverage build: a `coverage` build type of `:app` (debug build, JaCoCo counters in `:app` and `:core`), `CoverageProvider`, `-Pabi` for emulators, `scripts/coverage-pull.sh`, `:app:coverageReport` and `:core:jacocoTestReport` | Sonnet, Extra | `assembleCoverage` builds and the APK holds instrumented classes; a report of pulled counters shows covered lines; `test assembleDebug assembleRelease` still build |
| 8.2 | Runner and data: `scripts/maestro-device.sh` (installs the APKs, runs the flows, pulls the coverage after each, prints the screen after a failed one, `--explore`), the invented receipts and PDFs with their generator, subflows | Sonnet, Extra | One command runs the flows on an emulator or a phone and leaves JUnit files and the coverage in `build/` and `app/build/coverage` |
| 8.3 | CI: `maestro.yml` runs the flows on an emulator against the coverage build and a release build, reports the coverage in the job summary and keeps the files as artifacts | Sonnet, Extra | A PR shows both jobs green, with the coverage table in the summary |
| 8.4 | Flows: accounts, expenses by hand, categories and tags, search and filter, duplicate warning, copy and move, settings, the OCR self-test (all without a picker), then the photo picker, several photos and the Pages screen, PDF import, the Share menu, reports (PDF and CSV), backup and restore (plain and encrypted) | Sonnet, Extra | Every flow passes in both CI jobs; what could not be automated is in `TESTING.md` with the reason |
| 8.5 | `docs/TESTING.md`: the levels and builds, setup of an emulator and a phone, running and reading coverage, the list of automated flows, the manual tests with steps and expected results, the release smoke list, the form for the gate's result | Sonnet, Extra | Someone who has not seen the project can run the protocol from the file alone |
| 8.6 | README, NOTES.md, ENVIRONMENT.md and AGENTS.md: the "no emulator" lines say where an emulator runs (CI only), how to run the flows, what the new scripts and the `coverage` build are, the status list of this plan | Sonnet, Extra | NOTES.md and ENVIRONMENT.md state nothing that phase 8 made false |

Order: 8.1 and 8.2 first, then 8.3, which needs both; 8.4 follows 8.3, because a flow can be tried only in CI; 8.5 may run beside 8.4; 8.6 comes last. G8 follows 8.6: the phase PR into `main` with the gate's test steps as a comment; the owner runs the protocol on the phone. G8 tests a release candidate, the draft that the usual release run makes from the phase's last commit; phase 8 adds no app feature, so publishing it is the owner's choice.

### Phase 9: more of the manual tests as flows (planned 2026-12-19)

Starts after phase 8 was merged into `main` (2026-12-19). The owner asked to run by machine what the protocol leaves to a person, wherever an emulator can do it: first the reports and the privacy tests (9.1, PR #180), then the rest of the list. Phase 9 adds no app feature; the one change of the app is the fix of two bugs that its Android 13 run found (9.9).

| Decision | Choice |
| --- | --- |
| Which tests | Every manual test that adb and Maestro can do on an emulator: permissions (`pm revoke`), rotation and "Don't keep activities", airplane mode, the clock, dark mode and font size, removing and installing the helper, a share of several images, generated PDFs. What stays manual: the camera (C1 to C3, C8), the live rate at 17:00 Berlin time (R4, 9.8 does R1 and the Sunday), the photo viewer's pinch (A5), how a report looks and the owner's own bills (O1, O3, O6), GrapheneOS (S5, A6) and a real fingerprint |
| Parallel CI | The flows start from a clean app and do not depend on each other, so CI builds the APKs once per build type and runs every Nth flow on each of N emulators; the coverage counters of all shards go into one report. N is one number in `maestro.yml`: 8, which makes 16 emulator jobs for the two builds, below the 20 concurrent jobs of GitHub's free plan. The checks of a PR change their names (`flows (coverage, 3)` and so on) |
| Settings of the phone | A flow that changes a setting of the phone puts it back, also when it fails, as the runner does for the animation scales and the PIN, since the owner runs the flows on their own phone |
| Branches | `main` <- `phase-9` <- `wp/9-<slug>`; PR #180 is 9.1 and has a branch of its own. Work PRs may be merged into `phase-9` once CI is green (AGENTS.md); the owner merges `phase-9` into `main` after G9 |
| Unchanged | The app, its permissions, dependencies and network use, the OCR service and the schema. A package that finds it must change one stops and asks (the owner allowed the two fixes of 9.9, 2026-12-19) |

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 9.1 | Report and privacy flows (PR #180): the demo backup, `scripts/check-report.py`, flows 17 to 24 (reports, screenshot block, app lock, a share and a backup behind the lock), the runner's parts, PIN and share functions | Sonnet, Extra | Every flow passes in both CI jobs; the tests they replace are gone from `TESTING.md` |
| 9.2 | Sharded CI: a build job per build type, the flows on N emulators each (`--shard I/N` in the runner), one coverage report from all shards | Sonnet, Extra | A PR's flows run in about 20 minutes instead of 50, the coverage table still sums all flows, and no flow runs twice or not at all |
| 9.3 | Capture flows (PR #183, flows 25 to 32): the camera permission refused for good and then allowed (C4), eleven images from the picker (C5), rotation and "Don't keep activities" on the review and the Pages screen (C6), the OCR helper removed and installed again (C7); the same PR holds the flows of R2 and R3 (9.4) and of B3 and the order of A3 (9.5), which needed the same runner functions | Sonnet, Extra | Each flow passes in both CI jobs |
| 9.4 | Rates and the system: 24-hour time, dark mode and the largest font (A4); airplane mode (R2) and a rate typed by hand (R3) came with 9.3 | Sonnet, Extra | Each flow passes in both CI jobs, and the phone's settings are back after a failed flow too |
| 9.5 | Backup and install: the upgrade check, `upgrade.yml` (B4, update and backup of the build before; the key of a real release stays A3); the backup reminder (B3) and the two APKs installed in either order (A3) came with 9.3 | Sonnet, Extra | Each flow passes in both CI jobs |
| 9.6 | Share and PDFs: a PDF shared to the app (A1; several images cannot be sent with `am start`, so they stay manual); invented PDFs of several pages, more than ten, rotated, empty and password-protected (A2); the fingerprint of the app lock (S2) stays manual: an emulator needs the Settings app driven to enroll one, and the PIN flows 21 to 24 use the same system prompt | Sonnet, Extra | Each flow passes in both CI jobs, or `TESTING.md` says why one cannot |
| 9.7 | README, NOTES.md, TESTING.md (the manual list and the release smoke list shrink to what is left) and AGENTS.md | Sonnet, Extra | They state nothing that phase 9 made false |
| 9.8 | The live rate lookup (R1, and R4's Sunday): a workflow of its own, `rates.yml`, started by hand and once a week, never a check of a PR. A CHF receipt dated a fixed past working day and a Sunday are saved against api.frankfurter.dev, and the rate shown is the one the ECB published then (past rates do not change). The app's one request and its source stay as they are; the request carries only currency codes and a date | Sonnet, Extra | The workflow passes twice in a row; `TESTING.md` says that R1 and the Sunday are automated and that only "today before and after 17:00 Berlin" stays manual |
| 9.9 | Other Android versions and a language: a workflow of its own, `compat.yml`, started by hand and once a week, runs the flows on API 33 (the minimum) and 36, and a set of flows with the system language German (the app has English strings only, so this checks number and date formats) | Sonnet, Extra | The flows pass on both versions, or `TESTING.md` lists the ones that differ and why; the German set passes |
| 9.10 | A large report: a generated backup with hundreds of photos for O6, to see the report or the message "Not enough memory for the photos" | Sonnet, Extra | The expected result after at most three CI rounds; otherwise the package is dropped (owner, 2026-12-19) and O6 stays manual |

Order: 9.1 is open already; 9.2 comes next, because it makes every later CI run shorter; 9.3 and 9.5 (the upgrade check) follow, then 9.8, 9.9 and 9.10 in that order (owner, 2026-12-19), then 9.4 and 9.6, since a flow can be tried only in CI; 9.7 comes last. G9 follows 9.7: the phase PR into `main` with the gate's test steps as a comment; the owner runs the flows and the remaining manual tests on the phone. Phase 9 adds no app feature, so no release candidate is needed; the next release carries the two fixes for Android 13 and 14.

### Phase 10: flows for the lines that are still uncovered, and the open issues (planned 2026-12-21)

Starts after phase 9 was merged into `main` (2026-12-21). At G9 the owner ran every flow and the manual tests with the coverage build and pulled the report (5,124 lines, 378 uncovered). Reading the uncovered lines one by one, and counting the lines of the app's unit tests, which `./gradlew test` had not run since the coverage build (10.1 re-enables them), gave 306 lines: about 190 that a flow can reach, about 115 that none can (error and cancel paths, the live camera, callbacks of the system, closing lines that JaCoCo counts apart) and 3 that are dead or need a look at the parser. The owner chose six groups of the reachable lines (2026-12-21) and asked that a new flow cover only what no other flow covers. Then the owner asked to put the open issues into the phase: first the bugs, then the enhancements that the user sees, then everything else.

| Decision | Choice |
| --- | --- |
| Which issues | The bugs #203 (a dialog or the viewer restored after the app was restarted lies above the lock screen), #206 (two labels at the largest font) and #205 (a PDF with a text layer is read by OCR on Android 15 and later); the enhancements #201 (the spelling of a known merchant, zeroes in a word) and #173 (masking more digit shapes in the misread report); the rest: #169 (names of the APKs) and #167 (PDFs in an isolated process). Left out: #76 (languages), which needs the owner's decisions on the languages and real receipts of some of them; moving the texts into string resources, its first step, may be a phase of its own |
| Which lines | The pages of a bill (Add photo, Remove, the viewer from the Pages screen), the misread report, the form and its pickers (date, time, the fractions of a share, the swipe hint), the filter and the labels (tag and category rename and delete, the empty states, a new category from the form, the amount and date filters, a search without a match, the currency filter), a broken file (a damaged picture, a picture chosen as a backup, the backup password switched off) and the self-test (its photo check and its report). Left out: the unit-test lines, the PDF that cannot be drawn and the text layer of a PDF (#205 has its own package) |
| Where | A step goes into the flow that already has the screen, so that no flow runs the same path twice; a new flow only for what has no home: the restart behind the lock (flow 40, 10.2), the form and its pickers (flow 41) and the broken files (flow 42) |
| Invented data | Like the other flows: pictures and PDFs drawn from invented text by `maestro/data/generate.py`, and text-only fixtures with invented names; no receipt of the owner's |
| Branches | `main` <- `phase-10` <- `wp/10-<slug>`. Work PRs may be merged into `phase-10` once CI is green (AGENTS.md); the owner merges `phase-10` into `main` after G10 |
| Release | The phase changes the app, so it ends as a release candidate: the draft that the release run makes from the phase's last commit. The owner decides after G10 whether to publish it; A3 (the two APKs in either order) is done on it |
| Unchanged | Permissions, dependencies, network use, the OCR service and the schema. 10.5 and 10.6 change the parser or its masking: Opus builds and reviews them. A package that finds it must change one of the unchanged stops and asks |

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 10.1 | The unit tests of `:app` run again: the block that disabled them for the coverage build goes, and `TESTING.md` says how to add their coverage | Sonnet, Extra | `./gradlew test` runs `:app:testCoverageUnitTest` in CI (233 tests) |
| 10.2 | #203: a dialog or the viewer that the system restores after a restart no longer lies above the lock screen | Sonnet, Extra | Flow 40 starts the app locked with the photo viewer restored and sees only the lock screen; the lock flows still pass |
| 10.3 | #206: the labels "Currency" and "Top and bottom" at the largest font | Sonnet, Extra | Both read whole at the largest font; flow 36 checks what it can |
| 10.4 | #205: find why the owner's PDF is read by OCR, then fix it | Sonnet, Extra | An invented PDF of that kind (real text, embedded fonts mapped to Unicode, hundreds of letters and digits a page) is read from its text layer on Android 15 and later; if the cause is the device, the issue says so |
| 10.5 | #201: the form starts with the stored spelling of a known merchant, and a run of zeroes beside letters is read as O | Opus, Extra | A fixture with an invented name and a targeted fix; `:core:test` passes; an Opus review before the merge |
| 10.6 | #173: mask phone, tax and garbled IBAN shapes in the misread report | Opus, Extra | The shapes are masked and `MaskingTest.maskedFixturesParseAsBefore` still holds; an Opus review before the merge |
| 10.7 | #169: name the APKs `sliptrail-<versionName>.<versionCode>.apk` and `sliptrail-ocr-<versionName>.<versionCode>.apk` (`-debug` for debug builds) | Sonnet, Extra | The workflows, `check-ocr-apk.sh` and the docs follow, and the release run attaches the new names |
| 10.8 | Pages and the misread report: flow 15 opens a page in the viewer, adds a photo, removes one, and opens the report from the review, with the question of which page when several were read | Sonnet, Extra | The flow passes in both CI jobs |
| 10.9 | The form and its pickers: flow 41 (the date and the time picker, a custom fraction, the swipe hint while a change is unsaved), and a new category made from the form in flow 5 | Sonnet, Extra | The flows pass in both CI jobs |
| 10.10 | The filter and the labels: rename and delete a tag and a category and their empty states (flow 4), the amount and date filters and a search without a match (flow 6), the filter by receipt currency (flow 30) | Sonnet, Extra | The flows pass in both CI jobs |
| 10.11 | Broken files: flow 42 chooses a damaged picture and a picture as a backup, shares a damaged picture, and switches the backup password off | Sonnet, Extra | The flow passes in both CI jobs |
| 10.12 | The self-test: flow 1 checks a picked photo and copies its report, and flow 28 runs it without the helper | Sonnet, Extra | The flows pass in both CI jobs |
| 10.13 | #167: PDFs open in an isolated process, behind the existing `PdfPages` seam | Sonnet, Extra | The "Done when" of the issue; an Opus review, since it adds a bound service like the helper's. Dropped, and the issue stays open, if it does not pass after at most three CI rounds (as 9.10) |
| 10.14 | README, NOTES.md, TESTING.md (the flows table and the coverage steps) and AGENTS.md | Sonnet, Extra | They state nothing that phase 10 made false |
| 10.15 | CI: the flows of each build start as soon as that build is done, and the coverage report waits only for the coverage flows (owner's idea, 2026-12-21) | Sonnet, Extra | The run of the PR is shorter than the 20 to 21 minutes before, and the names of the checks are the same |
| 10.16 | The release run also builds the coverage app and the helper for the phone (arm64, one debug key) and attaches them to the release (owner, 2026-12-21) | Sonnet, Extra | The draft of the phase lists four APKs, the coverage pair among them |
| 10.17 | The counters of the unit tests are kept as a CI artifact, and `TESTING.md` says how to add CI's counters to those of a phone (owner, 2026-12-21) | Sonnet, Extra | The `test` run lists `unit-test-counters`, and the steps name what the report needs |

Order: 10.1 first, so that every later PR runs the unit tests of `:app`; then the bugs 10.2 to 10.4, the enhancements 10.5 and 10.6, and the rest, 10.7 to 10.13, where 10.13, the biggest, comes last; 10.14 comes after them, and 10.15 to 10.17 after that, so that the draft release has them. A flow can be tried only in CI, so a flow that fails must not hold the others back: one PR each. G10 follows 10.14: the phase PR into `main` lists `Closes #N` for every issue the phase fixed and carries the gate's test steps as a comment; the owner runs the flows, tries the fixes on the phone, pulls the coverage and reads it, and does A3 on the draft.

### Phase 11: German, and the choice of language (planned 2026-12-23)

Starts after phase 10 was merged into `main` (2026-12-23). The owner asked for the app and its reports in German next to English, and for a report in a language other than the app's; #76 collected the question of languages. The work goes in two stages (owner, 2026-12-23): first every English text into resources and the code made language-neutral, with no change for the user, then German and the choice of language.

| Decision (owner, 2026-12-23) | Choice |
| --- | --- |
| Two stages | Stage 1 puts every English text into resources and makes the code language-neutral. It changes nothing for the user, and the 42 flows, which match English text and run on a phone set to English, prove it. Stage 2 adds German and the choice of language. There is no gate after stage 1; a draft release can be made on request |
| Languages | English, which stays the source, and German. A third language later is a `values-xx` folder, one entry for the report texts and a check of the parser's keywords, and no other code. Latin script, left to right, stays the rule of #76. #76 stays open for more languages: the phase's PRs say `Refs #76` |
| Any language | A language is data, not code. Texts that count something are plural resources with every form a language needs, no sentence is built by joining pieces, numbers, dates and money follow a locale that is passed in, and the report's texts sit behind one interface with one entry per language |
| App language | Android's per-app language: `locales_config.xml` lists English and German, so Android's own language page for SlipTrail works, and Settings gets a Language row (System default, English, Deutsch) that switches the whole app at once through the platform's `LocaleManager`. No permission, no dependency. Both come in stage 2 |
| Report language | Chosen on the report screen: App language (the default), English or Deutsch, remembered with the other report options (preferences, not backups). It sets the report's texts, the CSV headings, the money format and the month name in the period. Dates stay 2026-11-05 and times stay HH:mm (#114 stays open). The CSV's values stay machine-readable: decimals with a dot. The report's locale is its language with the region of the app's locale (German on Switzerland reads 1’234.50, on Germany 1.234,50), DE without a region |
| Where texts live | In string resources, one file per language, with plurals where a text counts something. Code outside the UI that makes a message (the import problems, the page-cap note, the backup summary) hands over a resource id and its arguments, not a sentence. A unit test compares every language folder with the English one (keys, placeholders, plural forms), and a CI check fails on a text literal in the UI code. From then on every new text goes into both languages |
| Wording | German with "du", written by Claude and read by the owner at the gate. It starts with the key terms for the owner's OK (account, expense, receipt, category, tag, share, page, report), written over the complete English file |
| Own names | Categories and tags appear as typed, in the app and in every report; the owner names the few that matter in the language reported in. The starter categories (four ordinary rows, not built in) are written in the app's language when a database is created (German: Essen, Unterkunft, Transport, Sonstiges); existing databases are not touched. Names per language are a later addition if the owner misses them: two small tables, so schema 5 with a `Migration(4, 5)`, a test and a restore that still reads format-3 backups, which can also give the four starters their German names. The reports take names as plain text from one function, `toReportExpense()`, so `:core` needs no change; the report would then group and filter by id, not by name |
| Review hints | The "Not sure: …" reasons on the review screen come from `:core` as English sentences stitched from parts. They get a key-and-arguments seam that renders today's English, so the parser's output, its fixtures and the misread report do not change; Opus builds and reviews it, and it can be dropped without hurting the rest |
| Stays English | The misread report and its header, the self-test's output, messages that the OCR helper returns, log lines, the license texts and the app's name. The helper has no screens of its own |
| Branches | `main` <- `phase-11` <- `wp/11-<slug>`. Work PRs may be merged into `phase-11` once CI is green (AGENTS.md); the owner merges `phase-11` into `main` after G11 |
| Release | The phase changes the app, so it ends as a release candidate: the draft that the release run makes from the phase's last commit |
| Unchanged | Schema, permissions, dependencies, network use, the OCR service and what the parser reads. A package that finds it must change one stops and asks. Not in the phase: other languages, translating receipts or comments, right-to-left scripts, a time format choice for the report (#114) |

Stage 1: English in resources, code made language-neutral. There is no German yet.

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 11.1 | One source for the app's locale: an `AppLocale` read from the activity's configuration replaces every `Locale.getDefault()` in `:app` (the four direct calls in `Format.kt`, `ReportScreen.kt` and `PdfReport.kt`, and the formatters that use the default without naming it), and callers pass the locale on to `:core` | Sonnet, Extra | No `Locale.getDefault()` is left in `:app` outside `AppLocale`; flow 33 passes and also reads the German formats after an expense was typed in, which it could not before (NOTES.md, "R8"); the app runs as before |
| 11.2 | Strings I: `UiText` (a resource id with arguments or a plural) for messages that code without a `Context` makes; `StringsTest` (every language folder against the English one: keys, placeholders, plural forms; it passes while there is only English); a CI check, like `check-apk-api.sh`, that fails on a text literal in `Text(`, `label`, `title` or `contentDescription` and on a hand-built plural; the rule in AGENTS.md that every text goes into resources; then Accounts, Settings (without the language rows), About, Categories, Tags, the lock screen and the backup reminder | Sonnet, Extra | The English text is byte-identical, so the 42 flows pass; the check fails on a literal planted in a test commit and passes on the files done so far |
| 11.3 | Strings II: the expense form, review screen, expense list, filter and search, the duplicate dialog, the share chips and the check texts; the starter categories take their names from resources when a database is created (English only so far; the callback gets the names) | Sonnet, Extra | Every text on these screens is in resources; the 42 flows pass; a new database has the same four English categories as before, and a restored or existing one is unchanged |
| 11.4 | Strings III: the in-app camera, the permission screens, the Pages screen, the photo viewer, the Shared screen, and the import problems raised by `ReceiptScanner`, `PdfPages` and `PageList` (22 messages and the page-cap note) | Sonnet, Extra | The same as 11.3 for these screens; an import problem is turned into text when it is shown, not when it was raised |
| 11.5 | Strings IV: the backup and restore screens, the report screen, the labels of the self-test (its output stays English) and everything that is left; the counted texts (about 20 `if (n == 1)` places) become plural resources | Sonnet, Extra | The CI check passes with no exceptions; every counted text is a plural resource; the 42 flows pass |
| 11.6 | Report texts in `:core`: a `ReportTexts` interface with the English entry (the table headings, the footnotes, "By category", "No category", "Page X of Y", the captions, the counts with the language's plural rule), used by `layoutReport` and by the CSV's heading row, and a report locale made from a language and the app's region | Sonnet, Extra | The English PDF and CSV are unchanged (the layout tests pin them); unit tests for the locale and for the plural rule |
| 11.7 | Review hints: `Evidence` carries its reason as parts (a key and arguments) that render to exactly today's English, and the review screen's "Not sure: …" reads them from resources; the misread report stays English | Opus, Extra; Opus reviews the parser diff | The base-and-branch diff of every fixture's four fields and every reason is empty; the review screen shows the same English as before. Dropped, with the reasons staying English, if it does not pass after at most three CI rounds (as 9.10 and 10.13) |

Stage 2: German and the choice of language. It starts when stage 1 is merged into `phase-11`.

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 11.8 | German texts of the app: the key terms for the owner's OK first, then `values-de` for every screen, the German starter categories and, if 11.7 was done, the German review hints. One PR with a commit per area, since the test wants the German file complete | Sonnet, Extra | `StringsTest` passes with a complete `values-de`; the PR lists the German beside the English, screen by screen, for the owner to read |
| 11.9 | German report texts: `ReportTexts` for German and the German CSV headings | Sonnet, Extra | Layout tests with the German texts on A4 and Letter at the narrowest and widest margin show no heading cut off and the footnotes within their two lines; the English output is unchanged |
| 11.10 | Language choices: `locales_config.xml` with its manifest attribute, Settings → Language, and "Language of the report" on the report screen (App language, English, Deutsch), remembered, which drives 11.6 and 11.9 | Sonnet, Extra | Switching the language in Settings changes the whole app at once and keeps a form that is open (as a rotation does); a report in German from an English app and one in English from a German app read right, in the PDF and the CSV |
| 11.11 | Flows: 33 becomes a German-UI flow (words and formats, also after a typed expense); a flow for the report language (app English with a German report, app German with an English report: the PDF text through `pdftotext` as in flow 17, and the CSV heading); the Language row in flow 9 | Sonnet, Extra | The flows pass in both CI jobs and in `compat.yml` on Android 33 and 36; all other flows run in English as before |
| 11.12 | README (languages and how to add one), NOTES.md (the decisions, the rule that no text is a literal, how to add a third language), TESTING.md (the German walk-through at the gate, the flow table) and the status list of this plan | Sonnet, Extra | They state nothing that phase 11 made false |
| 11.13 | Deutsch (Schweiz), asked for by the owner on 2026-12-24 after 11.12: the language `de-CH` with `values-de-rCH` (only the texts that differ: ss for ß, «…» for „…“), the numbers Android's own for de-CH (1’460.50), the report words and locale for a tag with a region, the strings tests for a folder with a region, flow 44, the docs | Sonnet, Extra | Settings and the report screen offer it; the app and the report read ss and 1’234.50 EUR, every other text as in German; an amount typed with a point or a comma is understood; flow 44 passes in both CI jobs and in `compat.yml` |

Order: 11.1 goes first and alone, since every later package formats through it. 11.2 follows, because it brings the test, the CI check and `UiText`. 11.3, 11.4 and 11.5 run one after another as stacked PRs, since all three add to the same string file. 11.6 touches only `:core` and 11.7 only the parser and the check texts of the review screen (after 11.3), so both may run beside the strings packages. In stage 2, 11.8 and 11.9 touch different files and may run side by side; 11.10 follows both, 11.11 follows 11.10, and 11.12 comes last. 11.13 was added after 11.12 and follows it. G11 follows 11.13: the phase PR into `main` carries the gate's test steps as a comment, and the owner corrects the German then.

### Phase 12: cleanup (planned 2026-12-26)

Starts after phase 11 was merged into `main` and v1.4.0 was published (2026-12-26). Two reviews of `main` at 0311354 found six bugs, and docs and code that say something twice, wrong or unclearly (the second review is a document in the project's claude.ai workspace, "SlipTrail: redundancy and unclear docs"). Phase 12 fixes them and adds no feature.

| Decision (owner, 2026-12-26) | Choice |
| --- | --- |
| Bugs | All six, the four that touch the user's data first |
| Redundancy | Items 1, 2 and 5 to 8 of the report and its whole table of unclear wording, and then, on top, items 3 (the CI steps copied into four workflows) and 4 (the twin Categories and Tags screens). Items 9 (the Maestro probes) and 10 (small repeats) stay as they are |
| Branches | `main` <- `phase-12` <- `wp/12-<slug>`, one stack of PRs, each merged into `phase-12` once CI is green (AGENTS.md); the owner merges `phase-12` into `main` after G12 |
| Release | The phase changes the app, so it ends as a release candidate: the draft that the release run makes from the phase's last commit |
| Unchanged | Schema, permissions, dependencies, network use, the OCR service and the parser. A package that finds it must change one stops and asks |

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 12.1 | A failed save keeps the file it was replacing: a report or backup saved over an existing file holds its old content again when the save fails, and a new file is still deleted. Both screens save through one function (redundancy item 6) | Sonnet | Unit tests: a failed save puts the old content back, deletes a new file and empties one that cannot be deleted |
| 12.2 | A typed rate belongs to the currency it was typed for: another receipt currency empties the field, the saved expense's own currency brings its rate back | Sonnet | A unit test of the rule |
| 12.3 | The misread report masks the total in its table as it masks the lines, so that a card number taken for the total does not end up in an issue | Sonnet | A unit test with an invented receipt whose total is a long number |
| 12.4 | A backup or a restore goes on through a rotation: the new screen still shows it running, Back stays blocked, and its result appears; the backup reminder counts from it | Sonnet | Unit tests of the holder that keeps the task and its result |
| 12.5 | The release run goes on only if `compat.yml` and `upgrade.yml` passed, and stops when it cannot look up the last release | Sonnet | The conditions read so in `release.yml` |
| 12.6 | A rate of today is looked up once it is settled (17:00 Berlin time) while the app stays open | Sonnet | A unit test with a clock that passes 17:00 |
| 12.7 | Redundancy item 1: docs that state wrong or outdated things | Sonnet | The places of the report's table are corrected |
| 12.8 | Redundancy item 2: `AGENTS.md` and `TESTING.md` link to `WORKFLOWS.md` instead of repeating it | Sonnet | `WORKFLOWS.md` is the one place for triggers and artifacts |
| 12.9 | Redundancy item 5: one check in `:core` that a file stays in the app's folder | Sonnet | Unit tests with a path that leaves the folder |
| 12.10 | Redundancy item 7: the repository methods that only tests call go | Sonnet | The tests pass through the DAO or `updateWithRate` |
| 12.11 | Redundancy item 8: "adding a language" is in `NOTES.md`, and the README links to it | Sonnet | One list |
| 12.12 | The unclear wording of the report's table | Sonnet | Every row is reworded |
| 12.13 | Redundancy item 3: a composite action for the emulator setup and one script for the builds that the four workflows copy | Sonnet | The workflows use them and pass |
| 12.14 | Redundancy item 4: one screen for Categories and Tags, one delete dialog and one row menu | Sonnet | The flows of categories, tags and accounts pass unchanged |

Order: the bugs 12.1 to 12.6, then 12.7 to 12.12, and last 12.13 and 12.14, each PR stacked on the one before. G12 follows 12.14: the phase PR into `main` carries the gate's test steps as a comment.

### Phase 13: more cleanup (planned 2026-12-27)

Starts from `main` after phase 12 was merged (2026-12-27). Testing phase 12 found one new bug, a merchant misread on a PDF invoice, and showed that many manual tests repeat what an automated one does or could do.

| Decision (owner, 2026-12-27) | Choice |
| --- | --- |
| Manual tests | Apart from the release smoke list, none for code that an automated test can reach just as well |
| Also in the phase | The password of an encrypted backup that a rotation loses, the merchant misread, and `scripts/maestro-device.sh` on a phone with several profiles |
| Coverage from the phone | Decided last (13.11): no upload any more (owner, 2026-12-28) |
| Branches | `main` <- `phase-13` <- `wp/13-<id>-<slug>`, one stack of PRs, each merged into `phase-13` once CI is green (AGENTS.md); the owner merges `phase-13` into `main` after G13 |
| Release | A new build at the end of the phase |
| Unchanged | Schema, permissions, the app's dependencies, network use and the OCR service. A package that finds it must change one stops and asks |

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 13.1 | This plan, and G12 checked off | Sonnet | |
| 13.2 | The password typed for an encrypted backup survives a rotation, also while the file picker is open. It stays in memory and is never written with the screen's state | Sonnet | A flow has the screen destroyed while the picker is open, as a rotation does, and the backup is made |
| 13.3 | Swiss German: a unit test that every Swiss text is the German one with ss, «» and decimal points; flow 44 shows the filter's error too. L5, L6 and L7 go | Sonnet | The test and the flow pass |
| 13.4 | Flow 16 checks the strength words and "The passwords differ". B1 and B2 go | Sonnet | The flow passes |
| 13.5 | A flow takes two pages with the in-app camera on the emulator's camera. C2 goes | Sonnet | The flow passes |
| 13.6 | The photo viewer's gestures (pinch, drag, double tap, swipe, close) in an automated test. A5 goes | Sonnet | The test passes; if a pinch cannot be automated, A5 stays with the reason |
| 13.7 | The release run stops if a new APK is not signed with the last release's key. A3 and its step of the release go | Sonnet | The check passes on the last release's APKs and fails on an APK with another key |
| 13.8 | The rest of `TESTING.md`: R1, R2, R4, A2, A6 and S5 go, as automated tests cover them already; L1 and A4 become one look at new or changed screens; O1 only when report code changed, with L3 in it, and `check-report.py` fails on words that overlap; S2 needs no fingerprint; A1 says what it means; a gate lists only what no flow or test covers | Sonnet | Every manual test left has its reason |
| 13.9 | `scripts/maestro-device.sh` stops if the main profile is not in front, and asks before it removes SlipTrail from other profiles (without a terminal it stops instead) | Sonnet | A run on an emulator asks nothing |
| 13.10 | The merchant misread on a PDF invoice | Opus (parser) | Opus reviews the parser diff |
| 13.11 | Report which manual tests are left; the owner then chooses between a profile choice for the coverage upload (which also refuses an upload in which no screen ran) and removing the upload | Sonnet | The owner has chosen, and it is done |
| 13.12 | The last group of an IBAN is no longer read as the total, found in the review of 13.10. It can be left out of the phase | Opus (parser) | Opus reviews the parser diff |
| 13.13 | What the phone runs of the 1.4.1 flows found: flows 10 and 36 failed, and a copied log was full of redrawn fragments | Sonnet | Both flows pass, and a failed flow prints Maestro's last steps |

Order: 13.1 to 13.10, each PR stacked on the one before, then 13.12 while 13.11 waited for the owner, then 13.11 and 13.13. G13 follows 13.13.

### Phase 14: who gets paid back, and which reports are submitted (planned 2026-12-29)

Starts from `main` after v1.4.2 (2026-12-29). The design is #321, which the owner agreed step by step; it is not repeated here. Every package reads the issue first, and the drawings of the screens that the owner has seen ("SlipTrail reimbursement screens" in the project's claude.ai workspace). A package that has to differ from either stops and asks.

| Decision (owner, 2026-12-29) | Choice |
| --- | --- |
| Scope | Only the reimbursements of #321, without what the issue leaves out of the first version. #319 is not part of the phase, and neither is its database field |
| Order | The database first, with a review of its own and a test with a copy of the owner's data. Then the employee part, then the family part, with a possible release between the two |
| Off unless asked for | With "Track reimbursements" off, the entry in the account's menu is the only new thing. The flows of today pass unchanged after every package, which shows it |
| Branches | `main` <- `phase-14` <- `wp/14-<id>-<slug>`, one stack of PRs, each merged into `phase-14` once CI is green and the review it needs is done (AGENTS.md); the owner merges `phase-14` into `main` |
| Release | 1.4.3 is skipped, so the fixes that `main` holds since v1.4.2 ship with this phase. If the owner releases after stage 2, that is v1.5.0 and stage 3 becomes v1.6.0; if not, the whole phase becomes v1.5.0 |
| Unchanged | Permissions, dependencies, network use, the OCR service, the parser, the backup format (3) and the columns of the PDF and the CSV. A package that finds it must change one stops and asks |

#321 leaves six small questions open, which this plan answers (the owner asked for no approval of it, 2026-12-29):

| Question | Answer |
| --- | --- |
| Can a person be deleted? | Only while no expense and no payback names them; otherwise they can be renamed. Deleting them would turn what they paid into something that the account paid |
| Who paid an expense that is copied or moved to another account? | The same person if both accounts track reimbursements. Otherwise the usual payer of the account it goes to, and the account itself where tracking is off |
| What becomes of "not reimbursed" when the expense moves to another account? | It goes, because the other account has not refused it |
| What if the account pays after all what it refused in a report that is paid? | Taking "not reimbursed" off takes the expense out of that report, so the next report has it, and that report can no longer be set back to open |
| Can "Paid by" be changed later? | Yes, until the expense is in a payback, which would no longer add up |
| What if the payback of a hidden expense is taken back? | The expense shows in the list again, without its photos, because someone is out of pocket for it again |

Schema 5 (package 14.3) holds what both parts need, so that a release after stage 2 needs no second migration. Every existing row gets the value that means "nothing to pay back", so nothing changes until an account tracks reimbursements.

- `Person`: a name, unique ignoring case as for categories. The user is the first row, made by the migration and with every new database, and shown as "Me" in the app's language.
- `SubmittedReport`: account, date, total as submitted, state (open, paid or rejected), and whether one of its expenses has gone into a later report, after which it cannot be set back to open.
- `Payback`: account, date, who paid (null for the account), who received it, total, and the submitted report it belongs to, if any. `PaybackExpense` links it to its expenses.
- `Account`: the setting with its three values. `Expense`: who paid (null for the account), its submitted report, "not reimbursed" and "hidden". `ExpensePhoto`: whether the photo was removed on purpose.
- Who is out of pocket, who owes them and what is not submitted yet are not stored. They follow from who paid, the paybacks and the state of the report.

14.3 may still correct this list. After 14.4 the schema is fixed: a package that finds it must change it stops, and until the first release with schema 5 the correction is a package of its own, done and reviewed by Opus.

Stage 1: the database. No screen changes.

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 14.1 | This plan | Opus | It is merged into `phase-14` |
| 14.2 | A restore opens the database in the backup with Room, which can migrate it, before it copies the rows, and refuses an older backup only if there is no migration for it. The schema stays at 4. It comes before 14.3, because ten flows restore a backup of schema 4 and would fail with the new schema otherwise | Opus (schema); Opus reviews | Unit tests: a backup of schema 4 restores as before; one of schema 3 and one of a newer schema are refused with the texts of today and change nothing. The flows pass |
| 14.3 | Schema 5 with `Migration(4, 5)`, `5.json` and the new tables in `TABLES`. A copy of an expense starts without a report, a payback and the two marks; an expense moved to another account leaves a rejected report. A removed photo does not count as missing in a backup or a restore (the PDF and the CSV follow in 14.9, before a photo can be removed) | Opus (schema); Opus reviews | A test migrates a database made from `4.json`, with rows in every table, and Room accepts it; a backup of schema 4 restores, in a unit test and in the flows, whose demo backup stays at schema 4; `upgrade.yml` passes |
| 14.4 | The rules on top of the tables, without a screen: in `:core` who is out of pocket and who owes them, in the repositories what submitting a report, marking it as paid or rejected, setting it back to open, recording and deleting a payback, "not reimbursed" and hiding do. It comes before the test with real data, so that a missing column shows while the schema can still change | Opus; Opus reviews | Unit tests of every rule in #321, among them both orders of "When someone else paid for the employer" and the example of the child. The app looks and works as before |

G14a: the owner tests a build of 14.4 with a copy of real data. Stage 2 does not wait for it; what the test finds is fixed first, before the next package.

Stage 2: the employee part. An account is Off or "On, someone else pays me back", and an expense was paid by the account or by the user. Each package brings its texts in English, German and Swiss German and a flow of its own.

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 14.5 | "Track reimbursements" in the account's menu; "Paid by" on the form and the review screen, filled in from the setting; "paid by" in the rows of the list; "Owes you" under the account | Sonnet | The flow switches it on, adds an expense, reads what is owed, switches it off and finds the screens of today |
| 14.6 | The report screen: the periods "Not submitted yet" and "Owed to me", and the question whether a saved report is being submitted, which does not come up with a pending rate | Sonnet | Unit tests of what each period holds; the flow submits a report, and a second one no longer has its expenses |
| 14.7 | The Reimbursements screen, opened from the line above the expense list: what is owed, and the submitted reports with paid, rejected and set back to open. A warning before an expense of an open or paid report is changed or deleted; such an expense cannot be moved | Sonnet | The flow takes a report through all three states and back; a rejected report shows what was not resubmitted |
| 14.8 | "Mark as not reimbursed" in the menu of an expense, and the field "Reimbursement" in the filter | Sonnet | The flow marks an expense, which is no longer owed and not in the next report, and finds it with the filter |
| 14.9 | "Hide reimbursed expenses", with the confirmation that names the photos: the photos are deleted, the expenses leave the list and new reports, the filter shows them, and a choice on the report screen includes them. A page without its photo in the viewer, the PDF, the CSV and the backup | Sonnet; Opus reviews, because it deletes photos | Unit tests: only fully settled expenses are hidden, and no other photo file goes. The flow hides, finds one again, and backs up and restores without a missing photo |
| 14.10 | README, NOTES.md and TESTING.md for what stages 1 and 2 changed | Sonnet | They state nothing that the phase made false |

G14b: the owner tests it and decides on the release. With a release, `phase-14` is merged into `main` and moves on to its new tip before stage 3 starts.

Stage 3: the family part, again with texts and flows in each package.

| ID | Work package | Model, effort | Done when |
| --- | --- | --- | --- |
| 14.11 | People: add one from "Paid by", the list in Settings once there is one, and the third value of the setting, "On, I manage the money". The accounts and the list name who is owed what | Sonnet | The flow adds a person on the form and renames them in Settings; one who paid something cannot be deleted |
| 14.12 | The screen to record a payback: which expenses, from whom, to whom and when; the paybacks on the Reimbursements screen, the latest of which can be deleted. A report that is marked as paid asks who received the money if someone else paid one of its expenses. A household account that has settled everything with paybacks has no line that opens the Reimbursements screen, since it shows only while something is owed to the user or a report was submitted, so it cannot reach "Hide reimbursed expenses": this package gives it a way there (review of 14.9) | Sonnet | The flow plays the example of the child to "Settled" and both orders of an expense that a spouse paid |
| 14.13 | The report "Owed to" and the name of a person, as PDF and CSV; the filter's field "Reimbursement" offers what is owed to a person (left from 14.11) | Sonnet | The flow reads its total, and the period is gone once nothing is owed |
| 14.14 | README, NOTES.md and TESTING.md for stage 3 | Sonnet | They state nothing that the phase made false |

Order: 14.1 to 14.14, each PR stacked on the one before. G14a holds nothing up; stage 3 waits for G14b, because a release moves the branch. G14 follows 14.14: the phase PR into `main` carries the gate's test steps as a comment and closes #321, while an earlier phase PR for the release after stage 2 names it as `Refs #321`.

## Coordinator operating rules

The coordinator ran one phase at a time in the project conversation and stopped at that phase's gate. These rules apply again to phases 6 and 7 and to any other phase the owner starts for a larger batch of work; otherwise work goes as small PRs straight into `main` without them (see [`NOTES.md`](NOTES.md), "After 1.0"). Its loop:

1. Check through a first thread that the repo is reachable, the build hosts respond, and the thread has push but not admin rights on the repo (it should work as andreashuber69-agents). Anything wrong: stop and tell the user.
2. Read what came in since the last phase: gate comments on the previous phase PR and new issues.
3. Have `phase-N` created from `main` and this phase's checklist in `docs/PLAN.md` marked as started.
4. Start threads for the phase's work packages, in dependency order, one at a time, each told its model, branch and check (the next stacked on the PR before it).
5. Have an Opus thread review the risky PRs (OCR service, parser, database schema); check the rest by diff. Send fixes back to the thread, or merge into `phase-N`.
6. Build and test `phase-N`, release the build for the gate (see `AGENTS.md`), and open the PR `phase-N` → `main`.
7. Post the gate's test steps on that PR, check off the plan's checklist, and stop.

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

## Kickoff message

A phase starts with this message in the project conversation, with the phase number filled in. The project instructions, which reach the coordinator and every new thread, are in Project settings → Memory → Project instructions; [`ENVIRONMENT.md`](ENVIRONMENT.md) keeps a copy.

```
Run Phase <N> of docs/PLAN.md following its coordinator rules. I explicitly ask you to start one thread per work package with the model the plan lists. Stop at the phase's gate.
```

## Risks and fallbacks

| Risk | Fallback |
| --- | --- |
| The parser misreads some receipt layouts | Every misread becomes a fixture plus a fix; the review screen always allows corrections before saving |
| Receipt text exposed in a public repo (the repository has been public since 2026-12-16) | The misread export masks long digit runs, IBANs, phone, fax and tax numbers in groups and the letters of words the parser does not look for; a grouped number without the mark of a phone or ID number can pass through, so each fixture is masked again by hand |
| Frankfurter is unreachable or shuts down | The rate stays pending and can be typed in; the rate client is one small class to swap |
| Signing keystore lost | No more updates over the installed app; restore a ZIP backup into a fresh install signed with a new key |
| Updating from v1.0.x empties the app's data, because schema 4 has no migration (the owner's choice, 2026-12-16) | PDF reports of what is worth keeping, and a v1.0 backup ZIP, which v1.0.0 restores after the new build is uninstalled; the README says so |
| A lost backup password makes that backup unreadable, by design (phase 7) | The backup screen says so before it encrypts, and a plain backup stays the default |

## Status

The status of phases 0 to 5 as of v1.0.0, then phases 6 to 14. The coordinator checks off items when their work is merged or their gate has passed; apart from those phases, no rows are added since 1.0 (see [`NOTES.md`](NOTES.md), "After 1.0").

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
- [x] G1 passed (checked off 2026-12-10: its misreads were fixed in 2.3, its rate checks ran in G2)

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
- [x] 5.6 Brand colors: green and amber schemes in place of the system's colors, light or dark as the system selects; the top bars, the floating buttons and the chips wear them, and the scan outline is amber
- [x] 5.7 R8 for release builds
- [x] 5.8 Draft releases from v1.0.0
- [x] 5.9 README with the install steps and the license note (`LICENSE` and `LICENSE-EXCEPTION`, with the copyright line and the ML Kit exception, are already in the repo)
- [x] 5.10 R8 kept the helper's ML Kit registrars without their constructors, so every scan failed on the v1.0.0 draft; keep rule and a CI check of the helper's release APK
- [x] 5.11 Reports and backups are written with the truncating mode, so replacing an existing file leaves no old tail (G5, step 13)
- [x] 5.12 The report table has tighter columns and the note column about twice as wide at the usual margins (G5, step 14)
- [x] 5.13 Status bar icons are light on every screen (camera included) through the theme; the OCR self-test has a top bar (G5, step 18)
- [x] 5.14 The form of a new expense has a Discard button, grayed out until something is entered (G5, step 5)
- [x] 5.15 Filled buttons and the selected share chip use the icon's green in both modes (G5, step 4)
- [x] 5.16 Copy saves at once and stays on the list with a note (G5, step 11)
- [x] 5.17 Times are rounded to the minute and the latest of several times wins (G5, step 7)
- [x] 5.18 No Discard button: the back arrow on every form asks before it throws away a scan, input or edits (G5 retest, step 5)
- [x] 5.19 The primary container is the icon's green with white text, so standard controls follow the brand (G5 retest, step 18)
- [ ] Test build v0.5.0 once 5.1, 5.2 and 5.7 are in (the owner decides): the new ID, the icon and the shrunk build, plus the 4.20 and 4.21 checks
- [x] G5 passed on the v1.0.0 draft release (2026-12-13); it also covers what G4 skipped: the share on a receipt with the list and PDF totals, backup and restore, the Wise receipt of #28, the PDF letter spacing (4.20), the table header repeated on page 2 of the PDF (deferred since G2) and back after Home (4.21)
- [x] v1.0.0 published (the owner published the draft release on 2026-12-13, tag at f6586b5)

Not in 1.0: the receipt currency picker for receipts in several currencies (deferred by the owner; the "Later" line under Phase 4), and the language support of #76 (not on the owner's list for 1.0), which the report language of #75 waits for. Deferred earlier and still open: the rate checks for a Sunday receipt and for a receipt before and after 17:00 Berlin time. The table header repeated on page 2 of the PDF is checked at G5.

### Phase 6: merchant, categories, tags and several photos (planned 2026-12-16, started 2026-12-17)

- [x] 6.1 Schema 4 without a migration
- [x] 6.2 Backup format 3
- [x] 6.3 Merchant in the parser
- [x] 6.4 Pages in the parser
- [x] 6.5 Merchant and category on the screens
- [x] 6.6 Tags on the screens
- [x] 6.7 Several photos on the screens
- [x] 6.8 PDF with merchant, categories and tags
- [x] 6.9 PDF with several photos
- [x] 6.10 README and NOTES.md
- [x] 6.11 Pages of a receipt are captioned "#7, page 2 of 3", as single photos are (G6)
- [x] 6.12 Scans keep their photos: the check for photos the cache lost dropped every one (G6)
- [x] 6.13 The merchant is read from a row's largest print, with OCR's 0 for O and its space before 's corrected (G6)
- [x] 6.14 Footer dates with a space for the first dot are read, and a one-digit day that may have lost a 1 is doubted (G6)
- [x] 6.15 Category and tag names ignore case for every letter, as "Ärzte" and "ärzte" (G6)
- [x] 6.16 The built-in camera has no Camera app button; Add expense offers it (G6)
- [x] 6.17 The camera app asks for the camera permission first, a refusal for good leads to Android's settings; no Camera app button on the permission screen (G6)
- [x] 6.18 The built-in camera has Back in the top left corner (G6)
- [x] 6.19 Letting go after zooming a photo keeps it on screen (G6)
- [x] 6.20 Scan a receipt and Add photo ask for the camera permission before the in-app camera opens, with the camera app's snackbar when refused (G6)
- [x] G6 passed (v1.1.0 published 2026-12-18)

### Phase 7: the other must-haves and the should-haves (planned 2026-12-16, extended 2026-12-18)

- [x] 7.1 CSV export, optionally with the photos
- [x] 7.2 Search and filter
- [x] 7.3 PDFs and the Share menu
- [x] 7.4 Duplicate warning
- [x] 7.5 Encrypted backup
- [x] 7.6 Backup reminder
- [x] 7.7 Screenshot blocking
- [x] 7.8 App lock
- [x] 7.9 README and NOTES.md
- [x] G7 passed (v1.2.0 published 2026-12-18)

### Phase 8: the test protocol (planned 2026-12-18)

- [x] 8.1 Coverage build
- [x] 8.2 Runner and test data
- [x] 8.3 CI on an emulator
- [x] 8.4 Flows
- [x] 8.5 `docs/TESTING.md`
- [x] 8.6 README, NOTES.md, ENVIRONMENT.md, AGENTS.md
- [x] G8 passed (phase 8 was merged into `main` on 2026-12-19; checked off on 2026-12-21 at the owner's word)

### Phase 9: more of the manual tests as flows (planned 2026-12-19)

- [x] 9.1 Report and privacy flows (#180)
- [x] 9.2 Sharded CI
- [x] 9.3 Capture flows (#183)
- [x] 9.4 Rates and the system
- [x] 9.5 Backup and install (#183, #185)
- [x] 9.6 Share and PDFs
- [x] 9.7 README, NOTES.md, TESTING.md, AGENTS.md
- [x] 9.8 Live rate lookup (#186)
- [x] 9.9 Other Android versions and a language (#187, #188)
- [x] 9.10 A large report (#190)
- [x] G9 passed (phase 9 was merged into `main` on 2026-12-21). On the owner's phone, 2026-12-21: all 39 flows pass; manual tests that pass: C1 to C3, C8, R1, R2, R4 (both halves), O1, B1, B2, S1, S5, A1, A4 (two cosmetic label glitches at the largest font, #206), A5, A6; S2 passes, except that the lock screen once did not cover the photo viewer of an unsaved receipt and could not be reproduced (suspected cause #203); failed: A2, a PDF with a text layer is read by OCR on Android 15 and later (#205); deferred by the owner, not failed: A3, until the next release. The three issues are fixed in PRs into `main`. Checked again at G10, 2026-12-22 and 2026-12-23, with the draft `v1.3.0`: S2 (#203), A4 (#206) and A2 (#205) pass, and A3 passes

### Phase 10: flows for the lines that are still uncovered, and the open issues (planned 2026-12-21)

- [x] 10.1 The unit tests of `:app` run again (#210)
- [x] 10.2 Lock screen over a restored dialog (#203)
- [x] 10.3 Labels at the largest font (#206)
- [x] 10.4 PDF with a text layer (#205)
- [x] 10.5 Spelling of a known merchant, zeroes in a word (#201)
- [x] 10.6 Masking of phone, tax and IBAN shapes (#173)
- [x] 10.7 Names of the APKs (#169)
- [x] 10.8 Pages and the misread report
- [x] 10.9 The form and its pickers
- [x] 10.10 The filter and the labels
- [x] 10.11 Broken files
- [x] 10.12 The self-test
- [x] 10.13 PDFs in an isolated process (#167)
- [x] 10.14 README, NOTES.md, TESTING.md, AGENTS.md
- [x] 10.15 CI: the flows start when their build is done
- [x] 10.16 The coverage pair in the release
- [x] 10.17 The counters of the unit tests and the full coverage report
- [x] G10 passed (phase 10 was merged into `main` on 2026-12-23). On the owner's phone, 2026-12-22 and 2026-12-23, with the draft `v1.3.0`: all 42 flows pass (flow 1 after #232, which confirms the photo in the picker of the phone); the fixes by hand pass: S2 (#203), A4 (#206), A2 (#205); A3 passes. The combined coverage of the flows, the unit tests and the manual tests leaves 252 of 5,311 lines not run (95.3 %): the isolated PDF renderer, whose counters cannot be pulled, the camera, cancellation and failure paths, and a few lines left out on purpose

### Phase 11: German, and the choice of language (planned 2026-12-23)

Stage 1: English in resources, code made language-neutral

- [x] 11.1 One source for the app's locale
- [x] 11.2 Strings I: `UiText`, the test, the CI check, the first screens
- [x] 11.3 Strings II: form, review, list, filter, starter categories
- [x] 11.4 Strings III: camera, pages, viewer, imports
- [x] 11.5 Strings IV: backup, report screen, the rest, plurals
- [x] 11.6 Report texts in `:core` behind `ReportTexts`
- [x] 11.7 Review hints behind a key-and-arguments seam (may be dropped)

Stage 2: German and the choice of language

- [x] 11.8 German texts of the app
- [x] 11.9 German report texts
- [x] 11.10 Language choices: Settings and the report screen
- [x] 11.11 Flows
- [x] 11.12 README, NOTES.md, TESTING.md
- [x] 11.13 Deutsch (Schweiz)
- [x] G11 passed (the owner approved the phase PR; phase 11 was merged into `main` and v1.4.0 published on 2026-12-26)

### Phase 12: cleanup (started 2026-12-26)

- [x] 12.1 A failed save keeps the file it was replacing
- [x] 12.2 A typed rate goes with a change of currency
- [x] 12.3 The misread report masks the total in its table
- [x] 12.4 A backup or restore goes on through a rotation
- [x] 12.5 The release run stops on a check that did not pass
- [x] 12.6 A rate of today is looked up after 17:00 while the app is open
- [x] 12.7 Docs that state wrong or outdated things
- [x] 12.8 `AGENTS.md` and `TESTING.md` no longer repeat `WORKFLOWS.md`
- [x] 12.9 One check that a file stays in the app's folder
- [x] 12.10 Repository methods that only tests call
- [x] 12.11 One "adding a language"
- [x] 12.12 Unclear wording
- [x] 12.13 Shared CI steps
- [x] 12.14 One screen for Categories and Tags
- [x] G12 passed (2026-12-27, build 1.4.1.42 from `6ceb426`): the four gate steps, the live rate flow, O1, A3 and the smoke list pass on the owner's phone; today's rate after 17:00 (optional) is open. Coverage with the manual tests: 96.1 % of lines, 84.5 % of branches

### Phase 13: more cleanup (started 2026-12-27)

- [x] 13.1 The plan of the phase
- [x] 13.2 A rotation keeps the typed password of a backup
- [x] 13.3 Swiss German is tested; L5 to L7 go
- [x] 13.4 Backup flows; B1 and B2 go
- [x] 13.5 A camera flow; C2 goes
- [x] 13.6 The photo viewer's gestures; A5 goes
- [x] 13.7 The release run checks the signing key; A3 goes
- [x] 13.8 The other manual tests
- [x] 13.9 The test script on a phone with several profiles
- [x] 13.10 The merchant misread on a PDF invoice
- [x] 13.11 What is left to test by hand, and the coverage upload
- [x] 13.12 An IBAN is no total
- [x] 13.13 What the phone runs of the flows found
- [x] G13 passed (2026-12-29, build 1.4.2.44 from `a61ed8b`, published as v1.4.2): the flows on the release pair (on a phone with Android 15, without a display density override, with the flows of #310), the live rate flow, O1, the smoke list and the two checks of the phase pass on the owner's phones; at the largest font in German the form's date button broke its year and "Bis zu beliebigem Datum" took two lines, both fixed after 1.4.2 (#313). Coverage of CI: 95.8 % of lines, 83.7 % of branches

### Phase 14: who gets paid back, and which reports are submitted (started 2026-12-29)

Stage 1: the database

- [x] 14.1 The plan of the phase
- [x] 14.2 A restore can migrate an older backup
- [x] 14.3 Schema 5
- [x] 14.4 The rules, without a screen
- [x] G14a: a test with a copy of real data (on the owner's phone with build 1.5.0.47 from `8fb1d59`, which already held stages 2 and 3): the CSV and the PDF of a year are the same before and after the update from 1.4.2. The owner did not report the second restore of the old backup, into the new build; a backup made with the new build was restored at G14

Stage 2: the employee part

- [x] 14.5 The setting, "Paid by" and what the account owes
- [x] 14.6 Submitting a report
- [x] 14.7 The Reimbursements screen
- [x] 14.8 Not reimbursed, and the filter
- [x] 14.9 Hide reimbursed expenses
- [x] 14.10 README, NOTES.md, TESTING.md
- [x] G14b: the employee part, and whether it is released (build 1.5.0.47): it passes, and the owner let the release wait for stage 3, so the whole phase is v1.5.0

Stage 3: the family part

- [x] 14.11 People
- [x] 14.12 Paybacks
- [x] 14.13 The report of what is owed to a person
- [x] 14.14 README, NOTES.md, TESTING.md
- [x] G14 passed (2027-01-01, build 1.5.0.49 from `cadba26`, published as v1.5.0): the household part (on build 1.5.0.47), the flows on the release pair, the live rate flow, O1, the smoke list, a backup and its restore pass on the owner's phone. Build 1.5.0.49 was a fresh install there; the update from 1.4.2 to it ran in the release run. The owner left for after 1.5.0 the texts that break badly at the largest font in German (#341) and two changes to the layout of the PDF: "Total" and "By category" start at the left edge, and the remarks stand below both (#343). Coverage of CI: 96.5 % of lines, 84.0 % of branches
