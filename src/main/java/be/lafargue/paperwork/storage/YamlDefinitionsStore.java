package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.naming.Ids;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLWriteFeature;

/**
 * YAML adapter for {@link DefinitionsStore}, one file per kind under {@code
 * PAPERWORK_DATA/definitions/} (analyse-fonctionnelle.md 9.3; architecture.md 6.5): atomic write
 * with a {@code .bak} copy of the previous version, serialized writes, and a periodic reload so a
 * hand edit takes effect without a restart. An invalid file is logged and the previous valid
 * snapshot (all kinds together, since it is replaced as a whole) stays in service. Reading and
 * writing go through Jackson directly on the {@code core.definitions} records: every required
 * field is enforced by the record's own constructor (e.g. {@link Rule}'s {@code typeIds}), so a
 * hand-edited file missing one fails loudly instead of silently. If {@code categories.yaml} does not
 * exist yet, the five starting categories (analyse-fonctionnelle.md 3.2) are written before the first
 * read, since nothing in the review can create a category (tranche 10 only).
 */
@Slf4j
@Component
public class YamlDefinitionsStore implements DefinitionsStore {

  private final Path typesFile;
  private final Path rulesFile;
  private final Path categoriesFile;
  private final Path tagsFile;
  private final PaperworkProperties properties;
  private final YAMLMapper yamlMapper =
      YAMLMapper.builder()
          .disable(YAMLWriteFeature.WRITE_DOC_START_MARKER)
          .addModule(new ContainsExpressionModule())
          .changeDefaultPropertyInclusion(v -> v.withValueInclusion(JsonInclude.Include.NON_EMPTY))
          .build();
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
    this.rulesFile = definitionsFolder.resolve("rules.yaml");
    this.categoriesFile = definitionsFolder.resolve("categories.yaml");
    this.tagsFile = definitionsFolder.resolve("tags.yaml");
  }

  @PostConstruct
  void start() throws IOException {
    Files.createDirectories(typesFile.getParent());
    LegacyIdMigration.migrateIfNeeded(Path.of(properties.data()));
    if (!Files.exists(categoriesFile)) {
      writeFile(categoriesFile, "categories", startingCategories());
    }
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
      writeFile(typesFile, "types", definitions.types());
      writeFile(rulesFile, "rules", definitions.rules());
      writeFile(categoriesFile, "categories", definitions.categories());
      writeFile(tagsFile, "tags", definitions.tags());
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

  /** Re-reads every file now, bypassing the periodic schedule (used by tests). */
  void reload() {
    try {
      List<Type> types = Files.isRegularFile(typesFile) ? readFile(typesFile, new TypeReference<List<Type>>() {}) : List.of();
      List<Category> categories =
          Files.isRegularFile(categoriesFile) ? readFile(categoriesFile, new TypeReference<List<Category>>() {}) : List.of();
      List<Tag> tags = Files.isRegularFile(tagsFile) ? readFile(tagsFile, new TypeReference<List<Tag>>() {}) : List.of();
      List<Rule> rules = Files.isRegularFile(rulesFile) ? readFile(rulesFile, new TypeReference<List<Rule>>() {}) : List.of();
      snapshot.set(new Definitions(Definitions.CURRENT_VERSION, types, rules, categories, tags));
      lastReloadError = null;
    } catch (RuntimeException | IOException e) {
      log.warn("Invalid definitions, keeping the previous ones", e);
      lastReloadError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }
  }

  private static List<Category> startingCategories() {
    return List.of(
        new Category(Ids.fresh(), "Personne", "#3b82f6", true),
        new Category(Ids.fresh(), "Habitation", "#22c55e", true),
        new Category(Ids.fresh(), "Véhicule", "#f97316", true),
        new Category(Ids.fresh(), "Compte bancaire", "#a855f7", true),
        new Category(Ids.fresh(), "Emetteur", "#ef4444", true));
  }

  private <T> T readFile(Path file, TypeReference<T> type) throws IOException {
    try (var input = Files.newInputStream(file)) {
      return yamlMapper.readValue(input, type);
    }
  }

  private void writeFile(Path file, String prefix, Object content) throws IOException {
    Path tmp = Files.createTempFile(file.getParent(), prefix, ".yaml.tmp");
    try {
      try (Writer writer = Files.newBufferedWriter(tmp)) {
        yamlMapper.writeValue(writer, content);
      }
      if (Files.exists(file)) {
        Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
      }
      Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }
}
