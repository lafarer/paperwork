package be.lafargue.paperwork.storage;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory {@link AnalysisStore} for tests (architecture.md 5). */
public class InMemoryAnalysisStore implements AnalysisStore {

  private final Map<String, Analysis> analyses = new ConcurrentHashMap<>();

  @Override
  public Optional<Analysis> find(String sha256) {
    return Optional.ofNullable(analyses.get(sha256));
  }

  @Override
  public List<Analysis> findAll() {
    return List.copyOf(analyses.values());
  }

  @Override
  public void save(Analysis analysis) {
    analyses.put(analysis.sha256(), analysis);
  }

  @Override
  public void delete(String sha256) {
    analyses.remove(sha256);
  }
}
