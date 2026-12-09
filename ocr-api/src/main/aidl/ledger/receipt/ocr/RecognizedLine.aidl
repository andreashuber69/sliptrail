package ledger.receipt.ocr;

/** One line of recognized text as ML Kit reports it: its bounding box in pixels of the decoded image, and its tilt. */
parcelable RecognizedLine {
    String text;
    int left;
    int top;
    int right;
    int bottom;

    /** Degrees, clockwise positive. */
    float angle;
}
