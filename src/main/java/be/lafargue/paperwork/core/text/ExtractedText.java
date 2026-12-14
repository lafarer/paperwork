package be.lafargue.paperwork.core.text;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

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

  /**
   * Every occurrence of {@code phrase} in this document, as {@link TextPosition}s, for
   * highlighting (architecture.md §4.2). An occurrence that spans two pages is discarded: words
   * never actually straddle a page break.
   */
  public List<TextPosition> positionsOf(String phrase) {
    List<TextPosition> positions = new ArrayList<>();
    for (PhraseMatcher.Span span : PhraseMatcher.findAll(PhraseMatcher.pad(normalizedText), phrase)) {
      TextPosition position = positionOf(span);
      if (position != null) {
        positions.add(position);
      }
    }
    return positions;
  }

  private TextPosition positionOf(PhraseMatcher.Span span) {
    int page = -1;
    int wordStart = -1;
    int wordEnd = -1;
    for (NormalizedWord word : normalizedWords) {
      if (word.end() <= span.start() || word.start() >= span.end()) {
        continue;
      }
      if (page == -1) {
        page = word.page();
      } else if (word.page() != page) {
        return null;
      }
      wordStart = wordStart == -1 ? word.wordIndex() : wordStart;
      wordEnd = word.wordIndex();
    }
    return page == -1 ? null : new TextPosition(page, wordStart, wordEnd);
  }

  /** The rectangles of the words a {@link TextPosition} covers, for highlighting (architecture.md §4.3, §6.3). */
  public List<Rectangle> rectanglesOf(TextPosition position) {
    for (Page page : pages) {
      if (page.number() == position.page()) {
        return page.words().subList(position.wordStart(), position.wordEnd() + 1).stream().map(Word::rectangle).toList();
      }
    }
    return List.of();
  }

  /** One page's original (non-normalized) words, joined back into readable text. */
  public record PageText(int number, String text) {}

  /** The original text of each page, for display (not for matching - see {@link #normalizedText}). */
  public List<PageText> originalTextByPage() {
    return pages.stream()
        .map(page -> new PageText(page.number(), page.words().stream().map(Word::text).collect(Collectors.joining(" "))))
        .toList();
  }
}
