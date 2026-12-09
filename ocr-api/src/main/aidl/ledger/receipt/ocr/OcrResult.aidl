package ledger.receipt.ocr;

import ledger.receipt.ocr.RecognizedLine;

/** What the OCR service read from an image. */
parcelable OcrResult {
    /** Size of the decoded image (EXIF rotation applied), the coordinate system of the lines' boxes. */
    int width;
    int height;

    /** In ML Kit's order, which is not reading order. Lines without a bounding box are left out. */
    RecognizedLine[] lines;
}
