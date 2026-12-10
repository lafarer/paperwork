package be.lafargue.paperwork.storage;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Migration of a legacy ~/.paperwork (name-derived ids, e.g. a type "Facture" with id "facture")
 * to stable UUIDs, covering every file it touches: the four definitions YAML files, their
 * cross-references, usage.json, and a document's analysis.json (whose userChoices.type held a
 * type NAME, not even an id - the field is renamed typeId along the way, see UserChoices.java).
 */
class LegacyIdMigrationTest {

  private static final Pattern UUID_SHAPE =
      Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", Pattern.CASE_INSENSITIVE);
  private static final YAMLMapper YAML = YAMLMapper.builder().addModule(new ContainsExpressionModule()).build();

  @TempDir Path dataFolder;

  private Path definitionsFolder;
  private Path usageFile;
  private Path analysesFolder;
  private Path analysisFile;

  @BeforeEach
  void setUp() throws IOException {
    definitionsFolder = dataFolder.resolve("definitions");
    Files.createDirectories(definitionsFolder);
    usageFile = dataFolder.resolve("usage.json");
    analysesFolder = dataFolder.resolve("analyses");
    Files.createDirectories(analysesFolder);
    analysisFile = analysesFolder.resolve("sha-1.json");

    writeYaml("types.yaml", List.of(new Type("facture", "Facture", List.of("facture"), true)));
    writeYaml("categories.yaml", List.of(new Category("habitation", "Habitation", "#22c55e", true)));
    writeYaml(
        "tags.yaml",
        List.of(new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true)));
    writeYaml(
        "rules.yaml",
        List.of(
            new Rule(
                "eau-swde",
                "Loyer Rue de la Paix",
                List.of("facture"),
                null,
                "habitations/{habitation}",
                null,
                null,
                List.of("habitation"),
                true)));

    Files.writeString(
        usageFile,
        """
        {"version":1,"usages":{\
        "facture":{"definitionId":"facture","createdAt":"2026-01-01T00:00:00Z","lastUsedAt":null,"useCount":0},\
        "eau-swde":{"definitionId":"eau-swde","createdAt":"2026-01-02T00:00:00Z","lastUsedAt":"2026-01-03T00:00:00Z","useCount":2}}}""");

