package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.naming.PathTemplate;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.PhraseMatcher;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Detection (analyse-fonctionnelle.md 5.3): a pure, deterministic function of the extracted text,
 * the current definitions and the user's own choices, which always win over a fresh count.
 */
public final class Detector {

  private Detector() {}

  public static Proposition detect(ExtractedText text, Definitions definitions, UserChoices userChoices) {
    List<TypeCandidate> typeCandidates = matchTypes(text, definitions.activeTypes());
    String selectedType = userChoices.type() != null ? userChoices.type() : preselectType(typeCandidates);

    List<RuleCandidate> ruleCandidates = matchRules(text, definitions, selectedType);
    String selectedRuleId = resolveSelectedRule(ruleCandidates, userChoices.ruleId());

    return new Proposition(typeCandidates, selectedType, ruleCandidates, selectedRuleId);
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
}
