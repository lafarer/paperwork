package be.lafargue.paperwork.archiving;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import be.lafargue.paperwork.config.PaperworkProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileSystemArchiveFilesTest {

  @TempDir Path tempDir;

  private FileSystemArchiveFiles archiveFiles;
  private Path root;

  @BeforeEach
  void setUp() {
    root = tempDir.resolve("archive");
    PaperworkProperties properties =
        new PaperworkProperties(
            tempDir.resolve("inbox").toString(),
            List.of(".*"),
            Duration.ofSeconds(5),
            Duration.ofSeconds(5),
            root.toString(),
            "divers/a-classer",
            tempDir.resolve("data").toString(),
            Duration.ofSeconds(5),
            2,
            Duration.ofSeconds(120),
            "tesseract",
            "fra+nld+eng",
            Duration.ofMinutes(5));
    archiveFiles = new FileSystemArchiveFiles(properties);
  }

  @Test
  void existsIsFalseWhenNothingWasWrittenYet() {
    assertThat(archiveFiles.exists("divers/a-classer/2026-10-15.pdf")).isFalse();
  }

  @Test
  void createFoldersCreatesTheFolderAndExistsSeesWhatIsWrittenIntoIt() throws IOException {
    archiveFiles.createFolders("divers/a-classer");
    assertThat(Files.isDirectory(root.resolve("divers/a-classer"))).isTrue();

    Files.writeString(archiveFiles.resolve("divers/a-classer/2026-10-15.pdf"), "contenu fictif");

    assertThat(archiveFiles.exists("divers/a-classer/2026-10-15.pdf")).isTrue();
  }

  @Test
  void rejectsAPathEscapingTheArchiveRoot() {
    assertThatThrownBy(() -> archiveFiles.resolve("../outside.pdf")).isInstanceOf(IllegalArgumentException.class);
  }
}
