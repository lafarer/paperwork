package be.lafargue.paperwork.archiving;

import be.lafargue.paperwork.inbox.Sha256;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Moves a document into the archive: an atomic rename on the same filesystem, or a copy verified
 * by size and fingerprint followed by deletion of the original otherwise (architecture.md 6.4).
 */
final class DocumentMover {

  private DocumentMover() {}

  static void move(Path source, Path target) throws IOException {
    try {
      Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
    } catch (AtomicMoveNotSupportedException e) {
      copyVerifyAndDeleteOriginal(source, target);
    }
  }

  private static void copyVerifyAndDeleteOriginal(Path source, Path target) throws IOException {
    long sourceSize = Files.size(source);
    String sourceHash = hashOf(source);
    Files.copy(source, target);
    if (Files.size(target) != sourceSize || !hashOf(target).equals(sourceHash)) {
      Files.deleteIfExists(target);
      throw new IOException("Verification failed after copying " + source + " to " + target);
    }
    Files.delete(source);
  }

  private static String hashOf(Path path) throws IOException {
    try (InputStream input = Files.newInputStream(path)) {
      return Sha256.hex(input);
    }
  }
}
