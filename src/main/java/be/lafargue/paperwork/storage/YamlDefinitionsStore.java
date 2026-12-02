package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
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
 * snapshot (both kinds together, since it is replaced as a whole) stays in service.
 */
@Slf4j
@Component
public class YamlDefinitionsStore implements DefinitionsStore {

  private final Path typesFile;
  private final Path rulesFile;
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
    Path definitionsFolder = Path.of(properties.data()).resolve("definitions");
    this.typesFile = definitionsFolder.resolve("types.yaml");
    this.rulesFile = definitionsFolder.resolve("regles.yaml");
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
      writeFile(typesFile, "types", writeTypes(definitions));
      writeFile(rulesFile, "regles", writeRules(definitions));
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

  /** Re-reads both files now, bypassing the periodic schedule (used by tests). */
  void reload() {
    try {
      List<Type> types = Files.isRegularFile(typesFile) ? readTypesFile() : List.of();
      List<Rule> rules = Files.isRegularFile(rulesFile) ? readRulesFile() : List.of();
      snapshot.set(new Definitions(Definitions.CURRENT_VERSION, types, rules));
      lastReloadError = null;
    } catch (RuntimeException | IOException e) {
      log.warn("Invalid definitions, keeping the previous ones", e);
      lastReloadError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }
  }

  private List<Type> readTypesFile() throws IOException {
    List<Type> types = new ArrayList<>();
    for (Object rawItem : readYamlList(typesFile)) {
      types.add(toType((Map<?, ?>) rawItem));
    }
    return types;
  }

  private List<Rule> readRulesFile() throws IOException {
    List<Rule> rules = new ArrayList<>();
    for (Object rawItem : readYamlList(rulesFile)) {
      rules.add(toRule((Map<?, ?>) rawItem));
    }
    return rules;
  }

  private List<?> readYamlList(Path file) throws IOException {
    try (InputStream input = Files.newInputStream(file)) {
      Object loaded = yaml.load(input);
      return loaded == null ? List.of() : (List<?>) loaded;
    }
  }

  private static Type toType(Map<?, ?> map) {
    String id = requireString(map, "id");
    String name = requireString(map, "nom");
    boolean active = requireBoolean(map, "actif");
    List<String> keywords = stringList(map.get("mots-cles"));
    return new Type(id, name, keywords, active);
  }

  private static Rule toRule(Map<?, ?> map) {
    String id = requireString(map, "id");
    String name = requireString(map, "nom");
    boolean active = requireBoolean(map, "actif");
    String typeId = requireString(map, "type");
    ContainsExpression contains = toContains(map.get("contient"));
    String path = requireString(map, "chemin");
    Object fileName = map.get("nom-fichier");
    Object preferredDateLabel = map.get("libelle-date-preferee");
    return new Rule(
        id,
        name,
        typeId,
        contains,
        path,
        fileName instanceof String s ? s : null,
        preferredDateLabel instanceof String s ? s : null,
        active);
  }

  private static ContainsExpression toContains(Object raw) {
    if (!(raw instanceof List<?> alternatives) || alternatives.isEmpty()) {
      throw new IllegalArgumentException("Missing or invalid \"contient\"");
    }
    List<List<String>> parsed = new ArrayList<>();
    for (Object alternative : alternatives) {
      if (!(alternative instanceof List<?> texts) || texts.isEmpty()) {
        throw new IllegalArgumentException("Invalid \"contient\" alternative");
      }
      parsed.add(texts.stream().map(String::valueOf).toList());
    }
    return new ContainsExpression(parsed);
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

  private static String writeTypes(Definitions definitions) {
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
    return content.toString();
  }

  private static String writeRules(Definitions definitions) {
    StringBuilder content = new StringBuilder();
    for (Rule rule : definitions.rules()) {
      content
          .append("- id: ").append(quote(rule.id())).append('\n')
          .append("  nom: ").append(quote(rule.name())).append('\n')
          .append("  actif: ").append(rule.active()).append('\n')
          .append("  type: ").append(quote(rule.typeId())).append('\n')
          .append("  contient: ").append(containsLiteral(rule.contains())).append('\n')
          .append("  chemin: ").append(quote(rule.path())).append('\n');
      if (rule.fileName() != null) {
        content.append("  nom-fichier: ").append(quote(rule.fileName())).append('\n');
      }
      if (rule.preferredDateLabel() != null) {
        content.append("  libelle-date-preferee: ").append(quote(rule.preferredDateLabel())).append('\n');
      }
    }
    return content.toString();
  }

  private static String containsLiteral(ContainsExpression contains) {
    return "["
        + contains.alternatives().stream()
            .map(
                group ->
                    "[" + group.stream().map(YamlDefinitionsStore::quote).collect(Collectors.joining(", ")) + "]")
            .collect(Collectors.joining(", "))
        + "]";
  }

  private void writeFile(Path file, String prefix, String content) throws IOException {
    Path tmp = Files.createTempFile(file.getParent(), prefix, ".yaml.tmp");
    try {
      try (Writer writer = Files.newBufferedWriter(tmp)) {
        writer.write(content);
      }
      if (Files.exists(file)) {
        Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
      }
      Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  private static String quote(String value) {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
  }
}
