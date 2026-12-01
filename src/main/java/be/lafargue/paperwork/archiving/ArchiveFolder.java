package be.lafargue.paperwork.archiving;

import be.lafargue.paperwork.config.PaperworkProperties;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

/** Creates the archive root folder at startup if it does not exist yet (architecture.md 7). */
@Component
public class ArchiveFolder {

  private final PaperworkProperties properties;

  public ArchiveFolder(PaperworkProperties properties) {
    this.properties = properties;
  }

  @PostConstruct
  void ensureRootExists() {
    try {
      Files.createDirectories(Path.of(properties.archive()));
    } catch (IOException e) {
      throw new IllegalStateException(
          "The archive folder (" + properties.archive() + ") could not be created, check permissions", e);
    }
  }
}
