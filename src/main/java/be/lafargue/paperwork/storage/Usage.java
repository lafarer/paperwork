package be.lafargue.paperwork.storage;

import java.time.Instant;

/**
 * Usage statistics for one definition (type, category, tag or rule), kept apart from the definition
 * files so they are not rewritten at every archival (analyse-fonctionnelle.md 3.7).
 */
public record Usage(String definitionId, Instant createdAt, Instant lastUsedAt, int useCount) {

  public static Usage createdAt(String definitionId, Instant createdAt) {
    return new Usage(definitionId, createdAt, null, 0);
  }

  public Usage used(Instant usedAt) {
    return new Usage(definitionId, createdAt, usedAt, useCount + 1);
  }

  public boolean neverUsed() {
    return useCount == 0;
  }
}
