package be.lafargue.paperwork.storage;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.text.ExtractedText;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnalysisTest {

  private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");

  @Test
  void waitingCarriesNoTextNorError() {
    Analysis analysis = Analysis.waiting("sha", "facture.pdf", NOW);

    assertThat(analysis.version()).isEqualTo(Analysis.CURRENT_VERSION);
    assertThat(analysis.status()).isEqualTo(Analysis.Status.WAITING);
    assertThat(analysis.extractedText()).isNull();
    assertThat(analysis.errorMessage()).isNull();
  }

  @Test
  void extractedCarriesTheText() {
    ExtractedText text = ExtractedText.from(List.of());

    Analysis analysis = Analysis.extracted("sha", "facture.pdf", text, NOW);

    assertThat(analysis.status()).isEqualTo(Analysis.Status.EXTRACTED);
    assertThat(analysis.extractedText()).isEqualTo(text);
    assertThat(analysis.errorMessage()).isNull();
  }

  @Test
  void failedCarriesTheErrorMessage() {
    Analysis analysis = Analysis.failed("sha", "facture.pdf", "tesseract introuvable", NOW);

    assertThat(analysis.status()).isEqualTo(Analysis.Status.ERROR);
    assertThat(analysis.extractedText()).isNull();
    assertThat(analysis.errorMessage()).isEqualTo("tesseract introuvable");
  }
}
