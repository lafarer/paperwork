package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.text.Word;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("tesseract")
class TesseractOcrTest {

  @TempDir Path tempDir;

  @BeforeEach
  void requiresTesseract() {
    Assumptions.assumeTrue(TesseractAvailability.isAvailable(), "Tesseract is not installed");
  }

  @Test
  void recognizesTextFromAGeneratedImage() throws Exception {
    Path image = tempDir.resolve("facture.png");
    writeImageWithText(image, "FACTURE");

    PaperworkProperties properties = properties(Duration.ofSeconds(30));
    TesseractOcr ocr = new TesseractOcr(properties, new TesseractAvailabilityCheck(properties));
    List<Word> words = ocr.recognize(image, 600, 200);

    assertThat(words).extracting(Word::text).anyMatch(text -> text.equalsIgnoreCase("FACTURE"));
    assertThat(words).allSatisfy(word -> assertThat(word.rectangle().x0()).isBetween(0.0, 1.0));
  }

  @Test
  void aTooShortTimeoutFailsTheExtraction() throws Exception {
    Path image = tempDir.resolve("facture.png");
    writeImageWithText(image, "FACTURE");

    PaperworkProperties properties = properties(Duration.ofMillis(1));
    TesseractOcr ocr = new TesseractOcr(properties, new TesseractAvailabilityCheck(properties));

    assertThatThrownBy(() -> ocr.recognize(image, 600, 200)).isInstanceOf(TextExtractionException.class);
  }

  private static void writeImageWithText(Path target, String text) throws IOException {
    BufferedImage image = new BufferedImage(600, 200, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = image.createGraphics();
    graphics.setColor(Color.WHITE);
    graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
    graphics.setColor(Color.BLACK);
    graphics.setFont(new Font("SansSerif", Font.BOLD, 48));
    graphics.drawString(text, 20, 110);
    graphics.dispose();
    ImageIO.write(image, "png", target.toFile());
  }

  private static PaperworkProperties properties(Duration timeout) {
    return new PaperworkProperties(
        "ignored", List.of(), Duration.ofSeconds(5), Duration.ofSeconds(5), "ignored", "ignored", "ignored",
        Duration.ofSeconds(5), 2, timeout, "tesseract", "fra+eng", Duration.ofMinutes(5));
  }
}
