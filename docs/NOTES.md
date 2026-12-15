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

## Receipt parser

`parseReceipt(lines, today)` in `:core` (`parser/`) reads date, time, total and currency, each with a confidence (LOW, MEDIUM, HIGH) and its evidence. The review screen warns only for LOW, so a wrong MEDIUM is as silent as a wrong HIGH: a new rule must not turn doubtful readings into MEDIUM or HIGH.

### Fixtures and checks

- `core/src/test/resources/receipts/` holds `*.receipt` files (the receipt drawn as monospace text, which the tests turn into ML Kit-like lines, with `skew:` in degrees) and `*.lines` files (OCR lines in `OcrLine.format` form, as a misread report gives them). Headers are `field: value [CONFIDENCE]`, `-` for none, and `today:` to pin the parse day; otherwise fixtures parse on a fixed day (2030-01-01), so no result depends on the clock. Every fixture is also parsed reversed and shuffled.
- Names in fixtures are invented; store, register, slip, phone, VAT and transaction numbers are masked with `*`.
- Before a parser change merges, print every fixture's four fields with confidence and reason on the base and on the branch and diff the two: twice a regression passed every test and showed only in that diff.

### Rules

Rows: lines are grouped into rows by their boxes and the median angle; the text height is solved from box and angle up to about 39° of tilt, beyond that the box height is used.

