package ledger.receipt.ocr;

import ledger.receipt.ocr.OcrResult;

/** Text recognition in the OCR helper app. */
interface IOcrService {
    /** The helper app's package, and this service's class in it. */
    const String PACKAGE = "ledger.receipt.ocr";
    const String SERVICE = "ledger.receipt.ocr.OcrService";

    /** Reads the text in the encoded image (JPEG, PNG, HEIF, ...) that image reads from. */
    OcrResult recognize(in ParcelFileDescriptor image);

    /** Self-test: the name of this service's process. */
    String processName();

    /** Self-test: tries a network connection and returns its error, or null if it connected. */
    String connectionError();

    /**
     * Self-test: how the helper's process last ended at or after since (milliseconds since the
     * epoch), with a native crash's details, or null if it hasn't.
     */
    String exitSince(long since);
}
