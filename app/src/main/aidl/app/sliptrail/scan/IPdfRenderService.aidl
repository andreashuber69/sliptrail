package app.sliptrail.scan;

import app.sliptrail.scan.RenderedPage;

/** The PDF renderer in the isolated process of PdfRenderService: one PDF at a time, one page at a time. */
interface IPdfRenderService {
    /**
     * Opens the PDF that pdf reads from and returns its number of pages. Binder carries only a few exceptions, and these say what
     * went wrong: a SecurityException if the PDF asks for a password, an IllegalArgumentException if it is damaged, and an
     * IllegalStateException for anything else.
     */
    int open(in ParcelFileDescriptor pdf);

    /** Draws page index (from 0) on white at 150 dpi, at most maxEdge pixels along its longer side, with its text layer if the phone has one. */
    RenderedPage draw(int index, int maxEdge);

    /** Closes the PDF. */
    void close();
}
