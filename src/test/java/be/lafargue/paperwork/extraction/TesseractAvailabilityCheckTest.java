package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

class TesseractAvailabilityCheckTest {

  @Test
  void everyRequiredLanguageIsInstalled() {
    String output = "List of available languages (3):\neng\nfra\nnld\n";

    assertThat(TesseractAvailabilityCheck.missingLanguages(output, List.of("fra", "nld"))).isEmpty();
  }

  @Test
  void aRequiredLanguageIsNotInstalled() {
    String output = "List of available languages (2):\neng\nfra\n";

    assertThat(TesseractAvailabilityCheck.missingLanguages(output, List.of("fra", "nld"))).containsExactly("nld");
  }

  @Test
  void noLanguageIsInstalled() {
    String output = "List of available languages (0):\n";

    assertThat(TesseractAvailabilityCheck.missingLanguages(output, List.of("fra", "nld"))).containsExactly("fra", "nld");
  }

  @Test
  void recheckNowUpdatesTheStatusWithoutWaitingForThePeriodicCheck() {
    PaperworkProperties properties =
        new PaperworkProperties(
            "ignored", List.of(), Duration.ofSeconds(5), Duration.ofSeconds(5), "ignored", "ignored", "ignored",
            Duration.ofSeconds(5), 2, Duration.ofSeconds(5), "/no/such/tesseract-binary", "eng", Duration.ofMinutes(5));
    TesseractAvailabilityCheck check = new TesseractAvailabilityCheck(properties);

    check.recheckNow();

    assertThat(check.current().ok()).isFalse();
    assertThat(check.current().binaryAvailable()).isFalse();
  }

  @Tag("tesseract")
  @Test
  void reportsOkWhenTesseractAndItsLanguagesAreInstalled() {
    Assumptions.assumeTrue(TesseractAvailability.isAvailable(), "Tesseract is not installed");
    PaperworkProperties properties =
        new PaperworkProperties(
            "ignored", List.of(), Duration.ofSeconds(5), Duration.ofSeconds(5), "ignored", "ignored", "ignored",
            Duration.ofSeconds(5), 2, Duration.ofSeconds(5), "tesseract", "eng", Duration.ofMinutes(5));
    TesseractAvailabilityCheck check = new TesseractAvailabilityCheck(properties);
    try {
      check.start();
      assertThat(check.current().ok()).isTrue();
    } finally {
      check.stop();
    }
  }
}
