package be.lafargue.paperwork.storage;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLWriteFeature;

/**
 * One-time migration from the old name-derived ids (a type/category/tag/rule's id used to be its
 * name slugified at creation, so it never changed on a later rename - see backlog.md) to
 * independent, stable UUIDs. Runs once at startup ({@link YamlDefinitionsStore#start()}), reading
 * and rewriting every file under {@code PAPERWORK_DATA} as a plain Jackson tree ({@link JsonNode}),
 * not the typed records: fields it has no business touching (e.g. a tag's {@code searchValues},
 * serialized by a custom module) are carried over as-is, untouched node by node, rather than
 * round-tripped through a generic shape that would silently reformat them. Idempotent: a no-op once
 * every id already looks like a UUID. Self-contained on purpose - delete this file and its one call
 * site once every user's {@code ~/.paperwork} has gone through it.
 */
@Slf4j
final class LegacyIdMigration {

  private static final Pattern UUID_SHAPE =
      Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", Pattern.CASE_INSENSITIVE);

  private static final YAMLMapper YAML =
      YAMLMapper.builder()
          .disable(YAMLWriteFeature.WRITE_DOC_START_MARKER)
          .build();
  private static final JsonMapper JSON = JsonMapper.builder().disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS).build();

  private LegacyIdMigration() {}

  static void migrateIfNeeded(Path dataFolder) throws IOException {
    Path definitionsFolder = dataFolder.resolve("definitions");
    Path typesFile = definitionsFolder.resolve("types.yaml");
    Path categoriesFile = definitionsFolder.resolve("categories.yaml");
    Path tagsFile = definitionsFolder.resolve("tags.yaml");
    Path rulesFile = definitionsFolder.resolve("rules.yaml");

    ArrayNode types = readYamlList(typesFile);
    ArrayNode categories = readYamlList(categoriesFile);
    ArrayNode tags = readYamlList(tagsFile);
    ArrayNode rules = readYamlList(rulesFile);

    if (types.isEmpty() && categories.isEmpty() && tags.isEmpty() && rules.isEmpty()) {
      return;
    }
    if (alreadyMigrated(types, categories, tags, rules)) {
      return;
    }

    log.info("Migrating {} to stable (UUID) ids for types/categories/tags/rules", dataFolder);
    backup(dataFolder);

    Map<String, String> typeIds = freshIdsFor(types);
    Map<String, String> categoryIds = freshIdsFor(categories);
    Map<String, String> tagIds = freshIdsFor(tags);
    Map<String, String> ruleIds = freshIdsFor(rules);

    Map<String, String> oldTypeIdByName = new LinkedHashMap<>();
    for (JsonNode type : types) {
      oldTypeIdByName.put(type.path("name").asString(null), type.path("id").asString(null));
    }

    remapId(types, typeIds);
    remapId(categories, categoryIds);
    remapId(tags, tagIds);
    remapId(rules, ruleIds);
    for (JsonNode tag : tags) {
      remapValue((ObjectNode) tag, "categoryId", categoryIds);
    }
    for (JsonNode rule : rules) {
      remapListValues((ObjectNode) rule, "typeIds", typeIds);
      remapListValues((ObjectNode) rule, "requestedCategories", categoryIds);
    }

    writeYamlList(typesFile, types);
    writeYamlList(categoriesFile, categories);
    writeYamlList(tagsFile, tags);
    writeYamlList(rulesFile, rules);

    migrateUsage(dataFolder.resolve("usage.json"), typeIds, categoryIds, tagIds, ruleIds);
    migrateAnalyses(dataFolder.resolve("analyses"), oldTypeIdByName, typeIds, categoryIds, tagIds, ruleIds);
  }

  private static boolean alreadyMigrated(ArrayNode types, ArrayNode categories, ArrayNode tags, ArrayNode rules) {
    return Stream.of(types, categories, tags, rules)
        .flatMap(LegacyIdMigration::elements)
        .map(entry -> entry.path("id").asString(null))
        .allMatch(id -> id != null && UUID_SHAPE.matcher(id).matches());
  }

  private static Map<String, String> freshIdsFor(ArrayNode entries) {
    Map<String, String> ids = new LinkedHashMap<>();
    for (JsonNode entry : entries) {
      ids.put(entry.path("id").asString(null), UUID.randomUUID().toString());
    }
    return ids;
  }

  private static void remapId(ArrayNode entries, Map<String, String> ids) {
    for (JsonNode entry : entries) {
      remapValue((ObjectNode) entry, "id", ids);
    }
  }

  private static void remapValue(ObjectNode entry, String field, Map<String, String> ids) {
    String current = entry.path(field).asString(null);
    if (current != null && ids.containsKey(current)) {
      entry.put(field, ids.get(current));
    }
  }

  private static void remapListValues(ObjectNode entry, String field, Map<String, String> ids) {
    JsonNode current = entry.get(field);
    if (current instanceof ArrayNode array) {
      ArrayNode remapped = JSON.createArrayNode();
      for (JsonNode value : array) {
        String text = value.asString(null);
        JsonNode replacement = text != null && ids.containsKey(text) ? JSON.getNodeFactory().stringNode(ids.get(text)) : value;
        remapped.add(replacement);
      }
      entry.set(field, remapped);
    }
  }

  private static void backup(Path dataFolder) throws IOException {
    Path backupFolder = dataFolder.resolve("backup-before-uuid-migration-" + Instant.now().toEpochMilli());
    Files.createDirectories(backupFolder);
    try (Stream<Path> paths = Files.walk(dataFolder)) {
      for (Path source : paths.filter(Files::isRegularFile).filter(path -> !path.startsWith(backupFolder)).toList()) {
        Path relative = dataFolder.relativize(source);
        Path target = backupFolder.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
      }
    }
  }

  private static void migrateUsage(
      Path usageFile, Map<String, String> typeIds, Map<String, String> categoryIds, Map<String, String> tagIds, Map<String, String> ruleIds)
      throws IOException {
    if (!Files.isRegularFile(usageFile)) {
      return;
    }
    Map<String, String> allIds = new LinkedHashMap<>();
    allIds.putAll(typeIds);
    allIds.putAll(categoryIds);
    allIds.putAll(tagIds);
    allIds.putAll(ruleIds);

    ObjectNode file = (ObjectNode) JSON.readTree(usageFile.toFile());
    JsonNode usagesValue = file.get("usages");
    if (usagesValue instanceof ObjectNode usages) {
      ObjectNode remapped = JSON.createObjectNode();
      var fields = usages.properties().iterator();
      while (fields.hasNext()) {
        var usage = fields.next();
        String newId = allIds.getOrDefault(usage.getKey(), usage.getKey());
        ObjectNode usageEntry = ((ObjectNode) usage.getValue());
        usageEntry.put("definitionId", newId);
        remapped.set(newId, usageEntry);
      }
      file.set("usages", remapped);
    }
    writeJson(usageFile, file);
  }

  private static void migrateAnalyses(
      Path analysesFolder,
      Map<String, String> oldTypeIdByName,
      Map<String, String> typeIds,
      Map<String, String> categoryIds,
      Map<String, String> tagIds,
      Map<String, String> ruleIds)
      throws IOException {
    if (!Files.isDirectory(analysesFolder)) {
      return;
    }
    try (Stream<Path> files = Files.list(analysesFolder)) {
      for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
        ObjectNode analysis = (ObjectNode) JSON.readTree(file.toFile());
        JsonNode userChoicesValue = analysis.get("userChoices");
        if (userChoicesValue instanceof ObjectNode userChoices) {
          String typeName = userChoices.path("type").asString(null);
          userChoices.remove("type");
          String oldTypeId = typeName != null ? oldTypeIdByName.get(typeName) : null;
          String newTypeId = oldTypeId != null ? typeIds.get(oldTypeId) : null;
          if (newTypeId != null) {
            userChoices.put("typeId", newTypeId);
          } else {
            userChoices.putNull("typeId");
          }

          remapValue(userChoices, "ruleId", ruleIds);

          JsonNode tagChoicesValue = userChoices.get("tagChoices");
          if (tagChoicesValue instanceof ObjectNode tagChoices) {
            ObjectNode remapped = JSON.createObjectNode();
            var choices = tagChoices.properties().iterator();
            while (choices.hasNext()) {
              var choice = choices.next();
              String newCategoryId = categoryIds.getOrDefault(choice.getKey(), choice.getKey());
              String value = choice.getValue().asString(null);
              String newValue = value != null ? tagIds.getOrDefault(value, value) : null;
              remapped.put(newCategoryId, newValue);
            }
            userChoices.set("tagChoices", remapped);
          }
          writeJson(file, analysis);
        }
      }
    }
  }

  private static ArrayNode readYamlList(Path file) throws IOException {
    if (!Files.isRegularFile(file)) {
      return JSON.createArrayNode();
    }
    try (var input = Files.newInputStream(file)) {
      JsonNode node = YAML.readTree(input);
      return node instanceof ArrayNode array ? array : JSON.createArrayNode();
    }
  }

  private static void writeYamlList(Path file, ArrayNode content) throws IOException {
    Path tmp = Files.createTempFile(file.getParent(), "migration", ".yaml.tmp");
    try {
      try (Writer writer = Files.newBufferedWriter(tmp)) {
        YAML.writeValue(writer, content);
      }
      Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  private static void writeJson(Path file, Object content) throws IOException {
    Path tmp = Files.createTempFile(file.getParent(), "migration", ".json.tmp");
    try {
      JSON.writeValue(tmp.toFile(), content);
      Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  private static Stream<JsonNode> elements(ArrayNode array) {
    return StreamSupport.stream(array.spliterator(), false);
  }
}
