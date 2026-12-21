package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.naming.Ids;
import be.lafargue.paperwork.storage.DefinitionsStore;
import be.lafargue.paperwork.storage.Usage;
import be.lafargue.paperwork.storage.UsageStore;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Lists, creates, edits, (de)activates and deletes types, categories, tags and rules from their own
 * pages, independently of the review (analyse-fonctionnelle.md 3.7, 6.3; backlog.md tranche 10).
 * Deletion itself is unconditional: the controller checks {@code rulesCiting*}/{@code
 * *OfCategory} first and offers to deactivate instead, since a rule should never silently keep
 * pointing at a definition that no longer exists.
 */
@Component
public class DefinitionManagementService {

  private final DefinitionsStore definitionsStore;
  private final UsageStore usageStore;
  private final Clock clock;

  public DefinitionManagementService(DefinitionsStore definitionsStore, UsageStore usageStore, Clock clock) {
    this.definitionsStore = definitionsStore;
    this.usageStore = usageStore;
    this.clock = clock;
  }

  // ---- Types ----

  public List<DefinitionRow<Type>> listTypes() {
    return rowsOf(definitionsStore.current().types(), Type::id);
  }

  public void createType(String name, String keywordsInput) throws IOException {
    Definitions definitions = definitionsStore.current();
    String id = Ids.fresh();
    Type newType = new Type(id, name, parseList(keywordsInput), true);
    List<Type> updated = new ArrayList<>(definitions.types());
    updated.add(newType);
    saveTypes(definitions, updated);
    usageStore.recordCreation(id, Instant.now(clock));
  }

  public void updateType(String id, String name, String keywordsInput) throws IOException {
    Type existing = typeOf(id);
    replaceType(new Type(id, name, parseList(keywordsInput), existing.active()));
  }

  public void setTypeActive(String id, boolean active) throws IOException {
    Type existing = typeOf(id);
    replaceType(new Type(id, existing.name(), existing.keywords(), active));
  }

  public List<Rule> rulesCitingTypeDetails(String id) {
    return rulesWhere(rule -> rule.typeIds().contains(id));
  }

  public List<String> rulesCitingType(String id) {
    return rulesCitingTypeDetails(id).stream().map(Rule::name).toList();
  }

  public void deleteType(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTypes(definitions, definitions.types().stream().filter(type -> !type.id().equals(id)).toList());
    usageStore.delete(id);
  }

  public void resetTypeUsage(String id) {
    usageStore.reset(Set.of(id));
  }

  public void resetAllTypeUsage() {
    usageStore.reset(definitionsStore.current().types().stream().map(Type::id).collect(Collectors.toSet()));
  }

  private Type typeOf(String id) {
    return definitionsStore.current().typeById(id).orElseThrow(() -> new NoSuchElementException("Unknown type " + id));
  }

  private void replaceType(Type updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTypes(definitions, definitions.types().stream().map(type -> type.id().equals(updated.id()) ? updated : type).toList());
  }

