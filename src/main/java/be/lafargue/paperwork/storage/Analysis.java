package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.core.text.ExtractedText;
import java.time.Instant;

/**
 * The extraction result for one document, identified by its content fingerprint
 * (architecture.md D3). {@code extractedText} is set only when {@code status} is
 * {@link Status#EXTRACTED}; {@code errorMessage} only when it is {@link Status#ERROR}.
 */
public record Analysis(
    int version,
    String sha256,
    String relativePath,
    Status status,
    ExtractedText extractedText,
    String errorMessage,
    Instant updatedAt) {

  public enum Status {
    WAITING,
    EXTRACTED,
    ERROR
  }

  public static final int CURRENT_VERSION = 1;

  public static Analysis waiting(String sha256, String relativePath, Instant now) {
    return new Analysis(CURRENT_VERSION, sha256, relativePath, Status.WAITING, null, null, now);
  }

  public static Analysis extracted(String sha256, String relativePath, ExtractedText extractedText, Instant now) {
    return new Analysis(CURRENT_VERSION, sha256, relativePath, Status.EXTRACTED, extractedText, null, now);
  }

  public static Analysis failed(String sha256, String relativePath, String errorMessage, Instant now) {
    return new Analysis(CURRENT_VERSION, sha256, relativePath, Status.ERROR, null, errorMessage, now);
  }
}
