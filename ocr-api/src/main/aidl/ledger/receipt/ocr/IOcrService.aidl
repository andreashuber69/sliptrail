package ledger.receipt.ocr;

/** Text recognition in the OCR helper app. */
interface IOcrService {
    /** The helper app's package, and this service's class in it. */
    const String PACKAGE = "ledger.receipt.ocr";
    const String SERVICE = "ledger.receipt.ocr.OcrService";

    /** Returns the text in the encoded image (JPEG, PNG, HEIF, ...) that image reads from. */
    String recognize(in ParcelFileDescriptor image);

    /** Self-test: the name of this service's process. */
    String processName();

    /** Self-test: tries a network connection and returns its error, or null if it connected. */
    String connectionError();
}
