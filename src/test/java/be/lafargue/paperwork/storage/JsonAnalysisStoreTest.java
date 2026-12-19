package be.lafargue.paperwork.storage;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonAnalysisStoreTest {

  @TempDir Path tempDir;

  private JsonAnalysisStore store;
  private Path analysesFolder;

  @BeforeEach
  void setUp() throws IOException {
    PaperworkProperties properties =
        new PaperworkProperties(
            tempDir.resolve("inbox").toString(),
            List.of(".*"),
            Duration.ofSeconds(5),
            Duration.ofSeconds(5),
            tempDir.resolve("archive").toString(),
            "divers/a-classer",
            tempDir.resolve("data").toString(),
            Duration.ofSeconds(5),
            2,
            Duration.ofSeconds(120),
            "tesseract",
            "fra+nld+eng",
            Duration.ofMinutes(5));
    store = new JsonAnalysisStore(properties);
    store.ensureRootExists();
    analysesFolder = tempDir.resolve("data").resolve("analyses");
  }

  @Test
  void aSavedAnalysisCanBeFoundAgainWithTheSameContent() {
    ExtractedText text =
        ExtractedText.from(List.of(new Page(1, List.of(new Word("Facture", new Rectangle(0, 0, 0.1, 0.1))))));
    Analysis analysis = Analysis.extracted("sha256abc", "facture.pdf", text, Instant.parse("2026-01-01T10:00:00Z"));

    store.save(analysis);

    assertThat(store.find("sha256abc")).contains(analysis);
  }

  @Test
  void findOfAnUnknownFingerprintIsEmpty() {
    assertThat(store.find("unknown")).isEmpty();
  }

  @Test
  void savingAgainOverwritesTheExistingAnalysisAndLeavesNoTemporaryFile() throws IOException {
    store.save(Analysis.waiting("sha256abc", "facture.pdf", Instant.parse("2026-01-01T10:00:00Z")));
    store.save(Analysis.failed("sha256abc", "facture.pdf", "boom", Instant.parse("2026-01-01T10:01:00Z")));

    Analysis found = store.find("sha256abc").orElseThrow();
    assertThat(found.status()).isEqualTo(Analysis.Status.ERROR);
    assertThat(found.errorMessage()).isEqualTo("boom");

    try (Stream<Path> files = Files.list(analysesFolder)) {
      assertThat(files.map(Path::toString)).noneMatch(name -> name.endsWith(".tmp"));
    }
  }

  @Test
  void findAllReturnsEveryAnalysis() {
    store.save(Analysis.waiting("sha1", "a.pdf", Instant.parse("2026-01-01T10:00:00Z")));
    store.save(Analysis.waiting("sha2", "b.pdf", Instant.parse("2026-01-01T10:00:00Z")));

    assertThat(store.findAll()).hasSize(2);
  }

  @Test
  void findByStatusFiltersByStatus() {
    store.save(Analysis.waiting("sha1", "a.pdf", Instant.parse("2026-01-01T10:00:00Z")));
    store.save(Analysis.failed("sha2", "b.pdf", "boom", Instant.parse("2026-01-01T10:00:00Z")));

    assertThat(store.findByStatus(Analysis.Status.WAITING)).extracting(Analysis::sha256).containsExactly("sha1");
    assertThat(store.findByStatus(Analysis.Status.ERROR)).extracting(Analysis::sha256).containsExactly("sha2");
  }

  @Test
  void retainOnlyDeletesAnalysesNotInTheGivenSet() {
    store.save(Analysis.waiting("sha1", "a.pdf", Instant.parse("2026-01-01T10:00:00Z")));
    store.save(Analysis.waiting("sha2", "b.pdf", Instant.parse("2026-01-01T10:00:00Z")));

    store.retainOnly(Set.of("sha1"));

    assertThat(store.find("sha1")).isPresent();
    assertThat(store.find("sha2")).isEmpty();
  }

  @Test
  void deleteOfAnUnknownFingerprintDoesNotFail() {
    store.delete("unknown");
  }

  /**
   * A real file written before {@code UserChoices.manualRuleId}/{@code ruleExplicitlyCleared}
   * existed has neither key at all - not even {@code null} - in its {@code userChoices} object.
   * Jackson's own default for a missing primitive ({@code ruleExplicitlyCleared}) is to fail the
   * whole read unless {@code FAIL_ON_NULL_FOR_PRIMITIVES} is disabled (JsonAnalysisStore); this
   * reproduces the exact shape that broke the inbox scan for every document with a saved choice.
   */
  @Test
  void anAnalysisSavedBeforeRuleExplicitlyClearedExistedStillReadsWithItDefaultingToFalse() throws IOException {
    Files.writeString(
        analysesFolder.resolve("sha256abc.json"),
        """
        {
          "version": 1,
          "sha256": "sha256abc",
          "relativePath": "facture.pdf",
          "status": "WAITING",
          "userChoices": {
            "typeId": "facture",
            "ruleId": "eau-swde",
            "tagChoices": {}
          },
          "updatedAt": "2026-01-01T10:00:00Z"
        }
        """);

    Analysis found = store.find("sha256abc").orElseThrow();

    assertThat(found.userChoices().ruleId()).isEqualTo("eau-swde");
    assertThat(found.userChoices().manualRuleId()).isNull();
    assertThat(found.userChoices().ruleExplicitlyCleared()).isFalse();
  }
}
