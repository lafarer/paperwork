package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Type;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

/**
 * YAML adapter for {@link DefinitionsStore}, one file per kind under {@code
 * PAPERWORK_DATA/definitions/} (analyse-fonctionnelle.md 9.3; architecture.md 6.5): atomic write
 * with a {@code .bak} copy of the previous version, serialized writes, and a periodic reload so a
 * hand edit takes effect without a restart. An invalid file is logged and the previous valid
 * snapshot stays in service.
 */
@Slf4j
@Component
public class YamlDefinitionsStore implements DefinitionsStore {

  private final Path typesFile;
  private final PaperworkProperties properties;
  private final Yaml yaml = new Yaml();
  private final Object writeLock = new Object();
  private final AtomicReference<Definitions> snapshot = new AtomicReference<>(Definitions.empty());
  private volatile String lastReloadError;

  private final ScheduledExecutorService executor =
      Executors.newSingleThreadScheduledExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "definitions-scanner");
            thread.setDaemon(true);
            return thread;
          });

  public YamlDefinitionsStore(PaperworkProperties properties) {
    this.properties = properties;
    this.typesFile = Path.of(properties.data()).resolve("definitions").resolve("types.yaml");
  }

  @PostConstruct
  void start() throws IOException {
    Files.createDirectories(typesFile.getParent());
    reload();
    long delayMillis = properties.definitionsScanDelay().toMillis();
    executor.scheduleWithFixedDelay(this::reloadSafely, delayMillis, delayMillis, TimeUnit.MILLISECONDS);
  }

  @PreDestroy
  void stop() {
    executor.shutdownNow();
  }

  @Override
  public Definitions current() {
    return snapshot.get();
  }

  @Override
  public void save(Definitions definitions) throws IOException {
    synchronized (writeLock) {
      writeTypesFile(definitions);
      snapshot.set(definitions);
      lastReloadError = null;
    }
  }

  @Override
  public String lastReloadError() {
    return lastReloadError;
  }

  private void reloadSafely() {
    synchronized (writeLock) {
      reload();
    }
  }

  /** Re-reads the file now, bypassing the periodic schedule (used by tests). */
  void reload() {
    if (!Files.isRegularFile(typesFile)) {
      snapshot.set(Definitions.empty());
      lastReloadError = null;
      return;
    }
    try {
      List<Type> types = readTypesFile();
      snapshot.set(new Definitions(Definitions.CURRENT_VERSION, types));
      lastReloadError = null;
    } catch (RuntimeException | IOException e) {
      log.warn("Invalid {}, keeping the previous definitions", typesFile, e);
      lastReloadError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }
  }

  private List<Type> readTypesFile() throws IOException {
    try (InputStream input = Files.newInputStream(typesFile)) {
      Object loaded = yaml.load(input);
      if (loaded == null) {
        return List.of();
      }
      List<Type> types = new ArrayList<>();
      for (Object rawItem : (List<?>) loaded) {
        types.add(toType((Map<?, ?>) rawItem));
      }
      return types;
    }
  }

  private static Type toType(Map<?, ?> map) {
    String id = requireString(map, "id");
    String name = requireString(map, "nom");
    boolean active = requireBoolean(map, "actif");
    List<String> keywords = stringList(map.get("mots-cles"));
    return new Type(id, name, keywords, active);
  }

  private static String requireString(Map<?, ?> map, String key) {
    Object value = map.get(key);
    if (!(value instanceof String string) || string.isBlank()) {
      throw new IllegalArgumentException("Missing or invalid \"" + key + "\"");
    }
    return string;
  }

  private static boolean requireBoolean(Map<?, ?> map, String key) {
    Object value = map.get(key);
    if (!(value instanceof Boolean bool)) {
      throw new IllegalArgumentException("Missing or invalid \"" + key + "\"");
    }
    return bool;
  }

  private static List<String> stringList(Object value) {
    if (value == null) {
      return List.of();
    }
    if (!(value instanceof List<?> list)) {
      throw new IllegalArgumentException("Expected a list of keywords");
    }
    return list.stream().map(String::valueOf).toList();
  }

  private void writeTypesFile(Definitions definitions) throws IOException {
    StringBuilder content = new StringBuilder();
    for (Type type : definitions.types()) {
      content
          .append("- id: ").append(quote(type.id())).append('\n')
          .append("  nom: ").append(quote(type.name())).append('\n')
          .append("  mots-cles: [")
          .append(type.keywords().stream().map(YamlDefinitionsStore::quote).collect(Collectors.joining(", ")))
          .append("]\n")
          .append("  actif: ").append(type.active()).append('\n');
    }

    Path tmp = Files.createTempFile(typesFile.getParent(), "types", ".yaml.tmp");
    try {
      try (Writer writer = Files.newBufferedWriter(tmp)) {
        writer.write(content.toString());
      }
      if (Files.exists(typesFile)) {
        Files.copy(typesFile, typesFile.resolveSibling("types.yaml.bak"), StandardCopyOption.REPLACE_EXISTING);
      }
      Files.move(tmp, typesFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  private static String quote(String value) {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }
}
