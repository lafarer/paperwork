package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.dates.DetectedDate;
import java.time.LocalDate;
import java.util.List;

/**
 * Result of the detection: candidates found and the retained selections (architecture.md 4.1).
 */
public record Proposition(
    List<TypeCandidate> typeCandidates,
    String selectedType,
    List<RuleCandidate> ruleCandidates,
    String selectedRuleId,
    List<DetectedDate> dateCandidates,
    LocalDate selectedDate,
    List<GenreSelection> tagSelections,
    List<String> missingRequestedGenreNames) {

  public Proposition {
    typeCandidates = List.copyOf(typeCandidates);
    ruleCandidates = List.copyOf(ruleCandidates);
    dateCandidates = List.copyOf(dateCandidates);
    tagSelections = List.copyOf(tagSelections);
    missingRequestedGenreNames = List.copyOf(missingRequestedGenreNames);
  }

  public Proposition(List<TypeCandidate> typeCandidates, String selectedType) {
    this(typeCandidates, selectedType, List.of(), null, List.of(), null, List.of(), List.of());
  }

  public Proposition(
      List<TypeCandidate> typeCandidates, String selectedType, List<RuleCandidate> ruleCandidates, String selectedRuleId) {
    this(typeCandidates, selectedType, ruleCandidates, selectedRuleId, List.of(), null, List.of(), List.of());
  }

  public Proposition(
      List<TypeCandidate> typeCandidates,
      String selectedType,
      List<RuleCandidate> ruleCandidates,
      String selectedRuleId,
      List<DetectedDate> dateCandidates,
      LocalDate selectedDate) {
    this(typeCandidates, selectedType, ruleCandidates, selectedRuleId, dateCandidates, selectedDate, List.of(), List.of());
  }

  public static final Proposition NONE =
      new Proposition(List.of(), null, List.of(), null, List.of(), null, List.of(), List.of());
}
