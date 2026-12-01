package be.lafargue.paperwork.extraction;

/** A document could not be extracted (PDF unreadable, OCR failed or timed out). */
public class TextExtractionException extends Exception {

  public TextExtractionException(String message) {
    super(message);
  }

  public TextExtractionException(String message, Throwable cause) {
    super(message, cause);
  }
}
