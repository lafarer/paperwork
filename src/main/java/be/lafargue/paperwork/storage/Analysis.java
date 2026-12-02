package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.text.ExtractedText;
import java.time.Instant;

/**
 * The extraction result for one document, identified by its content fingerprint
 * (architecture.md D3). {@code extractedText} is set only when {@code status} is
 * {@link Status#EXTRACTED}; {@code errorMessage} only when it is {@link Status#ERROR}.
 * {@code userChoices} is set only once the user has picked something in the review
 * (analyse-fonctionnelle.md 5.4); it survives a re-analysis of the extraction.
 */
public record Analysis(
    int version,
    String sha256,
    String relativePath,
    Status status,
    ExtractedText extractedText,
    String errorMessage,
    UserChoices userChoices,
    Instant updatedAt) {

  public enum Status {
    WAITING,
    EXTRACTED,
    ERROR
  }

  public static final int CURRENT_VERSION = 1;

  public static Analysis waiting(String sha256, String relativePath, Instant now) {
    return new Analysis(CURRENT_VERSION, sha256, relativePath, Status.WAITING, null, null, null, now);
  }

  public static Analysis extracted(String sha256, String relativePath, ExtractedText extractedText, Instant now) {
    return new Analysis(CURRENT_VERSION, sha256, relativePath, Status.EXTRACTED, extractedText, null, null, now);
  }

  public static Analysis failed(String sha256, String relativePath, String errorMessage, Instant now) {
    return new Analysis(CURRENT_VERSION, sha256, relativePath, Status.ERROR, null, errorMessage, null, now);
  }

  public Analysis withUserChoices(UserChoices choices) {
    return new Analysis(version, sha256, relativePath, status, extractedText, errorMessage, choices, updatedAt);
  }
}
