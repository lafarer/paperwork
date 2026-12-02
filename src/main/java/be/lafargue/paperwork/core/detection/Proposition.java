package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.dates.DetectedDate;
import java.time.LocalDate;
import java.util.List;

/**
 * Result of the detection: candidates found and the retained selections (architecture.md 4.1).
 * Grows fields (tags) as the tranches that compute them land.
 */
public record Proposition(
    List<TypeCandidate> typeCandidates,
    String selectedType,
    List<RuleCandidate> ruleCandidates,
    String selectedRuleId,
    List<DetectedDate> dateCandidates,
    LocalDate selectedDate) {

  public Proposition {
    typeCandidates = List.copyOf(typeCandidates);
    ruleCandidates = List.copyOf(ruleCandidates);
    dateCandidates = List.copyOf(dateCandidates);
  }

  public Proposition(List<TypeCandidate> typeCandidates, String selectedType) {
    this(typeCandidates, selectedType, List.of(), null, List.of(), null);
  }

  public Proposition(
      List<TypeCandidate> typeCandidates, String selectedType, List<RuleCandidate> ruleCandidates, String selectedRuleId) {
    this(typeCandidates, selectedType, ruleCandidates, selectedRuleId, List.of(), null);
  }

  public static final Proposition NONE = new Proposition(List.of(), null, List.of(), null, List.of(), null);
}
