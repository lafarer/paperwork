package be.lafargue.paperwork.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.extraction.ExtractionQueue;
import be.lafargue.paperwork.extraction.FixedTextExtractor;
import be.lafargue.paperwork.storage.InMemoryAnalysisStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InboxScannerTest {

  @TempDir Path tempDir;

  private Path root;
  private MutableClock clock;
  private InboxScanner scanner;

  @BeforeEach
  void setUp() {
    root = tempDir.resolve("inbox");
    PaperworkProperties properties =
        new PaperworkProperties(
            root.toString(),
            List.of(".*", "._*", "@eaDir", "#recycle", "Thumbs.db", "desktop.ini"),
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
    clock = new MutableClock(Instant.parse("2026-01-01T10:00:00Z"));
    ExtractionQueue extractionQueue =
        new ExtractionQueue(
            new FixedTextExtractor(ExtractedText.from(List.of())), new InMemoryAnalysisStore(), properties, clock);
    scanner = new InboxScanner(new FileSystemInboxFiles(properties), properties, clock, extractionQueue);
  }

  @Test
  void aFreshlyDroppedFileIsNotListedUntilItIsStable() throws IOException {
    writeFile("facture.pdf", "contenu");

    scanner.scan();
    assertThat(scanner.entries()).isEmpty();

    clock.advance(Duration.ofSeconds(4));
    scanner.scan();
    assertThat(scanner.entries()).isEmpty();

    clock.advance(Duration.ofSeconds(2));
    scanner.scan();
    assertThat(scanner.entries()).hasSize(1);
    assertThat(scanner.entries().get(0).relativePath()).isEqualTo("facture.pdf");
    assertThat(scanner.entries().get(0).sha256()).isNotBlank();
  }

  @Test
  void aFileModifiedBeforeStabilityResetsTheTimer() throws IOException {
    writeFile("facture.pdf", "contenu");
    scanner.scan();

    clock.advance(Duration.ofSeconds(4));
    scanner.scan();
    assertThat(scanner.entries()).isEmpty();

    writeFile("facture.pdf", "contenu modifie et nettement plus long qu'avant");
    clock.advance(Duration.ofSeconds(4));
    scanner.scan();
    assertThat(scanner.entries()).isEmpty();

    clock.advance(Duration.ofSeconds(6));
    scanner.scan();
    assertThat(scanner.entries()).hasSize(1);
  }

  @Test
  void anUnsupportedFormatAppearsWithItsExtensionOnceStable() throws IOException {
    writeFile("photo.heic", "contenu");
    scanner.scan();
    clock.advance(Duration.ofSeconds(5));
    scanner.scan();

    assertThat(scanner.entries()).hasSize(1);
    InboxEntry entry = scanner.entries().get(0);
    assertThat(entry.supported()).isFalse();
    assertThat(entry.unsupportedExtension()).isEqualTo("heic");
  }

  @Test
  void twoFilesWithIdenticalContentAreFlaggedAsDuplicates() throws IOException {
    writeFile("facture.pdf", "contenu identique");
    writeFile("sousdossier/copie.pdf", "contenu identique");
    scanner.scan();
    clock.advance(Duration.ofSeconds(5));
    scanner.scan();

    assertThat(scanner.entries()).hasSize(2);
    assertThat(scanner.entries()).allMatch(InboxEntry::duplicate);
  }

  @Test
  void anIgnoredPathIsNeverListed() throws IOException {
    writeFile(".DS_Store", "contenu");
    scanner.scan();
    clock.advance(Duration.ofSeconds(5));
    scanner.scan();

    assertThat(scanner.entries()).isEmpty();
  }

  @Test
  void aFileRemovedOutsideTheApplicationDisappearsFromTheList() throws IOException {
    writeFile("facture.pdf", "contenu");
    scanner.scan();
    clock.advance(Duration.ofSeconds(5));
    scanner.scan();
    assertThat(scanner.entries()).hasSize(1);

    Files.delete(root.resolve("facture.pdf"));
    scanner.scan();

    assertThat(scanner.entries()).isEmpty();
  }

  @Test
  void deletingThroughTheScannerRemovesTheFileImmediately() throws IOException {
    writeFile("facture.pdf", "contenu");
    scanner.scan();
    clock.advance(Duration.ofSeconds(5));
    scanner.scan();
    assertThat(scanner.entries()).hasSize(1);

    scanner.delete("facture.pdf");

    assertThat(scanner.entries()).isEmpty();
    assertThat(Files.exists(root.resolve("facture.pdf"))).isFalse();
  }

  @Test
  void forgettingAPathRemovesItFromThePublishedListWithoutTouchingTheDisk() throws IOException {
    writeFile("facture.pdf", "contenu");
    scanner.scan();
    clock.advance(Duration.ofSeconds(5));
    scanner.scan();
    assertThat(scanner.entries()).hasSize(1);

    scanner.forget("facture.pdf");

    assertThat(scanner.entries()).isEmpty();
    assertThat(Files.exists(root.resolve("facture.pdf"))).isTrue();
  }

  private void writeFile(String relativePath, String content) throws IOException {
    Path path = root.resolve(relativePath);
    Files.createDirectories(path.getParent());
    Files.writeString(path, content);
  }

  private static final class MutableClock extends Clock {
    private Instant instant;

    MutableClock(Instant instant) {
      this.instant = instant;
    }

    void advance(Duration duration) {
      instant = instant.plus(duration);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Instant instant() {
      return instant;
    }
  }
}
