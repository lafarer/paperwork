package be.lafargue.paperwork.archiving;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code copyVerifyAndDeleteOriginal} (architecture.md 6.4's fallback for different filesystems)
 * is exercised directly: forcing {@link java.nio.file.AtomicMoveNotSupportedException} from two
 * directories of the same {@code @TempDir} is not possible, since {@code Files.move} takes the
 * atomic path whenever source and target share a filesystem.
 */
class DocumentMoverTest {

  @TempDir Path tempDir;

  @Test
  void movesAFileAtomicallyWhenSourceAndTargetShareAFilesystem() throws IOException {
    Path source = tempDir.resolve("facture.pdf");
    Path target = tempDir.resolve("archive/2026-10-15.pdf");
    Files.createDirectories(target.getParent());
    Files.writeString(source, "contenu fictif");

    DocumentMover.move(source, target);

    assertThat(Files.exists(source)).isFalse();
    assertThat(Files.readString(target)).isEqualTo("contenu fictif");
  }

  @Test
  void copyVerifyAndDeleteOriginalMovesTheFileAfterVerifyingItsFingerprint() throws Exception {
    Path source = tempDir.resolve("facture.pdf");
    Path target = tempDir.resolve("archive/2026-10-15.pdf");
    Files.createDirectories(target.getParent());
    Files.writeString(source, "contenu fictif");

    invokeCopyVerifyAndDeleteOriginal(source, target);

    assertThat(Files.exists(source)).isFalse();
    assertThat(Files.readString(target)).isEqualTo("contenu fictif");
  }

  @Test
  void copyVerifyAndDeleteOriginalLeavesTheOriginalInPlaceWhenTheCopyFails() throws Exception {
    Path source = tempDir.resolve("facture.pdf");
    Path target = tempDir.resolve("archive/2026-10-15.pdf");
    Files.createDirectories(target.getParent());
    Files.writeString(source, "contenu fictif");
    Files.writeString(target, "deja present, la copie doit echouer");

    assertThatThrownBy(() -> invokeCopyVerifyAndDeleteOriginal(source, target)).isInstanceOf(IOException.class);

    assertThat(Files.exists(source)).isTrue();
  }

  private static void invokeCopyVerifyAndDeleteOriginal(Path source, Path target) throws Exception {
    var method = DocumentMover.class.getDeclaredMethod("copyVerifyAndDeleteOriginal", Path.class, Path.class);
    method.setAccessible(true);
    try {
      method.invoke(null, source, target);
    } catch (java.lang.reflect.InvocationTargetException e) {
      if (e.getCause() instanceof IOException ioException) {
        throw ioException;
      }
      throw e;
    }
  }
}
