# SlipTrail

SlipTrail is an Android app for keeping receipts. Photograph a paper receipt and the app reads its date, time, total, currency and merchant on your phone, converts foreign amounts into the currency of the account, and turns a month, a year or any period into a PDF report with the receipt photos attached. Everything stays on the phone.

## Privacy

- The only network request is the exchange-rate lookup. The app asks [Frankfurter](https://frankfurter.dev) for the ECB reference rate of a receipt's date; the request carries nothing but that date and two currency codes (the server sees your IP address, as any server does). Missing rates are fetched only while the app is open, and an expense shows "rate pending" until then.
- Text recognition (Google's ML Kit, with the model bundled) runs in a second app, the OCR helper, which has no INTERNET permission. Android gives it no way to open a network connection, so what it reads cannot leave the phone. Android's app info lists the permissions of both apps.
- A PDF is drawn in a process of its own that Android isolates from SlipTrail: it has no permissions and cannot open SlipTrail's files, so a damaged or hostile PDF cannot reach your expenses and photos.
- No analytics, crash reporting, ads or other SDKs.
- Photos, expenses and backups live on the phone. A backup is a ZIP file that you save wherever you choose, and you can protect it with a password.
- SlipTrail asks for the camera when you open its built-in scanner or the camera app, which Android requires as well; once you have refused it for good, it offers to open its page in Android's settings. The photo picker needs no permission. Besides the network and the camera, it holds two more permissions: one lets Settings offer to uninstall the OCR helper, the other lets the app lock use Android's own prompt for your fingerprint, face or screen lock.

## Install

SlipTrail needs Android 13 or newer. A release on the [Releases page](https://github.com/andreashuber69/sliptrail/releases) has two APKs:

- `sliptrail-<version>.apk` is SlipTrail.
- `sliptrail-ocr-<version>.apk` is SlipTrail OCR, the helper that reads the text. It has no launcher icon. Scanning needs it; entering expenses by hand, the reports and backups do not.

1. Download both APKs to the phone.
2. Open each one and install it. The first time, Android asks you to allow installs from the app that opened the file (browser or file manager).
3. Open SlipTrail, create an account with a name and a currency, and scan a receipt.

Both APKs are signed with the same key, which is how the two apps recognize each other, so the order does not matter. If the helper is missing, or from another release than the app, a scan says so; Settings has an OCR self-test.

To update, install both APKs of the newer release over the old ones. Your data stays.

**Updating from 1.0.x to the first release with merchants, categories, tags and pages empties the app's data** (accounts, expenses and photos), and v1.0 backups no longer restore there. Before you update, export PDF reports of what is worth keeping and keep your v1.0 backup ZIP: only v1.0.0 can restore it. This note can go once nobody is expected to be on 1.0.x.

## What it does

- **Scan.** The built-in scanner outlines the receipt as you hold the phone over it and takes two photos by default, keeping the one that reads better (Settings, Photos per scan). You can also use the camera app, pick a photo or a PDF, share an image or a PDF to SlipTrail from another app, or enter an expense by hand.
- **Read.** The parser finds date, time, total and currency. A field it is unsure of is marked "Not sure" with the reason, and when a receipt shows several dates, the others are offered as chips. It reads Latin-script receipts in any ISO currency, whatever language the app speaks.
- **Languages.** The app speaks English, German ("du") and Swiss German (Deutsch (Schweiz): the German texts with ss for ß and «…» for „…“, and numbers the way Android writes them for Switzerland, 1’234.50). Settings, Language, or Android's own page for the app's language, switches the whole app at once and keeps a form that is open. A report has a language of its own (App language, English, Deutsch or Deutsch (Schweiz), on the report screen): it sets the words, the CSV headings, the number format and the month names; dates stay 2026-11-05, times 14:30, and the values of a CSV stay plain numbers. The categories and tags you make print as you typed them. The misread report, the OCR self-test and the helper's messages stay in English.
- **Accounts.** Each account has its own currency. A foreign amount is converted with the ECB reference rate for the receipt's date; you can type a rate instead, and must for a currency the ECB publishes none for. Expenses can be moved or copied between accounts, and an account can be deleted together with its expenses.
- **Pages.** A receipt can have up to 10 photos, for a bill that runs over several slips or sheets. The camera app always ends on a Pages screen, the photo picker when you pick several images, and the built-in scanner when its Multi-page switch is on. There you add, remove and reorder the photos before the review, which reads one result from all pages. Pages are added while scanning, not to a saved expense.
- **PDFs.** A PDF from the file picker or the Share menu becomes one page per PDF page, up to 10. On Android 15 and newer, a PDF that has text is read from that text; any other PDF, and every PDF on Android 13 and 14, is drawn and read like a photo. The app asks which account a shared file goes to before it reads anything.
- **Merchant.** The parser reads the shop's name from the top of the receipt and marks it "Not sure" unless it is printed large and clearly stands out; you can always edit it. So many names are marked "Not sure". A merchant you have saved before is filled in as you spelled it then. A saved merchant is shown as the title of the expense in the list.
- **Categories.** One list for the whole app (it starts with Meals, Lodging, Transport and Other, or Essen, Unterkunft, Transport and Sonstiges when the app first starts in German) that you edit in Settings. An expense has one category or none; a new expense of a merchant you have used offers that merchant's latest category.
- **Tags.** Any number of tags per expense, from one list that you edit in Settings; they stay with an expense when you move or copy it.
- **Per expense.** An optional comment, and a share of the receipt (a half, a third, or your own fraction) when you pay only part of it. The report counts the share and prints the full total.
- **Search and filter.** The expense list has a search field (every word must occur in the merchant, the comment, the category, a tag or the text read from the photos; case and accents do not matter) and a filter for dates, amounts, category, tag and receipt currency, and, in an account that tracks reimbursements, where each one stands and who is owed. A line under it shows how many expenses are listed and their total, counted as the report counts it.
- **Reimbursements.** For expenses that someone pays with their own money and gets back, say an employee from an employer, or the members of a household or club from its shared bank account. Each account stands for whoever bears the cost in the end. Off by default: an account's menu has "Track reimbursements…", and until you switch it on that entry is all there is. "On, someone else pays me back" is for work expenses that you submit in reports, "On, I manage the money" for household or club expenses. Then each expense says who paid it: the account, you or another person ("Add person…" under Paid by; Settings lists them under People, where one that an expense or a payback names cannot be deleted). A row of the list names you or the person who paid when that is not who usually does, never the account, and the account shows who owes whom. Expenses that were there before count as paid by the account. Switching it off hides all of this and keeps what was recorded.
- **Paying back.** Each debt under "Still owed" on the Reimbursements screen has a button that records a payback: which expenses (all of them at first), from whom and when. Whoever pays takes the place of the person they paid, unless they are the one who owes the money: then those expenses are settled. So a parent who gives a child cash is then owed by the family account, until the account pays the parent. The latest payback of an expense can be deleted; what marking a report as paid recorded is taken back by setting the report back to open. Marking a report as paid records the account's payment, and asks who received the money if someone else paid one of its expenses; an employee whose employer paid them for what a spouse paid then owes the spouse.
- **Submitting reports.** In an account set to "someone else pays me back", the report screen starts with "Not submitted yet", which holds what is owed and in no open or paid report, whatever its date, and after you save a report it asks whether you are submitting it, unless the report holds nothing that is owed, holds something already submitted, hidden or not reimbursed, or waits for an exchange rate. In any account that tracks reimbursements, the report screen also offers a period for each person who is out of pocket, such as "Owed to me" or "Owed to Mia", with all of those expenses whatever their date. The Reimbursements screen, opened from the line above the expense list, shows what is still owed, the paybacks and the submitted reports: mark one as paid or rejected, or set it back to open. Changing or deleting an expense of an open or paid report warns first, and neither it nor an expense with a payback can move to another account. "Mark as not reimbursed" in an expense's menu takes one out of what is owed.
- **Hiding what was paid back.** "Hide reimbursed expenses", offered when you mark a report as paid and on the Reimbursements screen, takes those expenses out of the list and out of new reports, and **deletes their photos for good**; the expenses themselves stay. The filter shows them again, and "Include hidden expenses" on the report screen puts them in a report.
- **Duplicate warning.** Saving an expense that matches another in the account on date, time, total, currency and merchant asks first.
- **PDF report.** One account for a month, a year or a custom period (and, with reimbursements, what is still to submit or what is owed to a person): a table with totals (merchant, comment and tags in the note column), a "By category" block after the total, then the receipt photos if you want them, every page of a receipt in order, on A4 or Letter with margins you can change. You can limit the report to one tag. A receipt with small print gets a page of its own.
- **CSV.** The report screen also makes a CSV file of the same expenses (comma or semicolon as the separator, UTF-8, opens in a spreadsheet). With "Include the receipt photos" it becomes a ZIP with the CSV and the photos.
- **Backup.** Settings has backup and restore to a ZIP with the database and the photos of every page. You can protect a backup with a password (AES-256); a lost password cannot be recovered. The accounts screen reminds you of a backup after 7, 30 (the default) or 90 days, or never.
- **Screenshots and lock.** Two switches in Settings, both off by default. "Block screenshots" hides the app in screenshots, screen recordings and the recent-apps view. "App lock" asks for your fingerprint, face or screen lock when the app opens and after more than a minute away. It hides the screens only: your data is not encrypted by it.
- **Misreads.** "Report misread" on an expense copies a text-only report in which long digit runs, phone and tax numbers and IBANs are masked. Paste it into a GitHub issue; each one becomes a test fixture.

## Build

You need JDK 21 and the Android SDK (platform 37.1, build tools 36.0.0). `scripts/setup-android-sdk.sh` installs the SDK and writes `local.properties`.

```
./gradlew test assembleDebug   # unit tests and both debug APKs
./gradlew :core:test           # only the receipt parser and the other pure Kotlin code
```

The modules are `:core` (parser, money and report model, no Android), `:app`, `:ocr` (the helper) and `:ocr-api` (the AIDL interface they share). Debug builds carry the debug key and cannot update an installed release. `assembleRelease` signs with the keystore named by the environment variables `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`, and leaves the APKs unsigned without them.

## Adding a language

A language is a folder of texts and a few lines of code; the steps are in [`docs/NOTES.md`](docs/NOTES.md#languages), "Languages". Every text that a user reads is a string resource: a new screen or message gets its texts in every language file in the same PR.

[`docs/TESTING.md`](docs/TESTING.md) describes the tests: the unit tests, the Maestro flows that run on an emulator or a phone (in CI also on Android 33 and 36), the checks of an update and of the live exchange rate, a build that records code coverage, the manual tests, and the steps of a release.

[`docs/WORKFLOWS.md`](docs/WORKFLOWS.md) lists the GitHub workflows with their triggers, inputs and artifacts.

[`AGENTS.md`](AGENTS.md) has the rules for contributing, [`docs/PLAN.md`](docs/PLAN.md) the plan and status up to 1.0 and of the phases planned after it, and [`docs/NOTES.md`](docs/NOTES.md) the decisions and facts behind the app.

## License

SlipTrail is free software: you can redistribute it and modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License or, at your option, any later version. See [`LICENSE`](LICENSE).

As an additional permission, [`LICENSE-EXCEPTION`](LICENSE-EXCEPTION) lets you link the OCR helper with Google's proprietary ML Kit libraries. Copyright © 2026 Andreas Huber.
