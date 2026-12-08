package ledger.receipt.ocr;

/** Text recognition in the isolated OCR process. */
interface IOcrService {
    /** Returns the text in the encoded image (JPEG, PNG, HEIF, ...) that image reads from. */
    String recognize(in ParcelFileDescriptor image);

    /** Self-test: the name of this service's process. */
    String processName();

    /** Self-test: whether this service runs in an isolated process. */
    boolean isIsolated();

    /** Self-test: tries a network connection and returns its error, or null if it connected. */
    String connectionError();

    /** Self-test: the last exception that a background thread didn't catch, or null. */
    String uncaughtError();
}
