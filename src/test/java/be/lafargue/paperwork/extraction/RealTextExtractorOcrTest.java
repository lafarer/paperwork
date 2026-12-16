package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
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
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A PDF page with only an image (no text layer) exercises the full PDFBox-then-Tesseract path. */
@Tag("tesseract")
class RealTextExtractorOcrTest {

  @TempDir Path tempDir;

  @BeforeEach
  void requiresTesseract() {
    Assumptions.assumeTrue(TesseractAvailability.isAvailable(), "Tesseract is not installed");
  }

  @Test
  void fallsBackToOcrWhenAPdfPageHasNoTextLayer() throws Exception {
    Path file = tempDir.resolve("scan.pdf");
    writeScannedPdf(file, "FACTURE");

    PaperworkProperties properties = properties(Duration.ofSeconds(30));
    RealTextExtractor extractor = new RealTextExtractor(new TesseractOcr(properties, new TesseractAvailabilityCheck(properties)));
    ExtractedText text = extractor.extract(file, DocumentFormat.PDF);

    assertThat(text.normalizedText()).contains("facture");
  }

  /**
   * Some scanning software bakes in its own (sometimes bad) invisible OCR text layer alongside the
   * page image, a "sandwich PDF". {@link GarbledTextDetector} (architecture.md D10) must treat
   * such a garbled layer as absent and fall back to OCR on the image, instead of returning the
   * garbled layer forever (even across "Ré-analyser").
   */
  @Test
  void fallsBackToOcrWhenTheExistingTextLayerIsGarbled() throws Exception {
    Path file = tempDir.resolve("scan.pdf");
    writeScannedPdfWithGarbledTextLayer(file, "FACTURE");

    PaperworkProperties properties = properties(Duration.ofSeconds(30));
    RealTextExtractor extractor = new RealTextExtractor(new TesseractOcr(properties, new TesseractAvailabilityCheck(properties)));
    ExtractedText text = extractor.extract(file, DocumentFormat.PDF);

    assertThat(text.normalizedText()).contains("facture");
    assertThat(text.normalizedText()).doesNotContain("hrpee3vma1auut9ln");
  }

  private static void writeScannedPdfWithGarbledTextLayer(Path target, String imageText) throws IOException {
    BufferedImage image = new BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = image.createGraphics();
    graphics.setColor(Color.WHITE);
    graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
    graphics.setColor(Color.BLACK);
    graphics.setFont(new Font("SansSerif", Font.BOLD, 48));
    graphics.drawString(imageText, 20, 110);
    graphics.dispose();

    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(new PDRectangle(image.getWidth(), image.getHeight()));
      document.addPage(page);
      PDImageXObject pdImage = LosslessFactory.createFromImage(document, image);
      try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
        contentStream.drawImage(pdImage, 0, 0, image.getWidth(), image.getHeight());
        contentStream.setRenderingMode(RenderingMode.NEITHER);
        contentStream.beginText();
        contentStream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        contentStream.newLineAtOffset(20, 20);
        for (String garbledWord :
            List.of("HR.PEE3VMA1AUUT9LN", "RR.E1/C2RE", "COHEQTUES-AREPALS", "97111", "2C1.80P00.0")) {
          contentStream.showText(garbledWord + " ");
        }
        contentStream.endText();
      }
      document.save(target.toFile());
    }
  }

  private static void writeScannedPdf(Path target, String text) throws IOException {
    BufferedImage image = new BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = image.createGraphics();
    graphics.setColor(Color.WHITE);
    graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
    graphics.setColor(Color.BLACK);
    graphics.setFont(new Font("SansSerif", Font.BOLD, 48));
    graphics.drawString(text, 20, 110);
    graphics.dispose();

    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage(new PDRectangle(image.getWidth(), image.getHeight()));
      document.addPage(page);
      PDImageXObject pdImage = LosslessFactory.createFromImage(document, image);
      try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
        contentStream.drawImage(pdImage, 0, 0, image.getWidth(), image.getHeight());
      }
      document.save(target.toFile());
    }
  }

  private static PaperworkProperties properties(Duration timeout) {
    return new PaperworkProperties(
        "ignored", List.of(), Duration.ofSeconds(5), Duration.ofSeconds(5), "ignored", "ignored", "ignored",
        Duration.ofSeconds(5), 2, timeout, "tesseract", "fra+eng", Duration.ofMinutes(5));
  }
}
