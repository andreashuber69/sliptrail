package app.sliptrail.scan;

/** A piece of a page's text layer: its text and the rectangles it covers, as left, top, right and bottom in points, one after another. */
parcelable PdfTextRun {
    String text;
    float[] bounds;
}
