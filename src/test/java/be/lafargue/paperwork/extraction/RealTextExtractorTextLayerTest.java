package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A PDF with a real text layer never reaches Tesseract: {@code tesseractCommand} points at a
 * binary that does not exist, so the test fails loudly if the OCR fallback were ever triggered.
 */
class RealTextExtractorTextLayerTest {

  @TempDir Path tempDir;

  private final RealTextExtractor extractor =
      new RealTextExtractor(
          new TesseractOcr(
              new PaperworkProperties(
                  "ignored",
                  List.of(),
                  Duration.ofSeconds(5),
                  Duration.ofSeconds(5),
                  "ignored",
                  "ignored",
                  "ignored",
                  Duration.ofSeconds(5),
                  2,
                  Duration.ofSeconds(5),
                  "/no/such/tesseract-binary",
                  "fra",
                  Duration.ofMinutes(5))));

  @Test
  void extractsTextFromThePdfTextLayerWithoutCallingTesseract() throws Exception {
    Path file = tempDir.resolve("facture.pdf");
    writePdfWithText(file, "Facture SWDE");

    ExtractedText text = extractor.extract(file, DocumentFormat.PDF);

    assertThat(text.normalizedText()).isEqualTo("facture swde");
    assertThat(text.pages()).hasSize(1);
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
