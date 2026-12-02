package be.lafargue.paperwork.core.text;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Whether a phrase (one or several words) is found at word boundaries in normalized text
 * (analyse-fonctionnelle.md 3.5, 3.6). Shared by type keywords, rule conditions, and tag search
 * values.
 */
public final class PhraseMatcher {

  private PhraseMatcher() {}

  /** A phrase occurrence, as a {@code [start,end)} range in the (unpadded) normalized text. */
  public record Span(int start, int end) {}

  /** Pads normalized text with boundary spaces once, so several phrases can be checked cheaply. */
  public static String pad(String normalizedText) {
    return " " + normalizedText + " ";
  }

  public static boolean matches(String paddedNormalizedText, String phrase) {
    return !findAll(paddedNormalizedText, phrase).isEmpty();
  }

  /** Every occurrence of {@code phrase} at word boundaries, for highlighting (architecture.md §4.2). */
  public static List<Span> findAll(String paddedNormalizedText, String phrase) {
    String normalizedPhrase = normalizePhrase(phrase);
    List<Span> spans = new ArrayList<>();
    if (normalizedPhrase.isEmpty()) {
      return spans;
    }
    String paddedPhrase = pad(normalizedPhrase);
    int from = 0;
    int index;
    while ((index = paddedNormalizedText.indexOf(paddedPhrase, from)) != -1) {
      spans.add(new Span(index, index + normalizedPhrase.length()));
      from = index + 1;
    }
    return spans;
  }

  /** Normalizes a whole phrase word by word (unlike {@link TextNormalizer#normalizeWord}, keeps the spaces between words). */
  public static String normalizePhrase(String value) {
    return Arrays.stream(value.trim().split("\\s+"))
        .map(TextNormalizer::normalizeWord)
        .filter(word -> !word.isEmpty())
        .reduce((a, b) -> a + " " + b)
        .orElse("");
  }
}
