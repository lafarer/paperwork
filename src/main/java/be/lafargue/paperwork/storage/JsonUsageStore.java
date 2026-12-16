package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.config.PaperworkProperties;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * JSON adapter for {@link UsageStore}, a single file at {@code PAPERWORK_DATA/usage.json}
 * (architecture.md 8): one map keyed by definition id, atomic write, serialized under {@code
 * writeLock} (architecture.md D8). Kept in memory as a snapshot so reads never touch the disk.
 */
@Component
public class JsonUsageStore implements UsageStore {

  private static final int CURRENT_VERSION = 1;

  private final Path file;
  private final JsonMapper mapper = JsonMapper.builder().disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS).build();
  private final Object writeLock = new Object();
  private final AtomicReference<Map<String, Usage>> snapshot = new AtomicReference<>(Map.of());

  public JsonUsageStore(PaperworkProperties properties) {
    this.file = Path.of(properties.data()).resolve("usage.json");
  }

  @PostConstruct
  void start() throws IOException {
    Files.createDirectories(file.getParent());
    synchronized (writeLock) {
      snapshot.set(read());
    }
  }

  @Override
  public Optional<Usage> find(String definitionId) {
    return Optional.ofNullable(snapshot.get().get(definitionId));
  }

  @Override
  public List<Usage> findAll() {
    return List.copyOf(snapshot.get().values());
  }

  @Override
  public void recordCreation(String definitionId, Instant createdAt) {
    update(usages -> usages.computeIfAbsent(definitionId, id -> Usage.createdAt(id, createdAt)));
  }

  @Override
  public void recordUsage(Set<String> definitionIds, Instant usedAt) {
    update(
        usages -> {
          for (String id : definitionIds) {
            Usage current = usages.get(id);
            usages.put(id, current != null ? current.used(usedAt) : new Usage(id, usedAt, usedAt, 1));
          }
        });
  }

  @Override
  public void delete(String definitionId) {
    update(usages -> usages.remove(definitionId));
  }

  @Override
  public void reset(Set<String> definitionIds) {
    update(
        usages -> {
          for (String id : definitionIds) {
            Usage current = usages.get(id);
            if (current != null) {
              usages.put(id, Usage.createdAt(id, current.createdAt()));
            }
          }
        });
  }

  @Override
  public void resetAll() {
    update(usages -> usages.replaceAll((id, usage) -> Usage.createdAt(id, usage.createdAt())));
  }

  private void update(Consumer<Map<String, Usage>> mutation) {
    synchronized (writeLock) {
      Map<String, Usage> usages = new HashMap<>(snapshot.get());
      mutation.accept(usages);
      write(usages);
      snapshot.set(Map.copyOf(usages));
    }
  }

  private Map<String, Usage> read() throws IOException {
    if (!Files.isRegularFile(file)) {
      return Map.of();
    }
    UsageFile loaded = mapper.readValue(file.toFile(), UsageFile.class);
    return loaded.usages() == null ? Map.of() : Map.copyOf(loaded.usages());
  }

  private void write(Map<String, Usage> usages) {
    try {
      Path tmp = Files.createTempFile(file.getParent(), "usage", ".json.tmp");
      try {
        mapper.writeValue(tmp.toFile(), new UsageFile(CURRENT_VERSION, usages));
        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(tmp);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Could not save " + file, e);
    }
  }

  private record UsageFile(int version, Map<String, Usage> usages) {}
}