    Files.writeString(
        analysisFile,
        """
        {"version":1,"sha256":"sha-1","relativePath":"loyer.pdf","status":"EXTRACTED","extractedText":null,"errorMessage":null,\
        "userChoices":{"type":"Facture","ruleId":"eau-swde","date":null,"tagChoices":{"habitation":"rue-de-la-paix"}},\
        "updatedAt":"2026-01-04T00:00:00Z"}""");
  }

  @Test
  void migratesEveryIdAndEveryCrossReference() throws IOException {
    LegacyIdMigration.migrateIfNeeded(dataFolder);

    Map<String, Object> type = readYamlList("types.yaml").get(0);
    Map<String, Object> category = readYamlList("categories.yaml").get(0);
    Map<String, Object> tag = readYamlList("tags.yaml").get(0);
    Map<String, Object> rule = readYamlList("rules.yaml").get(0);

    String newTypeId = (String) type.get("id");
    String newCategoryId = (String) category.get("id");
    String newTagId = (String) tag.get("id");
    String newRuleId = (String) rule.get("id");

    assertThat(newTypeId).matches(UUID_SHAPE);
    assertThat(newCategoryId).matches(UUID_SHAPE);
    assertThat(newTagId).matches(UUID_SHAPE);
    assertThat(newRuleId).matches(UUID_SHAPE);

    assertThat(tag.get("categoryId")).isEqualTo(newCategoryId);
    assertThat(asStringList(rule.get("typeIds"))).containsExactly(newTypeId);
    assertThat(asStringList(rule.get("requestedCategories"))).containsExactly(newCategoryId);

    Map<String, Object> usageFileContent = readJsonMap(usageFile);
    Map<String, Object> usages = asStringKeyedMap(usageFileContent.get("usages"));
    assertThat(usages.keySet()).containsExactlyInAnyOrder(newTypeId, newRuleId);
    Map<String, Object> typeUsage = asStringKeyedMap(usages.get(newTypeId));
    assertThat(typeUsage.get("definitionId")).isEqualTo(newTypeId);
    Map<String, Object> ruleUsage = asStringKeyedMap(usages.get(newRuleId));
    assertThat(ruleUsage.get("definitionId")).isEqualTo(newRuleId);
    assertThat(ruleUsage.get("useCount")).isEqualTo(2);

    Map<String, Object> analysis = readJsonMap(analysisFile);
    Map<String, Object> userChoices = asStringKeyedMap(analysis.get("userChoices"));
    assertThat(userChoices).doesNotContainKey("type");
    assertThat(userChoices.get("typeId")).isEqualTo(newTypeId);
    assertThat(userChoices.get("ruleId")).isEqualTo(newRuleId);
    assertThat(asStringKeyedMap(userChoices.get("tagChoices"))).containsExactly(Map.entry(newCategoryId, newTagId));
  }

  @Test
  void migratedFilesStillLoadThroughTheRealTypedStore() throws IOException {
    LegacyIdMigration.migrateIfNeeded(dataFolder);

    PaperworkProperties properties =
        new PaperworkProperties(
            dataFolder.resolve("inbox").toString(),
            List.of(".*"),
            Duration.ofSeconds(5),
            Duration.ofSeconds(5),
            dataFolder.resolve("archive").toString(),
            "divers/a-classer",
            dataFolder.toString(),
            Duration.ofSeconds(3600),
            2,
            Duration.ofSeconds(120),
            "tesseract",
            "fra+nld+eng");
    YamlDefinitionsStore store = new YamlDefinitionsStore(properties);
    store.start();

    assertThat(store.lastReloadError()).isNull();
    assertThat(store.current().types()).hasSize(1);
    assertThat(store.current().categories()).hasSize(1);
    assertThat(store.current().tags()).extracting(Tag::searchValues)
        .containsExactly(new ContainsExpression(List.of(List.of("rue de la paix"))));
    assertThat(store.current().rules()).hasSize(1);
  }

  @Test
  void createsATimestampedBackupBeforeChangingAnything() throws IOException {
    LegacyIdMigration.migrateIfNeeded(dataFolder);

    List<Path> backups;
    try (Stream<Path> children = Files.list(dataFolder)) {
      backups = children.filter(path -> path.getFileName().toString().startsWith("backup-before-uuid-migration-")).toList();
    }
    assertThat(backups).hasSize(1);
    Path backedUpTypesFile = backups.get(0).resolve("definitions").resolve("types.yaml");
    assertThat(Files.readString(backedUpTypesFile)).contains("\"facture\"");
  }

  @Test
  void aSecondRunIsANoOp() throws IOException {
    LegacyIdMigration.migrateIfNeeded(dataFolder);
    String idsAfterFirstRun = Files.readString(definitionsFolder.resolve("types.yaml"));

    LegacyIdMigration.migrateIfNeeded(dataFolder);

    assertThat(Files.readString(definitionsFolder.resolve("types.yaml"))).isEqualTo(idsAfterFirstRun);
    long backupCount;
    try (Stream<Path> children = Files.list(dataFolder)) {
      backupCount = children.filter(path -> path.getFileName().toString().startsWith("backup-before-uuid-migration-")).count();
    }
    assertThat(backupCount).isEqualTo(1);
  }

  @Test
  void aFreshInstallWithNoDefinitionsAtAllIsLeftUntouched() throws IOException {
    Path emptyFolder = dataFolder.resolve("fresh");
    Files.createDirectories(emptyFolder);

    LegacyIdMigration.migrateIfNeeded(emptyFolder);

    try (Stream<Path> children = Files.list(emptyFolder)) {
      assertThat(children).isEmpty();
    }
  }

  private void writeYaml(String fileName, Object content) throws IOException {
    try (var writer = Files.newBufferedWriter(definitionsFolder.resolve(fileName))) {
      YAML.writeValue(writer, content);
    }
  }

  @SuppressWarnings("unchecked")
  private List<Map<String, Object>> readYamlList(String fileName) throws IOException {
    try (var input = Files.newInputStream(definitionsFolder.resolve(fileName))) {
      return YAML.readValue(input, List.class);
    }
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> readJsonMap(Path file) throws IOException {
    return new tools.jackson.databind.json.JsonMapper().readValue(file.toFile(), Map.class);
  }

  @SuppressWarnings("unchecked")
  private static List<String> asStringList(Object value) {
    return (List<String>) value;
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> asStringKeyedMap(Object value) {
    return (Map<String, Object>) value;
  }
}
