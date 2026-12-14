package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import be.lafargue.paperwork.config.PaperworkProperties;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Never needs a real Tesseract install (unlike {@link TesseractOcrTest}): it only checks that a
 * failing {@code recognize} call feeds back into {@link TesseractAvailabilityCheck}, using a
 * binary that is guaranteed not to exist.
 */
class TesseractOcrAvailabilityTest {

  @TempDir Path tempDir;

  @Test
  void aFailingRecognizeCallTriggersAnImmediateAvailabilityRecheck() {
    PaperworkProperties properties =
        new PaperworkProperties(
            "ignored", List.of(), Duration.ofSeconds(5), Duration.ofSeconds(5), "ignored", "ignored", "ignored",
            Duration.ofSeconds(5), 2, Duration.ofSeconds(5), "/no/such/tesseract-binary", "fra", Duration.ofMinutes(5));
    TesseractAvailabilityCheck availabilityCheck = new TesseractAvailabilityCheck(properties);
    TesseractOcr ocr = new TesseractOcr(properties, availabilityCheck);
    Path image = tempDir.resolve("facture.png");

    assertThat(availabilityCheck.current().ok()).isTrue();
    assertThatThrownBy(() -> ocr.recognize(image, 600, 200)).isInstanceOf(TextExtractionException.class);

    assertThat(availabilityCheck.current().ok()).isFalse();
    assertThat(availabilityCheck.current().binaryAvailable()).isFalse();
  }
}
