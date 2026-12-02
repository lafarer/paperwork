package be.lafargue.paperwork.inbox;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;

/** Port: listing, reading and removing files in the inbox folder. */
public interface InboxFiles {

  List<InboxFileRef> list();

  InputStream read(String relativePath) throws IOException;

  void delete(String relativePath) throws IOException;

  void ensureRootExists() throws IOException;

  /** The absolute path of a document, for adapters (extraction) that need to open it directly. */
  Path resolve(String relativePath);

  /**
   * Deletes the subfolder a (now moved or removed) document used to live in, and its parents in
   * turn, as long as each is empty and not the inbox root itself (architecture.md 6.4).
   */
  void deleteEmptyParents(String relativePath) throws IOException;
}
