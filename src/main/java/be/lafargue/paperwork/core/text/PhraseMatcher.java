package be.lafargue.paperwork.core.text;

import java.util.Arrays;

/**
 * Whether a phrase (one or several words) is found at word boundaries in normalized text
 * (analyse-fonctionnelle.md 3.5, 3.6). Shared by type keywords, rule conditions, and tag search
 * values.
 */
public final class PhraseMatcher {

  private PhraseMatcher() {}

  /** Pads normalized text with boundary spaces once, so several phrases can be checked cheaply. */
  public static String pad(String normalizedText) {
    return " " + normalizedText + " ";
  }

  public static boolean matches(String paddedNormalizedText, String phrase) {
    String normalizedPhrase = normalizePhrase(phrase);
    return !normalizedPhrase.isEmpty() && paddedNormalizedText.contains(pad(normalizedPhrase));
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
