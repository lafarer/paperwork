package be.lafargue.paperwork.web;

import java.time.Instant;

/**
 * One definition (type, genre, tag or rule) joined with its usage statistics
 * (analyse-fonctionnelle.md 3.7, 6.3). {@code createdAt}/{@code lastUsedAt}/{@code useCount} fall
 * back to unknown/never when the definition predates {@link be.lafargue.paperwork.storage.UsageStore}
 * or was never archived with.
 */
public record DefinitionRow<T>(T definition, Instant createdAt, Instant lastUsedAt, int useCount) {

  public boolean neverUsed() {
    return useCount == 0;
  }
}
