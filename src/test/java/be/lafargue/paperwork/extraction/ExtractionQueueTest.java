package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.InMemoryAnalysisStore;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ExtractionQueueTest {

  private static final Path FILE = Path.of("facture.pdf");
  private static final ExtractedText TEXT = ExtractedText.from(List.of());

  private InMemoryAnalysisStore analysisStore;
  private ExtractionQueue queue;

  @BeforeEach
  void setUp() {
    analysisStore = new InMemoryAnalysisStore();
  }

  @AfterEach
  void tearDown() {
    if (queue != null) {
      queue.stop();
    }
  }

  @Test
  void aNewDocumentIsExtracted() {
    start(new FixedTextExtractor(TEXT));

    queue.enqueueIfNew("sha1", "facture.pdf", FILE, DocumentFormat.PDF);

    await().untilAsserted(() -> assertThat(status("sha1")).isEqualTo(Analysis.Status.EXTRACTED));
  }

  @Test
  void aDocumentWithAFinishedAnalysisIsNotReEnqueued() {
    analysisStore.save(Analysis.extracted("sha1", "facture.pdf", TEXT, Instant.parse("2026-01-01T10:00:00Z")));
    CountDownLatch neverCalled = new CountDownLatch(1);
    start(
        (file, format) -> {
          neverCalled.countDown();
          return TEXT;
        });

    queue.enqueueIfNew("sha1", "facture.pdf", FILE, DocumentFormat.PDF);

    assertThat(neverCalled.getCount()).isEqualTo(1);
  }

  @Test
  void aFailedExtractionIsRecordedAsAnError() {
    start(FixedTextExtractor.failingWith(new TextExtractionException("boom")));

    queue.enqueueIfNew("sha1", "facture.pdf", FILE, DocumentFormat.PDF);

    await()
        .untilAsserted(
            () -> {
              Analysis analysis = analysisStore.find("sha1").orElseThrow();
              assertThat(analysis.status()).isEqualTo(Analysis.Status.ERROR);
              assertThat(analysis.errorMessage()).isEqualTo("boom");
            });
  }

  @Test
  void reanalyzeOverwritesAFinishedAnalysis() {
    analysisStore.save(Analysis.failed("sha1", "facture.pdf", "boom", Instant.parse("2026-01-01T10:00:00Z")));
    start(new FixedTextExtractor(TEXT));

    queue.reanalyze("sha1", "facture.pdf", FILE, DocumentFormat.PDF);

    await().untilAsserted(() -> assertThat(status("sha1")).isEqualTo(Analysis.Status.EXTRACTED));
  }

  @Test
  void pruningRemovesAnalysesNotInTheGivenSet() {
    analysisStore.save(Analysis.waiting("sha1", "a.pdf", Instant.parse("2026-01-01T10:00:00Z")));
    analysisStore.save(Analysis.waiting("sha2", "b.pdf", Instant.parse("2026-01-01T10:00:00Z")));
    start(new FixedTextExtractor(TEXT));

    queue.pruneAnalysesExcept(Set.of("sha1"));

    assertThat(analysisStore.find("sha1")).isPresent();
    assertThat(analysisStore.find("sha2")).isEmpty();
  }

  private Analysis.Status status(String sha256) {
    return analysisStore.find(sha256).orElseThrow().status();
  }

  private void start(TextExtractor textExtractor) {
    PaperworkProperties properties =
        new PaperworkProperties(
            "ignored", List.of(), Duration.ofSeconds(5), Duration.ofSeconds(5), "ignored", "ignored", "ignored",
            Duration.ofSeconds(5), 1, Duration.ofSeconds(5), "ignored", "ignored", Duration.ofMinutes(5));
    queue = new ExtractionQueue(textExtractor, analysisStore, properties, fixedClock());
    queue.start();
  }

  private static Clock fixedClock() {
    return Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
  }
}
