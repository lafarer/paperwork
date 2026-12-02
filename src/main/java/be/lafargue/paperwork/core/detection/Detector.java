package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.dates.DateRecognizer;
import be.lafargue.paperwork.core.dates.DetectedDate;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.naming.PathTemplate;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.PhraseMatcher;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Detection (analyse-fonctionnelle.md 5.3): a pure, deterministic function of the extracted text,
 * the current definitions, the user's own choices (which always win over a fresh count) and
 * today's date (architecture.md 4.2).
 */
public final class Detector {

  private Detector() {}

  public static Proposition detect(ExtractedText text, Definitions definitions, UserChoices userChoices, LocalDate today) {
    List<TypeCandidate> typeCandidates = matchTypes(text, definitions.activeTypes());
    String selectedType = userChoices.type() != null ? userChoices.type() : preselectType(typeCandidates);

    List<RuleCandidate> ruleCandidates = matchRules(text, definitions, selectedType);
    String selectedRuleId = resolveSelectedRule(ruleCandidates, userChoices.ruleId());

    List<DetectedDate> dateCandidates = DateRecognizer.findAll(text.pages(), today);
    Optional<Rule> selectedRule = selectedRuleId != null ? definitions.ruleById(selectedRuleId) : Optional.empty();
    LocalDate selectedDate =
        userChoices.date() != null ? userChoices.date() : preselectDate(dateCandidates, selectedRule.orElse(null));

    return new Proposition(typeCandidates, selectedType, ruleCandidates, selectedRuleId, dateCandidates, selectedDate);
  }

  private static List<TypeCandidate> matchTypes(ExtractedText text, List<Type> activeTypes) {
    String paddedText = PhraseMatcher.pad(text.normalizedText());
    List<TypeCandidate> candidates = new ArrayList<>();
    for (Type type : activeTypes) {
      int matchCount =
          (int) type.keywords().stream().filter(keyword -> PhraseMatcher.matches(paddedText, keyword)).count();
      if (matchCount > 0) {
        candidates.add(new TypeCandidate(type.name(), matchCount));
      }
    }
    return candidates;
  }

  private static String preselectType(List<TypeCandidate> candidates) {
    if (candidates.isEmpty()) {
      return null;
    }
    int maxCount = candidates.stream().mapToInt(TypeCandidate::matchCount).max().orElseThrow();
    List<TypeCandidate> withMaxCount = candidates.stream().filter(c -> c.matchCount() == maxCount).toList();
    return withMaxCount.size() == 1 ? withMaxCount.get(0).name() : null;
  }

  private static List<RuleCandidate> matchRules(ExtractedText text, Definitions definitions, String selectedType) {
    if (selectedType == null) {
      return List.of();
    }
    Optional<String> selectedTypeId =
        definitions.types().stream().filter(type -> type.name().equals(selectedType)).map(Type::id).findFirst();
    if (selectedTypeId.isEmpty()) {
      return List.of();
    }
    String paddedText = PhraseMatcher.pad(text.normalizedText());
    Map<String, String> previewValues = Map.of("type", Slugifier.slugify(selectedType));

    List<RuleCandidate> candidates = new ArrayList<>();
    for (Rule rule : definitions.activeRules()) {
      if (!rule.typeId().equals(selectedTypeId.get()) || !rule.contains().matches(paddedText)) {
        continue;
      }
      String pathPreview = PathTemplate.resolve(rule.path(), previewValues);
      String fileNamePreview = rule.fileName() != null ? PathTemplate.resolve(rule.fileName(), previewValues) : null;
      candidates.add(new RuleCandidate(rule.id(), rule.name(), pathPreview, fileNamePreview));
    }
    return candidates;
  }

  /** Honors a saved choice only as long as it is still a valid candidate (the type may have changed since). */
  private static String resolveSelectedRule(List<RuleCandidate> candidates, String savedChoice) {
    if (savedChoice != null && candidates.stream().anyMatch(candidate -> candidate.id().equals(savedChoice))) {
      return savedChoice;
    }
    return candidates.size() == 1 ? candidates.get(0).id() : null;
  }

  /**
   * The date whose label matches the selected rule's preferred label; failing that, one whose
   * label looks like an issuance date; failing that, the first date of the document
   * (analyse-fonctionnelle.md 7).
   */
  private static LocalDate preselectDate(List<DetectedDate> candidates, Rule selectedRule) {
    if (candidates.isEmpty()) {
      return null;
    }
    if (selectedRule != null && selectedRule.preferredDateLabel() != null) {
      String preferred = PhraseMatcher.normalizePhrase(selectedRule.preferredDateLabel());
      Optional<DetectedDate> byPreferredLabel =
          candidates.stream()
              .filter(candidate -> PhraseMatcher.normalizePhrase(candidate.label()).equals(preferred))
              .findFirst();
      if (byPreferredLabel.isPresent()) {
        return byPreferredLabel.get().date();
      }
    }
    Optional<DetectedDate> issuanceLike = candidates.stream().filter(Detector::looksLikeAnIssuanceDate).findFirst();
    if (issuanceLike.isPresent()) {
      return issuanceLike.get().date();
    }
    return candidates.get(0).date();
  }

  private static boolean looksLikeAnIssuanceDate(DetectedDate candidate) {
    String label = PhraseMatcher.normalizePhrase(candidate.label());
    return label.equals("date") || label.endsWith(" le") || label.contains("emission") || label.contains("emis");
  }
}
