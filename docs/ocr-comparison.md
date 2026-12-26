# Comparing OCR engines

How to measure another OCR engine against ML Kit on the owner's own receipts, and what the first comparison (Tesseract, 2026-12-12) found. The scripts are in `scripts/ocr-comparison/`.

## What it measures

A SlipTrail backup holds every expense with the photo the app kept and the lines ML Kit read from it (`Expense.ocrText`, in the `OcrLine.format` form). The comparison has the other engine read the same photos, feeds both sets of lines to the receipt parser of `:core`, and counts how often date, time, total and currency match the stored values. Only the engine differs, because the parser and the photos are the same. Check on a phone afterwards what the numbers cannot show: speed and memory of the Android build.

Everything here works on real receipts. Keep the unpacked backup and all outputs in a temporary directory outside the repository; they hold unmasked receipt text and photos. The documents and scripts in the repository do not.

## Setup

A Linux box with Python 3, JDK 21, ImageMagick (`convert`) and a kotlinc 2.x (the JetBrains release zip, unpacked; no Gradle needed). For Tesseract also `tesseract` 5.x with `deu`, `eng`, `fra`, `ita` (Ubuntu: `tesseract-ocr` and `tesseract-ocr-<lang>`; these are the *fast* models). The better `tessdata_best` models are a download from the `tesseract-ocr/tessdata_best` repository; copy the stock `configs/` folder next to them, or `hocr` is silently ignored and a `.txt` is written instead.

## Procedure

Below, `$W` is the temporary directory and `$S` is `scripts/ocr-comparison`.

