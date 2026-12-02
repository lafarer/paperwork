package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.TextNormalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Detection (analyse-fonctionnelle.md 5.3): a pure, deterministic function of the extracted text,
 * the current definitions and the user's own choices, which always win over a fresh count.
 */
public final class Detector {

  private Detector() {}

  public static Proposition detect(ExtractedText text, Definitions definitions, UserChoices userChoices) {
    List<TypeCandidate> candidates = matchTypes(text, definitions.activeTypes());
    String selected = userChoices.type() != null ? userChoices.type() : preselect(candidates);
    return new Proposition(candidates, selected);
  }

  private static List<TypeCandidate> matchTypes(ExtractedText text, List<Type> activeTypes) {
    String paddedText = " " + text.normalizedText() + " ";
    List<TypeCandidate> candidates = new ArrayList<>();
    for (Type type : activeTypes) {
      int matchCount = (int) type.keywords().stream().filter(keyword -> containsKeyword(paddedText, keyword)).count();
      if (matchCount > 0) {
        candidates.add(new TypeCandidate(type.name(), matchCount));
      }
    }
    return candidates;
  }

  private static boolean containsKeyword(String paddedNormalizedText, String keyword) {
    String normalizedKeyword = normalize(keyword);
    return !normalizedKeyword.isEmpty() && paddedNormalizedText.contains(" " + normalizedKeyword + " ");
  }

  private static String normalize(String value) {
    return Arrays.stream(value.trim().split("\\s+"))
        .map(TextNormalizer::normalizeWord)
        .filter(word -> !word.isEmpty())
        .reduce((a, b) -> a + " " + b)
        .orElse("");
  }

  private static String preselect(List<TypeCandidate> candidates) {
    if (candidates.isEmpty()) {
      return null;
    }
    int maxCount = candidates.stream().mapToInt(TypeCandidate::matchCount).max().orElseThrow();
    List<TypeCandidate> withMaxCount = candidates.stream().filter(c -> c.matchCount() == maxCount).toList();
    return withMaxCount.size() == 1 ? withMaxCount.get(0).name() : null;
  }
}
