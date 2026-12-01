package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Parses the TSV produced by {@code tesseract <image> stdout -l <languages> tsv}
 * (architecture.md 6.2): one row per level (page, block, paragraph, line, word, symbol), only
 * level 5 (word) rows kept. Columns are located by name, not position, so an unexpected column
 * order or a Tesseract version with extra columns does not silently misalign the data.
 */
final class TesseractTsvParser {

  private static final String WORD_LEVEL = "5";

  private TesseractTsvParser() {}

  static List<Word> parse(String tsv, int imageWidth, int imageHeight) {
    List<String> lines = tsv.lines().toList();
    if (lines.isEmpty()) {
      return List.of();
    }
    List<String> header = Arrays.asList(lines.get(0).split("\t", -1));
    int levelIndex = header.indexOf("level");
    int leftIndex = header.indexOf("left");
    int topIndex = header.indexOf("top");
    int widthIndex = header.indexOf("width");
    int heightIndex = header.indexOf("height");
    int textIndex = header.indexOf("text");
    if (levelIndex < 0 || leftIndex < 0 || topIndex < 0 || widthIndex < 0 || heightIndex < 0 || textIndex < 0) {
      return List.of();
    }

    List<Word> words = new ArrayList<>();
    for (String line : lines.subList(1, lines.size())) {
      String[] columns = line.split("\t", -1);
      if (columns.length <= textIndex || !WORD_LEVEL.equals(columns[levelIndex])) {
        continue;
      }
      String text = columns[textIndex];
      if (text.isBlank()) {
        continue;
      }
      double left = Double.parseDouble(columns[leftIndex]);
      double top = Double.parseDouble(columns[topIndex]);
      double width = Double.parseDouble(columns[widthIndex]);
      double height = Double.parseDouble(columns[heightIndex]);
      Rectangle rectangle =
          new Rectangle(
              clamp01(left / imageWidth),
              clamp01(top / imageHeight),
              clamp01((left + width) / imageWidth),
              clamp01((top + height) / imageHeight));
      words.add(new Word(text, rectangle));
    }
    return words;
  }

  private static double clamp01(double value) {
    return Math.max(0, Math.min(1, value));
  }
}
