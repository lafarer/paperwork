package be.lafargue.paperwork.inbox;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Port: listing, reading and removing files in the inbox folder. */
public interface InboxFiles {

  List<InboxFileRef> list();

  InputStream read(String relativePath) throws IOException;

  void delete(String relativePath) throws IOException;

  void ensureRootExists() throws IOException;
}
