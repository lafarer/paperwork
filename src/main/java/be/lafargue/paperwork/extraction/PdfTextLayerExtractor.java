package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

/**
 * Reads the words and positions of a single PDF page from its text layer. PDFBox's {@link
 * TextPosition} coordinates are already top-left/downward (verified against a generated PDF, not
 * the raw bottom-up PDF content stream space), so no axis flip is needed before normalizing by
 * the page's width/height. Returns an empty list when the page carries no extractable text (a
 * scanned page), so the caller knows to fall back to OCR.
 */
final class PdfTextLayerExtractor extends PDFTextStripper {

  private final List<Word> words = new ArrayList<>();
  private float pageWidth;
  private float pageHeight;

  private PdfTextLayerExtractor() throws IOException {
    setSortByPosition(true);
  }

  static List<Word> wordsOfPage(PDDocument document, int pageIndex) throws IOException {
    PdfTextLayerExtractor extractor = new PdfTextLayerExtractor();
    extractor.setStartPage(pageIndex + 1);
    extractor.setEndPage(pageIndex + 1);
    extractor.getText(document);
    return List.copyOf(extractor.words);
  }

  @Override
  protected void writeString(String text, List<TextPosition> textPositions) {
    if (!textPositions.isEmpty()) {
      pageWidth = textPositions.get(0).getPageWidth();
      pageHeight = textPositions.get(0).getPageHeight();
    }

    int wordStart = 0;
    for (int i = 0; i <= textPositions.size(); i++) {
      boolean atEnd = i == textPositions.size();
      boolean isSeparator = !atEnd && isBlank(textPositions.get(i));
      if (atEnd || isSeparator) {
        if (i > wordStart) {
          words.add(wordOf(textPositions.subList(wordStart, i)));
        }
        wordStart = i + 1;
      }
    }
  }

  private static boolean isBlank(TextPosition position) {
    String unicode = position.getUnicode();
    return unicode == null || unicode.isBlank();
  }

  private Word wordOf(List<TextPosition> characters) {
    String text = characters.stream().map(TextPosition::getUnicode).collect(Collectors.joining());
    float minX = Float.MAX_VALUE;
    float maxX = -Float.MAX_VALUE;
    float minY = Float.MAX_VALUE;
    float maxY = -Float.MAX_VALUE;
    for (TextPosition position : characters) {
      float x0 = position.getXDirAdj();
      float x1 = x0 + position.getWidthDirAdj();
      float y1 = position.getYDirAdj();
      float y0 = y1 - position.getHeightDir();
      minX = Math.min(minX, x0);
      maxX = Math.max(maxX, x1);
      minY = Math.min(minY, y0);
      maxY = Math.max(maxY, y1);
    }
    Rectangle rectangle =
        new Rectangle(
            clamp01(minX / pageWidth), clamp01(minY / pageHeight), clamp01(maxX / pageWidth), clamp01(maxY / pageHeight));
    return new Word(text, rectangle);
  }

  private static double clamp01(double value) {
    return Math.max(0, Math.min(1, value));
  }
}
