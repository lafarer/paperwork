package be.lafargue.paperwork.storage;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory {@link UsageStore} for tests (architecture.md 5). */
public class InMemoryUsageStore implements UsageStore {

  private final Map<String, Usage> usages = new ConcurrentHashMap<>();

  @Override
  public Optional<Usage> find(String definitionId) {
    return Optional.ofNullable(usages.get(definitionId));
  }

  @Override
  public List<Usage> findAll() {
    return List.copyOf(usages.values());
  }

  @Override
  public void recordCreation(String definitionId, Instant createdAt) {
    usages.computeIfAbsent(definitionId, id -> Usage.createdAt(id, createdAt));
  }

  @Override
  public void recordUsage(Set<String> definitionIds, Instant usedAt) {
    for (String id : definitionIds) {
      usages.merge(id, new Usage(id, usedAt, usedAt, 1), (current, fallback) -> current.used(usedAt));
    }
  }

  @Override
  public void delete(String definitionId) {
    usages.remove(definitionId);
  }

  @Override
  public void reset(Set<String> definitionIds) {
    for (String id : definitionIds) {
      usages.computeIfPresent(id, (definitionId, current) -> Usage.createdAt(definitionId, current.createdAt()));
    }
  }

  @Override
  public void resetAll() {
    usages.replaceAll((id, usage) -> Usage.createdAt(id, usage.createdAt()));
  }
}
