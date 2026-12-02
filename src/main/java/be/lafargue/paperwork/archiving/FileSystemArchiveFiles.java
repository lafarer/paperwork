package be.lafargue.paperwork.archiving;

import be.lafargue.paperwork.config.PaperworkProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

/** Filesystem adapter for {@link ArchiveFiles}. */
@Component
public class FileSystemArchiveFiles implements ArchiveFiles {

  private final Path root;

  public FileSystemArchiveFiles(PaperworkProperties properties) {
    this.root = Path.of(properties.archive()).toAbsolutePath().normalize();
  }

  @Override
  public boolean exists(String relativePath) {
    return Files.exists(resolve(relativePath));
  }

  @Override
  public void createFolders(String relativeFolder) throws IOException {
    Files.createDirectories(resolve(relativeFolder));
  }

  @Override
  public Path resolve(String relativePath) {
    Path resolved = root.resolve(relativePath).normalize();
    if (!resolved.startsWith(root)) {
      throw new IllegalArgumentException("Path escapes the archive root: " + relativePath);
    }
    return resolved;
  }
}
