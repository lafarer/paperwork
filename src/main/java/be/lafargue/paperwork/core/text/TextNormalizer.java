package be.lafargue.paperwork.core.text;

import java.text.Normalizer;

/**
 * Normalizes a single word for comparison (analyse 3.6): no accents or diacritics, lower case, no
 * apostrophes or punctuation. Decomposing to NFD, then dropping non-spacing marks and anything
 * that isn't a letter or digit, covers all three in one pass.
 */
public final class TextNormalizer {

  private TextNormalizer() {}

  public static String normalizeWord(String raw) {
    String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
    StringBuilder result = new StringBuilder(decomposed.length());
    for (int i = 0; i < decomposed.length(); i++) {
      char c = decomposed.charAt(i);
      if (Character.getType(c) == Character.NON_SPACING_MARK) {
        continue;
      }
      if (Character.isLetterOrDigit(c)) {
        result.append(Character.toLowerCase(c));
      }
    }
    return result.toString();
  }
}
