package be.lafargue.paperwork.core.definitions;

import be.lafargue.paperwork.core.text.PhraseMatcher;
import java.util.List;
import java.util.Optional;

/**
 * "L'un de" a list of alternatives, each a list of texts that must "tous" be present
 * (analyse-fonctionnelle.md 3.5). Matching happens on the word-bounded, normalized text.
 */
public record ContainsExpression(List<List<String>> alternatives) {

  public ContainsExpression {
    if (alternatives == null || alternatives.isEmpty()) {
      throw new IllegalArgumentException("alternatives is required");
    }
    if (alternatives.stream().anyMatch(texts -> texts == null || texts.isEmpty())) {
      throw new IllegalArgumentException("Every alternative needs at least one text");
    }
    alternatives = alternatives.stream().map(List::copyOf).toList();
  }

  public boolean matches(String paddedNormalizedText) {
    return matchingAlternative(paddedNormalizedText).isPresent();
  }

  /** The first alternative whose texts are all present, for highlighting them (architecture.md §4.2). */
  public Optional<List<String>> matchingAlternative(String paddedNormalizedText) {
    return alternatives.stream()
        .filter(allOf -> allOf.stream().allMatch(text -> PhraseMatcher.matches(paddedNormalizedText, text)))
        .findFirst();
  }

  /** Every text across every alternative, for a flat display regardless of how they are grouped. */
  public List<String> flattenedTexts() {
    return alternatives.stream().flatMap(List::stream).toList();
  }

  /** Whether this is exactly "any of" a flat list (one text per alternative), as the simple UI toggle produces. */
  public boolean isAnyOfSingleTexts() {
    return alternatives.size() > 1 && alternatives.stream().allMatch(group -> group.size() == 1);
  }
}