Dates
- Day first with `.`, `-` or `/` and a two- or four-digit year; year first; English month names written month first ("December 09, 2026", four-digit year, known month only).
- Dates on rows with validity or deadline words (bis, gültig, due, zahlbar, fällig, Frist, return and others) are dropped. A date beside a time scores 2, beside a date label 1. Dates after today plus one day are ignored. The best score wins, and among equals the latest; several different dates without a score gap give LOW. The others become chips, only on a new scan.
- A three-digit year ("28-11-202", #34) reads as the latest year that fits, up to today plus one day, and only within the last twelve months: LOW, "the year may be cut off". A plain date of the same score beats it.
- A month of 1 beside a two-digit day ("16.1.26", #60) is November or January, whichever is later up to today: LOW, the other one as a chip.
- A colon as the second separator counts only after a dot ("14.11:26", #61); after a dash or slash it turned opening hours "Sa 8-12:00" into a date.
- A 1 glued to a four-digit year counts only when a time follows ("07.12.20261 18:05", #65).

Times
- Rounded to the nearest minute, except that 23:59 never rounds up to midnight. A time on the date row or beside a time label wins; among equals the latest.
- A minute whose last character is `b` or `/` reads as 6 or 7, LOW ("20:2b", "19:3/-R"). Other look-alikes were not added without evidence.
- Opening hours ("08:00-18:00", "0-24:00") are masked before times and amounts are read.

Totals
- A labelled total row wins. With several currencies on the receipt, total rows in another currency than the receipt's are dropped, and the largest unconfirmed amount wins, LOW. A total is confirmed (HIGH) when the items above add up to it, or when cash paid minus change equals a subtotal row.
- A label's amount may stand on the next row, or in a two-column layout on the line below it in the same column.
- Without a total row: cash paid minus change (LOW unless a subtotal row confirms it), a card payment (MEDIUM; EFT-POS counts as a card word), or else the largest amount (LOW).
- A space after the decimal point ("8. 40") counts only for the amount that ends its row; elsewhere it turned an address into 1.00.
- Colon decimals ("Att betala 49:50") only when a colon price cannot be a time, or, for time-like numbers, when the receipt looks Swedish (kr, SEK, `:-` or Swedish words).

Currency
- The codes and words of the plan's eleven currencies (such as Fr., zł and kr), plus any other ISO code in capitals right beside an amount on a money row. Twelve codes that are also words (ALL, BOB, COP, CUP, DOP, GEL, MAD, MOP, PEN, SOS, TOP, TRY) are never read, and symbols such as $ or ¥ are not read either.
- Swiss VAT rates (2.6, 3.8, 7.7, 8.1) next to MWST, TVA or IVA point to CHF, a spaced French VAT number to EUR; VAT words alone give a LOW guess. With no currency found, the form takes the account's currency.
- Three-decimal currencies (BHD, KWD and others): "12.500" reads as 12500, LOW.

### Accepted limits

Each of these was weighed in a review and left as it is:
- A Swedish receipt without any Swedish cue reads no total, and its price as a time.
- Opening hours with dots ("07.00-20.00") can be read as amounts.
- A later date without a deadline word (an expiry date, say) beats the purchase date, LOW, with the purchase date one tap away.
- An ID shaped like a date with a fifth year digit ("12-03-20241") reads as a date when a time follows it.
- Spaced cents on a row without money ("gültig bis 31. 12.") can become the largest amount, LOW.
- 14:37:29 and 14:37:31 round to different minutes; a later time printed on its own row (a reprint) becomes the default, LOW.
- A year cut to two digits ("28-11-20") still reads 2020, HIGH; cut-off years with month names or year first are not covered.
- A real "16.1.26" scanned before November reads as January, LOW, with the reason meant for a lost 1.
- Amount columns aligned right under their labels are not paired; a currency code on the row below a Total label is missed; "USD23.45" without a space is not an amount.

OCR losses that no rule can see in the text, closed as not planned: #54 (a leading 1 lost in date and time), #62 ("11:99:99"), #64 (19:42 read as 19:12), #66 ("12:0") and #72 (a crease through the date row in every photo).

### Trying the parser without Gradle

kotlinc 2.5.0 (the JetBrains release zip on GitHub; check its sha256) compiles `Money.kt`, `Share.kt` and `parser/*.kt` from `:core` together with a small `main` that reads `OcrLine.parse` or `OcrLine.stack` text, in about 15 seconds. That answers what a given misread report or a changed rule yields. [`ocr-comparison.md`](ocr-comparison.md) and `scripts/ocr-comparison/` do the same for a whole backup.

## Releasing

- Start a release with `gh workflow run release.yml -R andreashuber69/receipt-ledger --ref main -f tag=vX.Y.Z -f commit=<full SHA>`. The session needs the repository attached with push access first. The run refuses a tag that exists, runs the tests, builds and signs both APKs, checks the helper APK and publishes.
- `v0.*` tags became pre-releases with their tag at once. From `v1.0.0` on the run leaves a draft with both APKs and no tag; a new run for the same tag replaces the draft; the owner publishes it (Edit, then Publish release), which creates the tag at the built commit, and after that the run refuses the tag. The `push: tags` trigger covers `v0.*` only, because publishing a draft creates a tag and would otherwise start a second build.
- Agents cannot delete tags or releases and a tag name cannot be used twice, so start a release only once everything meant for it is merged.
- A run takes 3 to 11 minutes (cold caches and R8 make it slow). Check once after about 8 minutes and again later rather than polling. `gh api repos/andreashuber69/receipt-ledger/releases` lists drafts too; a draft's APK downloads with `gh api -H "Accept: application/octet-stream" repos/andreashuber69/receipt-ledger/releases/assets/<id>`, and `aapt2 dump badging` shows its versionCode and permissions.
- The versionCode is the run number and the versionName the tag without `v`, so every release installs over the one before, and the two APKs of one run always match.
- To tell whether a new build changes the database or the backup format, list the changed files: `gh api repos/andreashuber69/receipt-ledger/compare/<last tag>...<commit> --jq '[.files[].filename]'` and look for the schema JSON or `BackupManifest.kt`.
- Signing uses the keystore in the repository's Actions secrets (names in [`ENVIRONMENT.md`](ENVIRONMENT.md)). The owner keeps a copy of the keystore outside GitHub: without it no later APK installs over the current app.

## Building and testing in the cloud

- Run `scripts/setup-android-sdk.sh` once in every fresh container (about 11 seconds); JDK 21 is preinstalled. Versions live in `gradle/libs.versions.toml` and the wrapper; at 1.0 they were Gradle 9.9.3, AGP 9.5.3 with its built-in Kotlin, Kotlin 2.5.0, KSP 2.3.15, compileSdk 37.1 and build tools 36.0.0.
- Maven Central answers many requests from the cloud with HTTP 429. After the first 429 Gradle stops asking that repository for the rest of the build and reports the jars as not found, so a plain rerun rarely helps. Three ways around it, in the order they were used:
  1. A retry loop: `./gradlew test assembleDebug --no-configuration-cache -Dorg.gradle.internal.repository.max.retries=12 -Dorg.gradle.internal.repository.initial.backoff=2000`, run again after a short pause while the output shows "Could not resolve", "Received status code 429" or "was not found in any of the following" (`./gradlew --stop` first if a daemon hangs). It needed 1 to 11 attempts; with a warm Gradle cache usually one. Building only `:app:test :app:assembleDebug` skips the helper's dependencies when those are the ones that fail.
  2. A mirror: an init script, `~/.gradle/init.d/maven-central-mirror.gradle`, whose `beforeSettings` hook points every Maven Central repository in `pluginManagement` and `dependencyResolutionManagement` (`.all { }`) at `https://maven-central.storage-download.googleapis.com/maven2/`. It is not in the repository and has to be written in each container. Auto mode refused to write it unless the owner allowed it in that thread.
  3. CI as the test run: push, open the PR and read the job's log with `gh api repos/andreashuber69/receipt-ledger/actions/jobs/<job id>/logs` (a run takes 4 to 9 minutes). The project instructions accept this when Maven Central blocks the local build; say so in the PR.
- For `:core` alone, kotlinc 2.5.0 compiles `core/src/main` (without `rates/`, which needs kotlinx-serialization) and the tests, with JUnit 4.13.2 and hamcrest-core 1.3 from the Google mirror of Maven Central; `org.junit.runner.JUnitCore` runs them with `core/src/test/resources` on the classpath in about 20 seconds.
- KSP failing with "Number of loaded files in snapshots differs" after a branch switch: delete `app/build/kspCaches` and build again.
- `aapt2` and `dexdump` from the SDK's build tools inspect an APK (permissions, versionCode, which classes and constructors R8 kept).
- CI uses only open-source actions (`actions/checkout`, `actions/setup-java` with `cache: gradle`); `gradle/actions/setup-gradle` was avoided because its caching is a closed-source component, which needs the owner's OK. `test.yml` uploads no artifacts: GitHub Free has 0.5 GB of Actions storage a month, counted in GB-hours, and the debug APKs of every PR used it up in December 2026, which blocked CI until the month's end. Don't add uploads back while the repository is private.

## GitHub for agents

Agents work as the agents account (see the Repository row of PLAN.md), with write access and no admin rights.

- Branch pushes work. Pushing tags and creating tags or releases through the API are refused (403), hence the release workflow.
- Deleting branches is refused. The repository deletes a PR's head branch when it merges; other branches are the owner's to delete.
- Only the owner merges into `main`. Merging through the API was once refused for a PR whose base branch had an open PR of its own ("stacked PRs"); the owner then merged both in the GitHub UI.
- Requesting a review from, or assigning, someone who is not a collaborator fails with 422 or silently does nothing: skip it. The agents account cannot approve or request changes on PRs it opened, so reviews are posted as comments.
- Never write close, closes, closed, fix, fixes, fixed, resolve, resolves or resolved next to an issue number in a PR into `main`, not even negated: "Not closed: #76" closed #76 when the PR merged. Write "#76 stays open".
- CI runs on pull requests only, so a merge commit on a branch shows no checks; the release workflow runs the tests again.
- Actions artifacts cannot be downloaded from the cloud (their storage host is refused); job logs can.
- Images in issues: `github.com/user-attachments/...` is refused. The issue's `body_html` (`gh api -H 'Accept: application/vnd.github.full+json' repos/andreashuber69/receipt-ledger/issues/N --jq .body_html`) holds a signed `private-user-images.githubusercontent.com` URL, valid for about five minutes, which downloads when that host is allowed.
- Hidden from agents: Actions secrets, collaborators, webhooks, deploy keys, and the edit history of issues and comments. GraphQL is refused, so `gh pr` and `gh issue` fail; `gh api` with REST works. `--paginate` can stop after the first page: page with `per_page=100&page=N`.

## Deferred and open

Deferred by the owner
- Picking the receipt currency on a receipt in several currencies, with the account's currency as the default (#28, the "Later" line in PLAN.md). The parser would need a total per currency, and the choice belongs where the form is filled (`draftOf`), since the scanner parses before it knows the account.
- Language support (#76), and with it the report language of #75. All UI strings are written in the code (`strings.xml` holds only the app name); parser reasons and report texts need a way to be translated; the parser has no keywords for Turkish, Indonesian and Vietnamese and lacks some Portuguese ones; whether the ECB publishes a VND rate is unchecked.
- Offering the helper's download when it is missing: only if the app goes to a store.

Open questions for the owner
- Should the PDF follow the 12 or 24-hour setting too, or keep `HH:mm` (#114)?
- Before the repository goes public: the owner's privacy audit of 2026-12-14 listed issue content, fixture details and history to clean up first. Rewriting history does not remove the old commits behind PR refs, so a real purge means a new repository from a filtered clone. Once public, other people's misread reports are public as well: masking digit groups shaped like phone or VAT numbers, and a line in the issue template, would help.

Proposed in reviews, not done
- Offer the year before as a chip for a cut-off year; print the parse day in the misread report.
- Read a bare "Fr" or "Fr." as CHF (butcher labels print nothing else).
- Read three-decimal currencies as thousandths.
- Spaced cents only on money rows.
- A second OCR pass of the date row, from the stored photo, when no date was found.
- Rotating the phone while a scan is imported loses the scan; a photo file left by a crash between copy and insert is never cleaned up.
- A release step that compares the signing certificates of the two APKs.
- The window and splash background in the brand green.
- `<uses-feature android:name="android.hardware.camera" android:required="false">`, which clears the lint error.
- A hand-edited backup with an impossible share ("5/3") restores and then fails to load; restore could check it.
- "Total (1 expense)" in the PDF counts only converted rows; a total alone on page 2, when the table exactly fills page 1, was accepted as cosmetic.

Never checked on a phone
- The rate for a Sunday receipt, and for a receipt dated today before and after 17:00 Berlin time.
- The changes on `main` after v1.0.0, which are in no release yet: outlined date chips (#121), 12 or 24-hour times (#123), the six share chips on one line and an old 3/4 share opening as Custom (#118).
- The hint for a blocked swipe when the drag starts on a text field; double tap against panning in the photo zoom.
- A PDF of a long period with many photos (memory), and a backup over 4 GB.
