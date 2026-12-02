package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.core.definitions.Definitions;
import java.util.concurrent.atomic.AtomicReference;

/** In-memory {@link DefinitionsStore} for tests (architecture.md 5). */
public class InMemoryDefinitionsStore implements DefinitionsStore {

  private final AtomicReference<Definitions> snapshot = new AtomicReference<>(Definitions.empty());

  @Override
  public Definitions current() {
    return snapshot.get();
  }

  @Override
  public void save(Definitions definitions) {
    snapshot.set(definitions);
  }
}
