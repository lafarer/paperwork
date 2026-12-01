package be.lafargue.paperwork.core.text;

import java.util.ArrayList;
import java.util.List;

/**
 * A document's text, kept both as original words per page (for highlighting, architecture.md 4.3)
 * and as a single normalized string with a correspondence table back to the original words.
 */
public record ExtractedText(List<Page> pages, String normalizedText, List<NormalizedWord> normalizedWords) {

  public ExtractedText {
    pages = List.copyOf(pages);
    normalizedWords = List.copyOf(normalizedWords);
  }

  public static ExtractedText from(List<Page> pages) {
    StringBuilder normalizedText = new StringBuilder();
    List<NormalizedWord> normalizedWords = new ArrayList<>();
    for (Page page : pages) {
      List<Word> words = page.words();
      for (int wordIndex = 0; wordIndex < words.size(); wordIndex++) {
        String normalized = TextNormalizer.normalizeWord(words.get(wordIndex).text());
        if (normalized.isEmpty()) {
          continue;
        }
        if (!normalizedText.isEmpty()) {
          normalizedText.append(' ');
        }
        int start = normalizedText.length();
        normalizedText.append(normalized);
        normalizedWords.add(new NormalizedWord(start, normalizedText.length(), page.number(), wordIndex));
      }
    }
    return new ExtractedText(pages, normalizedText.toString(), normalizedWords);
  }
}
