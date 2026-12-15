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
