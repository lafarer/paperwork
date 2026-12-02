package be.lafargue.paperwork.archiving;

import java.io.IOException;
import java.nio.file.Path;

/** Port: testing existence and writing into the archive folder (architecture.md 5). */
public interface ArchiveFiles {

  boolean exists(String relativePath);

  void createFolders(String relativeFolder) throws IOException;

  Path resolve(String relativePath);
}