  private void saveTypes(Definitions definitions, List<Type> types) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, types, definitions.rules(), definitions.categories(), definitions.tags()));
  }

  // ---- Categories ----

  public List<DefinitionRow<Category>> listCategories() {
    return rowsOf(definitionsStore.current().categories(), Category::id);
  }

  public void createCategory(String name, String color) throws IOException {
    Definitions definitions = definitionsStore.current();
    String id = Ids.fresh();
    Category newCategory = new Category(id, name, color, true);
    List<Category> updated = new ArrayList<>(definitions.categories());
    updated.add(newCategory);
    saveCategories(definitions, updated);
    usageStore.recordCreation(id, Instant.now(clock));
  }

  public void updateCategory(String id, String name, String color) throws IOException {
    Category existing = categoryOf(id);
    replaceCategory(new Category(id, name, color, existing.active()));
  }

  public void setCategoryActive(String id, boolean active) throws IOException {
    Category existing = categoryOf(id);
    replaceCategory(new Category(id, existing.name(), existing.color(), active));
  }

  public List<String> tagNamesOfCategory(String categoryId) {
    return definitionsStore.current().tags().stream().filter(tag -> tag.categoryId().equals(categoryId)).map(Tag::name).toList();
  }

  public List<Rule> rulesCitingCategoryDetails(String categoryId) {
    return rulesWhere(rule -> rule.requestedCategories().contains(categoryId));
  }

  public List<String> rulesCitingCategory(String categoryId) {
    return rulesCitingCategoryDetails(categoryId).stream().map(Rule::name).toList();
  }

  public void deleteCategory(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveCategories(definitions, definitions.categories().stream().filter(category -> !category.id().equals(id)).toList());
    usageStore.delete(id);
  }

  /** Resetting a category also resets its tags (analyse-fonctionnelle.md 3.7): a tag's own usage is meaningless once the category it belongs to is treated as unused. */
  public void resetCategoryUsage(String id) {
    usageStore.reset(idsOfCategoryAndItsTags(Set.of(id)));
  }

  public void resetAllCategoryUsage() {
    Set<String> categoryIds = definitionsStore.current().categories().stream().map(Category::id).collect(Collectors.toSet());
    usageStore.reset(idsOfCategoryAndItsTags(categoryIds));
  }

  private Set<String> idsOfCategoryAndItsTags(Set<String> categoryIds) {
    Set<String> ids = new HashSet<>(categoryIds);
    definitionsStore.current().tags().stream()
        .filter(tag -> categoryIds.contains(tag.categoryId()))
        .map(Tag::id)
        .forEach(ids::add);
    return ids;
  }

  private Category categoryOf(String id) {
    return definitionsStore.current().categoryById(id).orElseThrow(() -> new NoSuchElementException("Unknown category " + id));
  }

  private void replaceCategory(Category updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveCategories(definitions, definitions.categories().stream().map(category -> category.id().equals(updated.id()) ? updated : category).toList());
  }

  private void saveCategories(Definitions definitions, List<Category> categories) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, definitions.types(), definitions.rules(), categories, definitions.tags()));
  }

  // ---- Tags ----

  public List<DefinitionRow<Tag>> listTags() {
    return rowsOf(definitionsStore.current().tags(), Tag::id);
  }

  public void createTag(String name, String categoryId, String searchValuesInput, boolean searchValuesMatchAny)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    if (definitions.categoryById(categoryId).isEmpty()) {
      throw new IllegalArgumentException("Unknown category " + categoryId);
    }
    String id = Ids.fresh();
    Tag newTag = new Tag(id, name, categoryId, parseContains(searchValuesInput, searchValuesMatchAny), true);
    List<Tag> updated = new ArrayList<>(definitions.tags());
    updated.add(newTag);
    saveTags(definitions, updated);
    usageStore.recordCreation(id, Instant.now(clock));
  }

  public void updateTag(String id, String name, String categoryId, String searchValuesInput, boolean searchValuesMatchAny)
      throws IOException {
    Tag existing = tagOf(id);
    if (definitionsStore.current().categoryById(categoryId).isEmpty()) {
      throw new IllegalArgumentException("Unknown category " + categoryId);
    }
    replaceTag(new Tag(id, name, categoryId, parseContains(searchValuesInput, searchValuesMatchAny), existing.active()));
  }

  public void setTagActive(String id, boolean active) throws IOException {
    Tag existing = tagOf(id);
    replaceTag(new Tag(id, existing.name(), existing.categoryId(), existing.searchValues(), active));
  }

  public void deleteTag(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTags(definitions, definitions.tags().stream().filter(tag -> !tag.id().equals(id)).toList());
    usageStore.delete(id);
  }

  public void resetTagUsage(String id) {
    usageStore.reset(Set.of(id));
  }

  public void resetAllTagUsage() {
    usageStore.reset(definitionsStore.current().tags().stream().map(Tag::id).collect(Collectors.toSet()));
  }

  private Tag tagOf(String id) {
    return definitionsStore.current().tagById(id).orElseThrow(() -> new NoSuchElementException("Unknown tag " + id));
  }

  private void replaceTag(Tag updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTags(definitions, definitions.tags().stream().map(tag -> tag.id().equals(updated.id()) ? updated : tag).toList());
  }

  private void saveTags(Definitions definitions, List<Tag> tags) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, definitions.types(), definitions.rules(), definitions.categories(), tags));
  }

  // ---- Rules ----

  public List<DefinitionRow<Rule>> listRules() {
    return rowsOf(definitionsStore.current().rules(), Rule::id);
  }

  /** Returns the generated id, so a caller that also needs to select this rule for a document (e.g. from the review) can do so. */
  public String createRule(
      String name,
      List<String> typeIds,
      String containsInput,
      boolean containsMatchAny,
      String path,
      String fileName,
      Map<String, String> fileNameByType,
      String preferredDateLabel,
      List<String> requestedCategoryIds)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    requireKnownTypes(definitions, typeIds);
    String id = Ids.fresh();
    Rule newRule =
        new Rule(
            id,
            name,
            typeIds,
            parseOptionalContains(containsInput, containsMatchAny),
            path,
            blankToNull(fileName),
            cleanFileNameByType(fileNameByType, typeIds),
            blankToNull(preferredDateLabel),
            requestedCategoryIds == null ? List.of() : requestedCategoryIds,
            true);
    List<Rule> updated = new ArrayList<>(definitions.rules());
    updated.add(newRule);
    saveRules(definitions, updated);
    usageStore.recordCreation(id, Instant.now(clock));
    return id;
  }

  public void updateRule(
      String id,
      String name,
      List<String> typeIds,
      String containsInput,
      boolean containsMatchAny,
      String path,
      String fileName,
      Map<String, String> fileNameByType,
      String preferredDateLabel,
      List<String> requestedCategoryIds)
      throws IOException {
    Rule existing = ruleOf(id);
    requireKnownTypes(definitionsStore.current(), typeIds);
    replaceRule(
        new Rule(
            id,
            name,
            typeIds,
            parseOptionalContains(containsInput, containsMatchAny),
            path,
            blankToNull(fileName),
            cleanFileNameByType(fileNameByType, typeIds),
            blankToNull(preferredDateLabel),
            requestedCategoryIds == null ? List.of() : requestedCategoryIds,
            existing.active()));
  }

  /** Returns the generated id of the copy, so the controller can re-render the list with it visible. */
  public String duplicateRule(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    Rule existing = ruleOf(id);
    String newId = Ids.fresh();
    Rule copy =
        new Rule(
            newId,
            freeCopyName(existing.name(), definitions.rules()),
            existing.typeIds(),
            existing.contains(),
            existing.path(),
            existing.fileName(),
            existing.fileNameByType(),
            existing.preferredDateLabel(),
            existing.requestedCategories(),
            existing.active());
    List<Rule> updated = new ArrayList<>(definitions.rules());
    updated.add(copy);
    saveRules(definitions, updated);
    usageStore.recordCreation(newId, Instant.now(clock));
    return newId;
  }

  /** {@code "<name> (copie)"}, or {@code "<name> (copie 2)"}... if that is already taken by another rule. */
  private static String freeCopyName(String name, List<Rule> existingRules) {
    Set<String> existingNames = existingRules.stream().map(Rule::name).collect(Collectors.toSet());
    String candidate = name + " (copie)";
    if (!existingNames.contains(candidate)) {
      return candidate;
    }
    int suffix = 2;
    do {
      candidate = name + " (copie " + suffix + ")";
      suffix++;
    } while (existingNames.contains(candidate));
    return candidate;
  }

  public void setRuleActive(String id, boolean active) throws IOException {
    Rule existing = ruleOf(id);
    replaceRule(
        new Rule(
            id,
            existing.name(),
            existing.typeIds(),
            existing.contains(),
            existing.path(),
            existing.fileName(),
            existing.fileNameByType(),
            existing.preferredDateLabel(),
            existing.requestedCategories(),
            active));
  }

  private static void requireKnownTypes(Definitions definitions, List<String> typeIds) {
    for (String typeId : typeIds) {
      if (definitions.typeById(typeId).isEmpty()) {
        throw new IllegalArgumentException("Unknown type " + typeId);
      }
    }
  }

  /** Drops any entry whose type is no longer among typeIds or whose value is blank - the controller already filters this, this is defense in depth. */
  private static Map<String, String> cleanFileNameByType(Map<String, String> fileNameByType, List<String> typeIds) {
    if (fileNameByType == null || fileNameByType.isEmpty()) {
      return Map.of();
    }
    Map<String, String> cleaned = new LinkedHashMap<>();
    fileNameByType.forEach(
        (typeId, value) -> {
          if (typeIds.contains(typeId) && value != null && !value.isBlank()) {
            cleaned.put(typeId, value);
          }
        });
    return cleaned;
  }

  /** A rule is never cited by anything else: it can always be deleted directly. */
  public void deleteRule(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveRules(definitions, definitions.rules().stream().filter(rule -> !rule.id().equals(id)).toList());
    usageStore.delete(id);
  }

  public void resetRuleUsage(String id) {
    usageStore.reset(Set.of(id));
  }

  public void resetAllRuleUsage() {
    usageStore.reset(definitionsStore.current().rules().stream().map(Rule::id).collect(Collectors.toSet()));
  }

  /** Every definition's usage, all at once (the inbox's "reset everything" action). */
  public void resetAllUsage() {
    usageStore.resetAll();
  }

  private Rule ruleOf(String id) {
    return definitionsStore.current().ruleById(id).orElseThrow(() -> new NoSuchElementException("Unknown rule " + id));
  }

  private void replaceRule(Rule updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveRules(definitions, definitions.rules().stream().map(rule -> rule.id().equals(updated.id()) ? updated : rule).toList());
  }

  private void saveRules(Definitions definitions, List<Rule> rules) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, definitions.types(), rules, definitions.categories(), definitions.tags()));
  }

  // ---- Dropdown sources ----

  /** Every type, active or not, for the rule form's type dropdown. */
  public List<Type> allTypes() {
    return definitionsStore.current().types();
  }

  /** Every category, active or not, for the tag form's category dropdown. */
  public List<Category> allCategories() {
    return definitionsStore.current().categories();
  }

  // ---- Shared ----

  private List<Rule> rulesWhere(java.util.function.Predicate<Rule> predicate) {
    return definitionsStore.current().rules().stream().filter(predicate).toList();
  }

  private <T> List<DefinitionRow<T>> rowsOf(List<T> definitions, Function<T, String> idOf) {
    return definitions.stream()
        .map(
            definition -> {
              Usage usage = usageStore.find(idOf.apply(definition)).orElse(null);
              return new DefinitionRow<>(
                  definition,
                  usage == null ? null : usage.createdAt(),
                  usage == null ? null : usage.lastUsedAt(),
                  usage == null ? 0 : usage.useCount());
            })
        .sorted(Comparator.comparing(DefinitionRow::lastUsedAt, Comparator.nullsFirst(Comparator.naturalOrder())))
        .toList();
  }

  /**
   * A rule's own "contains" parsing: {@code matchAny} puts every text in its own alternative
   * ("l'un de") instead of a single one requiring them all ("tous").
   */
  private static ContainsExpression parseContains(String input, boolean matchAny) {
    List<String> texts = parseTexts(input);
    List<List<String>> alternatives = matchAny ? texts.stream().map(List::of).toList() : List.of(texts);
    return new ContainsExpression(alternatives);
  }

  private static List<String> parseTexts(String input) {
    List<String> texts = Arrays.stream(input.split(",")).map(String::trim).filter(text -> !text.isEmpty()).toList();
    if (texts.isEmpty()) {
      throw new IllegalArgumentException("At least one text is required");
    }
    return texts;
  }

  /** {@code null} when blank: a rule's "contains" is optional, unlike a tag's search values. */
  private static ContainsExpression parseOptionalContains(String input, boolean matchAny) {
    return input == null || input.isBlank() ? null : parseContains(input, matchAny);
  }

  private static List<String> parseList(String input) {
    if (input == null || input.isBlank()) {
      return List.of();
    }
    return Arrays.stream(input.split(",")).map(String::trim).filter(text -> !text.isEmpty()).toList();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