1. Unpack the backup ZIP into `$W/backup` (`manifest.txt`, `ledger.db`, `photos/`).
2. `python3 $S/export_backup.py $W/backup $W/out` writes `mlkit.in` (ML Kit's stored lines, one `=== r<id> <today>` block per receipt) and `truth.json` (the stored values).
3. Check the stored values against the photos before trusting them. They are mostly the output of whichever build scanned the receipts, so a misread that nobody corrected counts as right, and hand edits (an excluded item, a share) count as wrong. Look at a crop of the date, time and total row of every receipt, and write corrections to `$W/out/overrides.json`: `{"total": {"r02": 5125}, "field": {"r28": {"time": "19:42"}, "r26": {"time": null}}}`. `total` is in minor units, `null` leaves a field out of the scoring (a slip that prints no valid time). The backup records neither the scan date nor the build (`app=` in the manifest is the app that wrote the backup); to date the photos, look for misreads that a later build fixed.
4. `KOTLINC=/path/to/kotlinc $S/build-probe.sh $W/out` compiles the parser and `Probe.kt` (about 15 seconds).
5. `KOTLINC=... python3 $S/score.py $W/out $W/out/mlkit.in -v` scores ML Kit. For each field it prints the receipts that are right, missing, wrong but flagged (LOW or MEDIUM confidence), and wrong with HIGH confidence ("silent": the app shows no doubt, so the user is unlikely to catch it). `-v` lists each problem. Times are compared to the minute, with seconds rounded as the parser does.
6. Run the engine. For Tesseract: `python3 $S/tesseract_run.py $W/out psm6-s50 --psm 6 --scale 50` reads every photo (hOCR output, one thread per photo, shrunk to 50 %) and writes `$W/out/runs/psm6-s50/lines.in` with a baseline angle per line. For another engine, write the same kind of file: per receipt a `=== r01 2026-12-12` line, then `left top right bottom angle|text` lines with the box in pixels of the original photo and the angle in degrees, clockwise positive (0 if the engine gives none). Lines may be whole rows or single words: the parser groups rows by position.
7. `python3 $S/score.py $W/out $W/out/runs/psm6-s50/lines.in -v` scores it. `python3 $S/recall.py $W/out <lines-file>` tells whether the expected total, date and time appear anywhere in the text, which separates what the engine misreads from what the parser makes of it.

The time per photo is printed by `tesseract_run.py` (single thread; on a phone only the order of magnitude carries over). `--angles words|zero` and `--no-run` re-convert an earlier run with other angles; `--convert '...'` passes ImageMagick options (contrast, thresholding) before the scaling.

## First result: Tesseract 5.3.4 against ML Kit (2026-12-12)

31 receipts from the owner's backup, photographed with v0.4.2 (single shot), mostly Swiss register slips, card slips and a few label-printer and restaurant slips. 45 Tesseract configurations were tried: page segmentation 3, 4, 6 and 11; no preprocessing, grayscale with contrast stretch, adaptive threshold, scales of 30 to 100 %; DPI hint, dictionaries off, preserve spaces; language sets; fast against best models. Numbers on main at 32a4115 (receipts right of those scored):

| | date | time | total | currency | receipts with a silent wrong field |
| --- | --- | --- | --- | --- | --- |
| ML Kit, stored lines | 30/31 | 27/30 | 31/31 | 28/31 | 1 |
| Tesseract, fast models, PSM 6, 50 % size | 25/31 | 20/30 | 26/31 | 27/31 | 7 |

Tesseract's total was wrong but flagged in 4 of its 5 misses. Of the 31 receipts ML Kit gets all four fields right on 26, Tesseract on 18. The same run on the parser of phase-4 gave Tesseract 25, 21, 26, 27 and 6 receipts with a silent wrong field. Neighboring configurations differ by 2 to 4 per field, because each one misreads other lines, so treat differences of one to three as noise. The configuration was chosen on these same receipts, so Tesseract's numbers are on the optimistic side.

What mattered:

- **Image size.** The photos have line heights from 39 to 161 px. At full size the large bold total digits are mangled (total right on 16 of 31); at 50 % it is 26 of 31. A second pass that scales from Tesseract's own first-pass line heights did not help (20 of 31).
- **Page segmentation.** Only PSM 6 keeps a label and its amount on one line; PSM 3, 4 and 11 reach 9 to 17 totals at full size.
- **Things that did not help.** DPI hint, dictionaries off and preserve-spaces changed nothing. Adaptive thresholding was no better than none, and slower. Contrast stretch helped a little at full size and hurt at 50 %. Fewer languages were worse (German alone: 17 totals, and 0.8 s instead of 1.9 s per photo). The `tessdata_best` models gave date 26, time 23, total 25, currency 29 at 2.2 times the time and four times the size (36.9 MB against 9.4 MB for the four languages).
- **Typical errors.** Swapped digits (5 and 6, 3 and 9, 2 and 6, 6 as `b`), a colon read as a digit, a dropped first digit, and faint rows (label printer, card-slip rows ending `-R`, crumpled slips): missing or garbled, mostly on slips where ML Kit also fails. Where ML Kit missed or misread a field (7 fields), Tesseract got it in one case. Its word confidence did not separate wrong values from right ones.
- **Angles.** Tesseract's TSV has no angle. The baseline slope in hOCR, or a least-squares slope over the word boxes of lines with three or more words, matches ML Kit's angle to about 0.5 degrees on average and recovers a tilt that was added to the photos. On the straightened photos of the live scan, zeroed angles cost one time field. On photos turned by 7 degrees they cost six totals (15 against 21 of 31), and 1 total at 3 degrees. With PSM 6 whole rows are single lines, which hides most of the effect; with one word per line angles matter more. Tesseract itself reads worse on tilted photos (dates 25, 21, 14 of 31 at 0, 3 and 7 degrees), so the straightening of the live scan is needed with either engine.
- **Speed.** One thread of a 2.1 GHz server CPU: median 1.7 s per photo with the fast models, 3.8 s with the best ones. ML Kit took about 1.6 s per shot on the owner's phone. Different hardware, so only the order of magnitude compares. Two shots per scan would double Tesseract's time.

Verdict: a Tesseract helper was not worth building then. Reaching ML Kit's level would take a reliable per-photo scale, digit checks and probably voting over shots, with no guarantee. Revisit if distribution through F-Droid becomes a firm goal; Tesseract is open source (Apache 2.0), ML Kit is not.

## Limits of this comparison

- 31 receipts of one person: Swiss and German print, mostly one currency.
- The parser was tuned on ML Kit's output for these very receipts, which favors ML Kit. A pass that tunes it for another engine would narrow the gap somewhat.
- Tesseract 5.5.x, other open-source engines and any run on a phone were not tried.
- Multi-shot (best of two or three photos) was not part of the comparison.
- `score.py` assumes two-decimal currencies when it compares totals.
