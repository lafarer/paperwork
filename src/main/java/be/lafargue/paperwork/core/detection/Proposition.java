package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.dates.DetectedDate;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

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
    List<CategorySelection> tagSelections,
    List<String> missingRequestedCategoryNames,
    List<RuleCandidate> inactiveRuleCandidates) {

  public Proposition {
    typeCandidates = List.copyOf(typeCandidates);
    ruleCandidates = List.copyOf(ruleCandidates);
    dateCandidates = List.copyOf(dateCandidates);
    tagSelections = List.copyOf(tagSelections);
    missingRequestedCategoryNames = List.copyOf(missingRequestedCategoryNames);
    inactiveRuleCandidates = List.copyOf(inactiveRuleCandidates);
  }

  public Proposition(List<TypeCandidate> typeCandidates, String selectedType) {
    this(typeCandidates, selectedType, List.of(), null, List.of(), null, List.of(), List.of(), List.of());
  }

  public Proposition(
      List<TypeCandidate> typeCandidates, String selectedType, List<RuleCandidate> ruleCandidates, String selectedRuleId) {
    this(typeCandidates, selectedType, ruleCandidates, selectedRuleId, List.of(), null, List.of(), List.of(), List.of());
  }

  public Proposition(
      List<TypeCandidate> typeCandidates,
      String selectedType,
      List<RuleCandidate> ruleCandidates,
      String selectedRuleId,
      List<DetectedDate> dateCandidates,
      LocalDate selectedDate) {
    this(typeCandidates, selectedType, ruleCandidates, selectedRuleId, dateCandidates, selectedDate, List.of(), List.of(), List.of());
  }

  public static final Proposition NONE =
      new Proposition(List.of(), null, List.of(), null, List.of(), null, List.of(), List.of(), List.of());

  /**
   * Whether every choice is resolved and the document could be archived right now, without asking
   * anything more of the user (analyse-fonctionnelle.md §6.1, backlog.md tranche 9). A rule chosen
   * by hand among several valid ones still counts as resolved; a document falling back to
   * {@code divers/a-classer/} (no {@code selectedRuleId}) never does.
   */
  public boolean ready() {
    return selectedType != null && selectedRuleId != null && selectedDate != null && missingRequestedCategoryNames.isEmpty();
  }

  /**
   * Whether the document could be archived right now (analyse-fonctionnelle.md §6.2 Valider):
   * unlike {@link #ready()}, this does not require a rule - without one, the document simply falls
   * back to {@code divers/a-classer/}.
   */
  public boolean canValidate() {
    return selectedDate != null && missingRequestedCategoryNames.isEmpty();
  }

  /** The candidate behind the selected rule, if any, for its own path/file name preview in the review. */
  public Optional<RuleCandidate> selectedRuleCandidate() {
    return ruleCandidates.stream().filter(candidate -> candidate.id().equals(selectedRuleId)).findFirst();
  }
}
