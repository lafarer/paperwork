package be.lafargue.paperwork.core.text;

import java.util.List;

/**
 * Detects a PDF text layer that is likely a historic bad OCR pass baked in by the scanning
 * software, rather than genuine extractable text (architecture.md D10). The signature: words that
 * alternate between letter runs and digit runs many times, as columns merge character by
 * character on a dense multi-column layout. A real word, IBAN, or reference number almost never
 * does this - they stay in one run (all letters, or all digits) - so this stays safe against long
 * alphanumeric identifiers that are common in real documents.
 */
public final class GarbledTextDetector {

  private static final int WORD_MIN_TRANSITIONS = 3;
  private static final int MIN_GARBLED_WORDS = 3;
  private static final double GARBLED_RATIO = 0.03;

  private GarbledTextDetector() {}

  public static boolean isGarbled(List<Word> words) {
    if (words.isEmpty()) {
      return false;
    }
    long garbledCount = words.stream().filter(word -> transitions(word.text()) >= WORD_MIN_TRANSITIONS).count();
    return garbledCount >= Math.max(MIN_GARBLED_WORDS, GARBLED_RATIO * words.size());
  }

  /** Counts letter-to-digit and digit-to-letter switches in the cleaned (letters/digits only) word. */
  private static int transitions(String rawWord) {
    int transitions = 0;
    Boolean previousWasDigit = null;
    for (int i = 0; i < rawWord.length(); i++) {
      char c = rawWord.charAt(i);
      Boolean isDigit;
      if (Character.isDigit(c)) {
        isDigit = true;
      } else if (Character.isLetter(c)) {
        isDigit = false;
      } else {
        continue;
      }
      if (previousWasDigit != null && !previousWasDigit.equals(isDigit)) {
        transitions++;
      }
      previousWasDigit = isDigit;
    }
    return transitions;
  }
}
