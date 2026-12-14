package be.lafargue.paperwork.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import be.lafargue.paperwork.config.PaperworkProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileSystemInboxFilesTest {

  @TempDir Path tempDir;

  private FileSystemInboxFiles inboxFiles;
  private Path root;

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
    inboxFiles = new FileSystemInboxFiles(properties);
  }

  @Test
  void ensureRootExistsCreatesTheFolder() throws IOException {
    inboxFiles.ensureRootExists();

    assertThat(Files.isDirectory(root)).isTrue();
  }

  @Test
  void listIsEmptyWhenTheFolderDoesNotExistYet() {
    assertThat(inboxFiles.list()).isEmpty();
  }

  @Test
  void listsFilesRecursivelyAndIgnoresTechnicalPaths() throws IOException {
    Files.createDirectories(root.resolve("sousdossier"));
    Files.createDirectories(root.resolve("@eaDir"));
    Files.writeString(root.resolve("facture.pdf"), "contenu");
    Files.writeString(root.resolve("sousdossier/photo.jpg"), "contenu");
    Files.writeString(root.resolve(".DS_Store"), "contenu");
    Files.writeString(root.resolve("@eaDir/cache"), "contenu");

    List<String> paths = inboxFiles.list().stream().map(InboxFileRef::relativePath).sorted().toList();

    assertThat(paths).containsExactly("facture.pdf", "sousdossier/photo.jpg");
  }

  @Test
  void readsAndDeletesAFile() throws IOException {
    Files.createDirectories(root);
    Files.writeString(root.resolve("facture.pdf"), "contenu fictif");

    try (var input = inboxFiles.read("facture.pdf")) {
      assertThat(new String(input.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("contenu fictif");
    }

    inboxFiles.delete("facture.pdf");

    assertThat(Files.exists(root.resolve("facture.pdf"))).isFalse();
  }

  @Test
  void rejectsAPathEscapingTheInboxRoot() {
    assertThatThrownBy(() -> inboxFiles.read("../outside.pdf")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> inboxFiles.read("../../etc/passwd")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> inboxFiles.read("")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void deleteEmptyParentsRemovesEmptyFoldersUpToTheRoot() throws IOException {
    Files.createDirectories(root.resolve("a/b"));
    Files.writeString(root.resolve("a/b/facture.pdf"), "contenu");
    Files.delete(root.resolve("a/b/facture.pdf"));

    inboxFiles.deleteEmptyParents("a/b/facture.pdf");

    assertThat(Files.exists(root.resolve("a"))).isFalse();
    assertThat(Files.isDirectory(root)).isTrue();
  }

  @Test
  void deleteEmptyParentsStopsAtTheFirstNonEmptyFolder() throws IOException {
    Files.createDirectories(root.resolve("a/b"));
    Files.writeString(root.resolve("a/autre.pdf"), "contenu");
    Files.writeString(root.resolve("a/b/facture.pdf"), "contenu");
    Files.delete(root.resolve("a/b/facture.pdf"));

    inboxFiles.deleteEmptyParents("a/b/facture.pdf");

    assertThat(Files.exists(root.resolve("a/b"))).isFalse();
    assertThat(Files.exists(root.resolve("a/autre.pdf"))).isTrue();
  }

  @Test
  void deleteEmptyParentsDoesNothingForATopLevelFile() throws IOException {
    Files.createDirectories(root);
    Files.writeString(root.resolve("facture.pdf"), "contenu");
    Files.delete(root.resolve("facture.pdf"));

    inboxFiles.deleteEmptyParents("facture.pdf");

    assertThat(Files.isDirectory(root)).isTrue();
  }
}
