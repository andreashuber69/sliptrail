package ledger.receipt.ocr;

/** Text recognition in the isolated OCR process. */
interface IOcrService {
    /** Returns the text in the encoded image (JPEG, PNG, HEIF, ...) that image reads from. */
    String recognize(in ParcelFileDescriptor image);
}
