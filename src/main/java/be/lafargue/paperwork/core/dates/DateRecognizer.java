package be.lafargue.paperwork.core.dates;

import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.TextPosition;
import be.lafargue.paperwork.core.text.Word;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds every date in a document and its label (analyse-fonctionnelle.md §7, architecture.md
 * §4.3): words are grouped into lines by vertical overlap of their rectangles (the extractors
 * already hand them over in reading order), each line's raw text is scanned for the formats of
 * {@link DateFormats}, and the label is the text that precedes the match on its own line or, when
 * there is none, the nearest non-blank line above whose horizontal span overlaps the match (the
 * column-header case of a table). Two matches with the same date and label are collapsed into one.
 */
public final class DateRecognizer {

  private DateRecognizer() {}

  public static List<DetectedDate> findAll(List<Page> pages, LocalDate today) {
    List<DetectedDate> result = new ArrayList<>();
    Set<String> seen = new LinkedHashSet<>();
    for (Page page : pages) {
      List<Line> lines = Line.reconstruct(page.words());
      for (int lineIndex = 0; lineIndex < lines.size(); lineIndex++) {
        Line line = lines.get(lineIndex);
        for (DateFormats.Match match : DateFormats.scan(line.text(), today)) {
          String label = labelOf(lines, lineIndex, match);
          int[] wordRange = line.wordRangeOf(match.start(), match.end());
          String key = match.date() + "|" + label;
          if (seen.add(key)) {
            String matchedText = line.text().substring(match.start(), match.end());
            result.add(
                new DetectedDate(
                    match.date(), label, matchedText, new TextPosition(page.number(), wordRange[0], wordRange[1])));
          }
        }
      }
    }
    return result;
  }

  private static String labelOf(List<Line> lines, int lineIndex, DateFormats.Match match) {
    Line line = lines.get(lineIndex);
    String before = line.text().substring(0, match.start()).trim();
    if (!before.isEmpty()) {
      return before;
    }
    Rectangle first = line.wordRectangleAt(match.start());
    Rectangle last = line.wordRectangleAt(Math.max(match.start(), match.end() - 1));
    double x0 = first.x0();
    double x1 = last.x1();
    for (int i = lineIndex - 1; i >= 0; i--) {
      Line above = lines.get(i);
      if (above.text().isBlank()) {
        continue;
      }
      if (above.x1() > x0 && above.x0() < x1) {
        return above.text().trim();
      }
    }
    return "";
  }

  /** One visual line of a page, reconstructed purely from word rectangles. */
  private static final class Line {

    private record WordSpan(int wordIndex, int start, int end, Rectangle rectangle) {}

    private final String text;
    private final List<WordSpan> spans;
    private final double x0;
    private final double x1;

    private Line(String text, List<WordSpan> spans, double x0, double x1) {
      this.text = text;
      this.spans = spans;
      this.x0 = x0;
      this.x1 = x1;
    }

    String text() {
      return text;
    }

    double x0() {
      return x0;
    }

    double x1() {
      return x1;
    }

    Rectangle wordRectangleAt(int offset) {
      for (WordSpan span : spans) {
        if (offset >= span.start() && offset < span.end()) {
          return span.rectangle();
        }
      }
      return spans.get(spans.size() - 1).rectangle();
    }

    int[] wordRangeOf(int start, int end) {
      int first = -1;
      int last = -1;
      for (WordSpan span : spans) {
        if (span.end() > start && span.start() < end) {
          if (first == -1) {
            first = span.wordIndex();
          }
          last = span.wordIndex();
        }
      }
      return new int[] {first, last};
    }

    /**
     * Words are already in reading order; two consecutive words belong to the same line as long
     * as their rectangles overlap vertically, and a new line starts otherwise.
     */
    static List<Line> reconstruct(List<Word> words) {
      List<Line> lines = new ArrayList<>();
      List<Integer> current = new ArrayList<>();
      double top = 0;
      double bottom = 0;
      for (int i = 0; i < words.size(); i++) {
        Rectangle rectangle = words.get(i).rectangle();
        boolean sameLine = !current.isEmpty() && rectangle.y0() < bottom && rectangle.y1() > top;
        if (!current.isEmpty() && !sameLine) {
          lines.add(buildLine(words, current));
          current = new ArrayList<>();
        }
        current.add(i);
        top = current.size() == 1 ? rectangle.y0() : Math.min(top, rectangle.y0());
        bottom = current.size() == 1 ? rectangle.y1() : Math.max(bottom, rectangle.y1());
      }
      if (!current.isEmpty()) {
        lines.add(buildLine(words, current));
      }
      return lines;
    }

    private static Line buildLine(List<Word> words, List<Integer> wordIndices) {
      StringBuilder text = new StringBuilder();
      List<WordSpan> spans = new ArrayList<>();
      double x0 = Double.MAX_VALUE;
      double x1 = -Double.MAX_VALUE;
      for (int wordIndex : wordIndices) {
        Word word = words.get(wordIndex);
        if (!text.isEmpty()) {
          text.append(' ');
        }
        int start = text.length();
        text.append(word.text());
        spans.add(new WordSpan(wordIndex, start, text.length(), word.rectangle()));
        x0 = Math.min(x0, word.rectangle().x0());
        x1 = Math.max(x1, word.rectangle().x1());
      }
      return new Line(text.toString(), spans, x0, x1);
    }
  }
}
