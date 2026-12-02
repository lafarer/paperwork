package be.lafargue.paperwork.core.detection;

import java.util.List;

/**
 * Result of the detection: candidates found and the retained selection (architecture.md 4.1).
 * Grows fields (tags, dates, rule, name, path) as the tranches that compute them land.
 */
public record Proposition(List<TypeCandidate> typeCandidates, String selectedType) {

  public Proposition {
    typeCandidates = List.copyOf(typeCandidates);
  }

  public static final Proposition NONE = new Proposition(List.of(), null);
}
