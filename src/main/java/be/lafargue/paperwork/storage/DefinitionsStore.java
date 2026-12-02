package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.core.definitions.Definitions;
import java.io.IOException;

/** Port: the current snapshot of every definition, and writing a new one (architecture.md 5, 6.5). */
public interface DefinitionsStore {

  Definitions current();

  void save(Definitions definitions) throws IOException;

  /** The last error seen while reloading a hand-edited file, if the current snapshot is an earlier valid one. */
  default String lastReloadError() {
    return null;
  }
}
