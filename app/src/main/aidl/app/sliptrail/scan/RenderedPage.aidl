package app.sliptrail.scan;

import android.os.SharedMemory;
import app.sliptrail.scan.PdfTextRun;

/** A page as the isolated process drew it. Nothing in it is trusted: the app checks the sizes before it reads the pixels. */
parcelable RenderedPage {
    /** The image in pixels, and the page in points (1/72 inch). */
    int width;
    int height;
    int pageWidth;
    int pageHeight;
    /** The pixels of the image, ARGB_8888, rows after one another. */
    SharedMemory pixels;
    /** Whether the phone gave a text layer, and its runs. */
    boolean hasTextLayer;
    PdfTextRun[] textRuns;
}
