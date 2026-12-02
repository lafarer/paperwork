package be.lafargue.paperwork.core.detection;

import java.util.List;

/**
 * Result of the detection: candidates found and the retained selections (architecture.md 4.1).
 * Grows fields (tags, dates) as the tranches that compute them land.
 */
public record Proposition(
    List<TypeCandidate> typeCandidates, String selectedType, List<RuleCandidate> ruleCandidates, String selectedRuleId) {

  public Proposition {
    typeCandidates = List.copyOf(typeCandidates);
    ruleCandidates = List.copyOf(ruleCandidates);
  }

  public Proposition(List<TypeCandidate> typeCandidates, String selectedType) {
    this(typeCandidates, selectedType, List.of(), null);
  }

  public static final Proposition NONE = new Proposition(List.of(), null, List.of(), null);
}
