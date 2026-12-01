package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.text.Word;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PdfTextLayerExtractorTest {

  @TempDir Path tempDir;

  @Test
  void splitsAWrittenLineIntoItsWordsWithPositions() throws IOException {
    Path file = tempDir.resolve("facture.pdf");
    writePdfWithText(file, "Facture SWDE");

    try (PDDocument document = Loader.loadPDF(file.toFile())) {
      List<Word> words = PdfTextLayerExtractor.wordsOfPage(document, 0);

      assertThat(words).extracting(Word::text).containsExactly("Facture", "SWDE");
      assertThat(words.get(1).rectangle().x0()).isGreaterThan(words.get(0).rectangle().x1());
      for (Word word : words) {
        assertThat(word.rectangle().x0()).isBetween(0.0, 1.0);
        assertThat(word.rectangle().y0()).isBetween(0.0, 1.0);
      }
    }
  }

  @Test
  void aPageWithNoTextYieldsNoWords() throws IOException {
    Path file = tempDir.resolve("blank.pdf");
    try (PDDocument document = new PDDocument()) {
      document.addPage(new PDPage(new PDRectangle(600, 800)));
      document.save(file.toFile());
    }

    try (PDDocument document = Loader.loadPDF(file.toFile())) {
      assertThat(PdfTextLayerExtractor.wordsOfPage(document, 0)).isEmpty();
    }
  }

  private static void writePdfWithText(Path target, String text) throws IOException {
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(new PDRectangle(600, 800));
      document.addPage(page);
      try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
        contentStream.beginText();
        contentStream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        contentStream.newLineAtOffset(50, 750);
        contentStream.showText(text);
        contentStream.endText();
      }
      document.save(target.toFile());
    }
  }
}
