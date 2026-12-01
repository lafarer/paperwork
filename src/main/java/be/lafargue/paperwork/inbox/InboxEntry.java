package be.lafargue.paperwork.inbox;

import be.lafargue.paperwork.core.document.DocumentFormat;
import java.time.Instant;

/**
 * A stable, identified document in the inbox. {@code format} is {@code null} when the document is
 * unsupported, in which case {@code unsupportedExtension} carries the raw extension so the web
 * layer can render a localized reason (messages.properties), instead of baking one language into
 * this backend-only record.
 */
public record InboxEntry(
    String relativePath,
    long size,
    Instant lastModifiedTime,
    String sha256,
    DocumentFormat format,
    String unsupportedExtension,
    boolean duplicate) {

  public boolean supported() {
    return format != null;
  }
}
