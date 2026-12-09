package be.lafargue.paperwork.web;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * One definition (type, category, tag or rule) joined with its usage statistics
 * (analyse-fonctionnelle.md 3.7, 6.3). {@code createdAt}/{@code lastUsedAt}/{@code useCount} fall
 * back to unknown/never when the definition predates {@link be.lafargue.paperwork.storage.UsageStore}
 * or was never archived with.
 */
public record DefinitionRow<T>(T definition, Instant createdAt, Instant lastUsedAt, int useCount) {

  private static final DateTimeFormatter DISPLAY_FORMAT =
      DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());

  public boolean neverUsed() {
    return useCount == 0;
  }

  public String createdAtDisplay() {
    return createdAt == null ? "—" : DISPLAY_FORMAT.format(createdAt);
  }

  public String lastUsedAtDisplay() {
    return lastUsedAt == null ? "—" : DISPLAY_FORMAT.format(lastUsedAt);
  }
}
