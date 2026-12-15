# Notes

Lasting knowledge from building SlipTrail up to 1.0 (December 2026): the owner's decisions and why they were made, facts found on the phone or in library sources, the receipt parser's rules and accepted limits, how agents release and build, and what is deferred or still open. [`PLAN.md`](PLAN.md) has the plan, the work packages and their status, and [`AGENTS.md`](../AGENTS.md) the rules; this file does not repeat them, and where it seems to disagree with them, they win. [`ENVIRONMENT.md`](ENVIRONMENT.md) describes the cloud environment the agents work in.

Issue and PR numbers point to the discussion on GitHub. "Untested on a phone" means only the JVM tests and CI have run it: the cloud containers have no Android emulator, so everything on the device is checked by the owner, at a gate or on a test build.

## After 1.0

- v1.0.0 was published on 2026-12-13, at f6586b5. From then on the AGENTS.md exemption "until 1.0 is published, a database schema change needs no migration" is over: the next schema change needs a real Room migration (see [Database and backup](#database-and-backup)).
- Since 1.0, work goes as small PRs from a work branch straight into `main`, without rows in PLAN.md; the owner merges. A larger batch may get a `phase-N` branch again if the owner starts one. The project instructions say so; PLAN.md's status list ends with Phase 5.
- PLAN.md still shows "G5 passed" and "v1.0.0 published" unticked, although both happened on 2026-12-13, and "Hardening rounds" and "Test build v0.5.0" unticked, which were skipped.

## Decisions and their reasons

Privacy and architecture

- **OCR in a helper app.** The plan's first choice, ML Kit in an `isolatedProcess` service of the app, failed at G0: ML Kit's native pipeline crashed on every call inside the isolated process (also with GrapheneOS's exploit protection relaxed), while the same code ran in a normal process. So text recognition runs in the helper app `app.sliptrail.ocr`, which has no INTERNET permission (2026-12-09).
- **No background work** (2026-12-09): no WorkManager, which would add the WAKE_LOCK, RECEIVE_BOOT_COMPLETED and FOREGROUND_SERVICE permissions. Missing rates are fetched while the app is open and show as "rate pending" until then.
- **Live scan with CameraX and a detector of our own** (2026-12-10; the CAMERA permission and CameraX approved): OpenCV would add about 25 MB of native code, and ML Kit's document scanner needs Google Play services. The camera app and the photo picker stay as alternatives that need no permission.
- **Remove the OCR helper from Settings** (2026-12-10, REQUEST_DELETE_PACKAGES approved). The app does not download or offer the helper when it is missing: that would be a second network request and need "install unknown apps". Revisit if the app is ever published in a store.
- **No extra SDKs for receipts**: no barcode scanning, no chain-specific parser rules (2026-12-11). Some Swiss supermarket slips print, under their barcode, a digit line with the date (ddmmyy) and the total in minor units, but no time; it would have caught the misread date of #54, but it is one chain's layout, so #54 stays unfixed.
- **Bank-app screenshots are not a use case** (#65, closed as not planned); the date fix made for it (4.7) stays.

Reading receipts

- **The latest date wins** (2.7), with the other dates as chips on the review screen; **the latest time wins**, rounded to the minute (5.17). A receipt often shows several dates (stay dates on a hotel bill, order and payment times); the latest is usually the payment.
- **Any ISO currency** (2.6), not only the plan's eleven, because it cost little. A currency without an ECB rate needs a typed rate.
- **No check against the sum of the items** for slips without a total row (2026-12-11): item amounts can be misread too. The only extra check is "cash paid minus change equals a subtotal row" (4.6).
- **Multi-shot scan stays** (4.9, 4.11): the built-in scanner takes 2 photos back to back by default (1 to 6 in Settings) and keeps the one with the most HIGH fields, then the fewest missing ones. A log of 33 scans showed that the kept photo beat the first one in 8; a third photo won only twice, and a vote per field would have lost two readings that only one photo had. So there is no vote and no interval setting (one capture takes about 0.6 s anyway).

The app

- **Identity**: display name SlipTrail (helper SlipTrail OCR) since 2026-12-12; application ID `app.sliptrail` after the domain sliptrail.app (5.1). Class and file names that still say Ledger (`LedgerDatabase`, `ledger.db`, `Theme.Ledger`) and the repository name are not shown to users and were left on purpose.
- **Icon 2a**: a white slip in an amber (#F5B52E) scan frame on green #14573D, with a monochrome layer for themed icons; the helper's icon adds a badge. Green, because the UI needed more colour and it suits light mode. The vector drawables in `res/` are the source now.
- **Brand colours** (5.6, 5.15, 5.19, #121): fixed light and dark schemes made from the icon, no dynamic colour; the system picks light or dark. `primaryContainer` is the icon green with white text in both schemes, so top bars, filled buttons, the selected share chip, floating buttons and standard controls (the time picker's selected hour) wear it. `primary` (the icon green in light mode, mint #8ED5B1 in dark mode) is for small text and outlines. Date chips are the plain outlined `AssistChip` like the unselected share chips (#121); amber appears only as the live-scan outline. New screens use `LedgerTopAppBar`, `BarTextButton` for text buttons on a bar (a plain `TextButton` is green on green there), `BrandButton`, `BrandFilterChip`, `OverflowButton` for ⋮ menus and `BackButton`. Icons come from `material-icons-core` only, never the extended set.
- **Back instead of Discard** (5.18): there is no Discard button. The back arrow and the system Back leave at once when nothing would be lost, and otherwise ask ("Discard this scan?", "Discard this expense?", "Discard changes?"). Save returns to the list, because most people scan one receipt and are done. Copy to another account saves at once and stays on the list with a note (5.16).
- **Swiping between saved expenses** waits while there are unsaved changes and says so. A swipe on a new scan does nothing and shows no hint (#87, dropped).
- **Receipt share** (4.1): a fraction per expense; the report counts the share and prints the full total. Presets 1/2, 1/3, 2/3, 1/4 and Custom; 3/4 went in #118 (2026-12-15) as rarely used, and an old 3/4 expense opens as Custom.
- **PDF report**: the table is the overview. When the photo is in the report, the table cuts a comment to one line and the photo shows up to three lines of it below; without a photo the table wraps it over up to six lines. Paper A4 or Letter (Letter by default in the 14 countries CLDR lists), margins on the report screen (25 mm on A4, 1 in on Letter), all kept in the app's preferences and not in backups. A receipt with small print gets a page of its own (rule under [PDF report](#pdf-report)).
- **Times in the app** follow the system's 12 or 24-hour setting (#114); the PDF keeps `HH:mm` for now (open question below).

Releases and licence

- **Releases**: pre-releases until 1.0; from 1.0 on, the workflow leaves a draft that the owner tests and publishes (5.8). Test builds are always the signed APKs of a release.
- **Licence**: GPL-3.0-or-later, with a GPL section 7 permission to link the proprietary ML Kit libraries (`LICENSE-EXCEPTION`, FSF template wording, not checked by a lawyer). `LICENSE` stays the unchanged GPL text so that GitHub recognises it. The About screen lists the libraries' licences by hand (`ui/Licences.kt`): update it with every new dependency, as README's feature list with every visible feature.
- **F-Droid is not a firm goal**, but other open-source OCR engines may be compared again later with the method in [`ocr-comparison.md`](ocr-comparison.md); Tesseract 5.3 was clearly worse than ML Kit on the owner's receipts.

## How the app works, beyond the code

### OCR helper

- The signature permission `app.sliptrail.permission.OCR` is declared in both manifests, so the two APKs install in either order, and the app names the helper in `<queries>`. A helper signed with another key fails at install with a permission conflict.
- The app refuses a helper that is missing, signed with another key, asks for INTERNET, or has another versionCode than the app. The version check matters because AIDL keeps the descriptor and the transaction code when a return type changes, so a helper from another release would be misread rather than refused. Both APKs of a release share the versionCode (the workflow's run number; 1 in local builds).
- The AIDL returns the image size and every line's text, box and angle (ML Kit's `Text.Line`; lines without a box are dropped). The parser needs boxes and angles: with the angles set to zero, a fixture tilted by 2.8° lost its total.
- Process exit records and tombstones of the helper can only be read inside the helper (Android hands them only to the process's own UID, and keeps none for isolated processes), so the helper returns them over AIDL for its error reports. The helper never logs recognised text, since its warnings go into reports that users share.
- A process without INTERNET gets EPERM when it opens a socket (an isolated process got EACCES); the self-test accepts both.
- Uninstalling SlipTrail leaves the helper installed (Android has no way to remove it with the app); the Remove dialog says so.
- The app decodes and downscales the photo itself (at most 4096 px, EXIF rotation applied, JPEG quality 90), because a HEIC photo cannot be decoded in a sandboxed process. After the OCR, a photo whose lines agree that the text is sideways or upside down is turned and read again, and kept turned if it reads at least as well.
- The live-scan detector lives in `:core`, without OpenCV: a threshold on the blurred luminance, the largest bright area, its convex hull reduced to four corners, and checks on size, fill and angles. The receipt has to be clearly lighter than what it lies on; on a white desk no outline shows and the whole photo is kept. The photo is cropped only when an outline was showing at the shutter and the saved photo's own outline is close to it.
- `:app` keeps `abiFilters arm64-v8a`, as Compose otherwise ships a native library for four ABIs.

### ML Kit on the phone

- Version 16.0.1 with the bundled Latin model; it loads without Google Play services. Lines come back out of reading order; the angle is clockwise positive; a line's box may be null.
- Typical misreads: l, I or | for 1 and O for 0 inside numbers; a leading 1 dropped ("07.1.26" for 07.11.26, "9.11.26 1:33" for 19.11.26 11:33); the last digit of a time read as `b` or `/`; a space inside an amount ("8. 40"). Faint thermal print (label printers) and creases lose whole fields in every photo of a scan.
- Timing on the owner's phone: about 0.6 s per capture, 0.4 s to import and 1.6 s of OCR per photo.

### Database and backup

- Room 3: Gradle plugin `androidx.room3`, extension `room3 { }`, annotations `@ColumnTypeConverter` and `@ColumnTypeConverters`. DAO tests run on the JVM with `BundledSQLiteDriver`; SQL errors there arrive as `SQLException` with a null message, so every test that expects a failure needs a positive control. The app uses the framework driver.
- Schema version 3. `allowDroppingOldVersions()` drops versions 1 and 2, which only test builds before 1.0 had; any other missing migration throws. The next schema change needs version 4, a `Migration(3, 4)`, a `MigrationTestHelper` test against `3.json`, and a restore that can read older backups: today restore refuses any backup whose schema differs from the app's. Open the staged database file with Room first (which migrates it), then copy its rows, and test that with a file of the old schema.
- Backup format 2 (`BACKUP_FORMAT`). `OLDEST_FORMAT` is pinned at 2, so that a later format bump does not refuse backups a migration could still read. The ZIP holds `manifest.txt`, `ledger.db` and `photos/`, the photos uncompressed.
- Restore copies rows inside one transaction on the writer connection. Closing and reopening the database would break the repositories and Room flows that hold the DAOs, and ATTACH is unreliable with Room's connection pool (the next statement may run on a connection without the attachment). New photos are unpacked first and removed again if the restore fails.
- A backup is about as large as its photos (3 to 5 MB each); a ZIP over 4 GB was never tried.
- Writing through `openOutputStream(uri)` needs the mode `"wt"`: current Android does not truncate, so a shorter report saved over a longer file kept the old tail (5.11).
- `java.util.Currency` on Android accepts any three letters, so codes are checked against the list of available currencies. Fraction digits come from a fixed ISO table in `:core` (`Money.kt`), not from `Currency`: Android's ICU follows CLDR, and CLDR 48 gave HUF, IDR and COP 0 digits, which would rescale stored minor units after an OS update.
- An account's currency is fixed once it exists. `Expense.rate` is the account currency per unit of the receipt currency; null means pending, or the same currency.

### Exchange rates

- One request per missing rate: `GET https://api.frankfurter.dev/v2/providers/ecb/rate/{receipt currency}/{account currency}?date=YYYY-MM-DD`. 404 and 422 mean there is no rate (not asked again until the app restarts; the user types one); other failures are retried after a minute while the app is open.
- A day's rate is stored only from 17:00 Europe/Berlin on that day; the ECB publishes around 16:00 CET. An answer dated up to 7 days before the asked date is accepted, as weekends and holidays carry the last rate forward; anything older or later is not.
- The proxy of the cloud environment refuses Frankfurter, so the client is tested against a fake server. On the phone, typed rates and an offline save that fills in later passed at G2; a Sunday receipt and a receipt before and after 17:00 Berlin time were never checked.

### PDF report

- `PdfDocument` pages have 1 pixel per point, so the text paints need `SUBPIXEL_TEXT_FLAG` and `LINEAR_TEXT_FLAG`; without them glyph advances round to whole points and small text gets uneven gaps (4.20).
- `PdfDocument` stores bitmaps losslessly and keeps them in memory until `writeTo`. Photos are drawn at 96 dpi in a half-page cell (about 0.15 MB each in the file) and at 150 dpi on a page of their own (about 0.85 MB). A very long period with photos may run out of memory; the screen then asks for a shorter one.
- Page of its own (`report/TextSize.kt`): from the saved OCR lines, the small-text height is the line height below which 10 % of the characters lie (so a little fine print is ignored), corrected for tilt; the font size is that height divided by 0.8. A receipt whose text would print smaller than 6.5 pt in the half-page cell gets a page, if the page makes it at least 1.25 times larger (a long narrow slip is the same size either way). The first threshold, 9 pt, gave ordinary till slips whole pages (#53). Without OCR lines the receipt stays in a half cell.
- The table's columns sit at fixed distances from the right margin, so wider paper or narrower margins widen the note column. A Share column appears only when some expense in the report has a share. The table header repeats on every page.

### Screens

- The back stack is hand-written (`LedgerApp.kt`: a list of `Route`s and a `SaveableStateHolder`), with no navigation library. Leaving a screen calls `removeState` twice: the first call drops the live state, the second the copy the activity saved when it was stopped, which otherwise brought discarded edits back after Home (4.21). `DiscardedStateTest` runs the real Compose runtime on the JVM and guards this when Compose is updated; the same harness can test other state logic without a device.
- The theme (`Theme.Ledger`) has no platform action bar: the default one covered the Compose top bar and hid Save (#19). Status bar icons are light on every screen (`windowLightStatusBar=false`), the black camera screen included.
- A saved expense is a page of a pager over the account's expenses, read once when the screen opens.
- The misread report masks the letters of words the parser does not look for (as x or X, same length), runs of 7 or more digits and IBANs (as `*`); dates, times, amounts and short capital prefixes stay. Phone numbers, VAT numbers and slip numbers split by spaces or dots pass through, so every fixture made from an issue is masked again by hand. The report names the scan record stored with the expense (scan time, app version, photo kept of how many) and re-parses the lines with today's parser. Its code block reads back with `OcrLine.parse`, so it becomes a `.lines` fixture directly.

### R8

- Release builds shrink code and resources without renaming classes (`-dontobfuscate`): the helper's error reports and the self-test show class names and stack frames, and the source is public. The APKs went from 33.5 to 4.9 MB (app) and from 20.8 to 13.8 MB (helper).
- ML Kit creates its component registrars by name from the manifest. Its own keep rule keeps the classes, and R8 removed their constructors, so every scan failed on the first v1.0.0 draft. `proguard-rules.pro` keeps the constructors, and `scripts/check-ocr-apk.sh` checks the helper's release APK in CI and before every release. Any class that a library creates by name can fall into the same trap.
- R8 merges `IOcrService`, its stub and `OcrResult` into other classes in the helper. The wire format does not change, but suspect this first if the binding ever fails.
- After any R8 or shrinker change, scan once with a release APK before the owner gets the build.
- `:app:lintDebug` fails on an old finding (CAMERA without `<uses-feature android:required="false">`); lint is not part of CI.
