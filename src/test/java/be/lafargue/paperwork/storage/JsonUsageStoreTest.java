package be.lafargue.paperwork.storage;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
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

class JsonUsageStoreTest {

  @TempDir Path tempDir;

  private JsonUsageStore store;
  private PaperworkProperties properties;

  @BeforeEach
  void setUp() throws IOException {
    properties =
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
    store = new JsonUsageStore(properties);
    store.start();
  }

  @Test
  void recordCreationSetsTheCreationDateWithNoUsageYet() {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));

    Usage usage = store.find("facture").orElseThrow();
    assertThat(usage.createdAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
    assertThat(usage.lastUsedAt()).isNull();
    assertThat(usage.neverUsed()).isTrue();
  }

  @Test
  void recordCreationDoesNotOverwriteAnExistingEntry() {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));

    store.recordCreation("facture", Instant.parse("2026-06-01T10:00:00Z"));

    assertThat(store.find("facture").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
  }

  @Test
  void recordUsageIncrementsTheCountAndUpdatesTheLastUsedDate() {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));

    store.recordUsage(Set.of("facture"), Instant.parse("2026-10-15T08:00:00Z"));
    store.recordUsage(Set.of("facture"), Instant.parse("2026-11-01T08:00:00Z"));

    Usage usage = store.find("facture").orElseThrow();
    assertThat(usage.createdAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
    assertThat(usage.lastUsedAt()).isEqualTo(Instant.parse("2026-11-01T08:00:00Z"));
    assertThat(usage.useCount()).isEqualTo(2);
  }

  @Test
  void recordUsageOfAnIdWithNoEntryFallsBackToTheUsageDateAsCreation() {
    store.recordUsage(Set.of("eau-swde"), Instant.parse("2026-10-15T08:00:00Z"));

    Usage usage = store.find("eau-swde").orElseThrow();
    assertThat(usage.createdAt()).isEqualTo(Instant.parse("2026-10-15T08:00:00Z"));
    assertThat(usage.useCount()).isEqualTo(1);
  }

  @Test
  void deleteRemovesTheEntry() {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));

    store.delete("facture");

    assertThat(store.find("facture")).isEmpty();
  }

  @Test
  void resetClearsLastUsedAndCountButKeepsCreatedAt() {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));
    store.recordUsage(Set.of("facture"), Instant.parse("2026-10-15T08:00:00Z"));

    store.reset(Set.of("facture"));

    Usage usage = store.find("facture").orElseThrow();
    assertThat(usage.createdAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
    assertThat(usage.lastUsedAt()).isNull();
    assertThat(usage.useCount()).isZero();
  }

  @Test
  void resetIgnoresAnUnknownId() {
    store.reset(Set.of("no-such-id"));

    assertThat(store.find("no-such-id")).isEmpty();
  }

  @Test
  void resetAllClearsLastUsedAndCountOfEveryEntry() {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));
    store.recordUsage(Set.of("facture"), Instant.parse("2026-10-15T08:00:00Z"));
    store.recordCreation("eau-swde", Instant.parse("2026-02-01T10:00:00Z"));
    store.recordUsage(Set.of("eau-swde"), Instant.parse("2026-09-01T08:00:00Z"));

    store.resetAll();

    assertThat(store.findAll())
        .allSatisfy(
            usage -> {
              assertThat(usage.lastUsedAt()).isNull();
              assertThat(usage.useCount()).isZero();
            });
    assertThat(store.find("facture").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
    assertThat(store.find("eau-swde").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-02-01T10:00:00Z"));
  }

  @Test
  void findAllReturnsEveryEntry() {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));
    store.recordCreation("eau-swde", Instant.parse("2026-02-01T10:00:00Z"));

    assertThat(store.findAll()).hasSize(2);
  }

  @Test
  void survivesACleanRestartByReadingBackTheSameFile() throws IOException {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));
    store.recordUsage(Set.of("facture"), Instant.parse("2026-10-15T08:00:00Z"));

    JsonUsageStore restarted = new JsonUsageStore(properties);
    restarted.start();

    Usage usage = restarted.find("facture").orElseThrow();
    assertThat(usage.createdAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
    assertThat(usage.lastUsedAt()).isEqualTo(Instant.parse("2026-10-15T08:00:00Z"));
    assertThat(usage.useCount()).isEqualTo(1);
  }

  @Test
  void writesLeaveNoTemporaryFileBehind() throws IOException {
    store.recordCreation("facture", Instant.parse("2026-01-01T10:00:00Z"));
    store.recordUsage(Set.of("facture"), Instant.parse("2026-10-15T08:00:00Z"));

    try (Stream<Path> files = Files.list(tempDir.resolve("data"))) {
      assertThat(files.map(Path::toString)).noneMatch(name -> name.endsWith(".tmp"));
    }
  }
}
