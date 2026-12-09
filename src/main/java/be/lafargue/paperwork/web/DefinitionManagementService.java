package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Genre;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.storage.DefinitionsStore;
import be.lafargue.paperwork.storage.Usage;
import be.lafargue.paperwork.storage.UsageStore;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Function;
import org.springframework.stereotype.Component;

/**
 * Lists, creates, edits, (de)activates and deletes types, genres, tags and rules from their own
 * pages, independently of the review (analyse-fonctionnelle.md 3.7, 6.3; backlog.md tranche 10).
 * Deletion itself is unconditional: the controller checks {@code rulesCiting*}/{@code
 * *OfGenre} first and offers to deactivate instead, since a rule should never silently keep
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
    String id = freshId(name, definitions.types().stream().map(Type::id).toList());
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

  public List<String> rulesCitingType(String id) {
    return ruleNamesWhere(rule -> rule.typeIds().contains(id));
  }

  public void deleteType(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTypes(definitions, definitions.types().stream().filter(type -> !type.id().equals(id)).toList());
    usageStore.delete(id);
  }

  private Type typeOf(String id) {
    return definitionsStore.current().typeById(id).orElseThrow(() -> new NoSuchElementException("Unknown type " + id));
  }

  private void replaceType(Type updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTypes(definitions, definitions.types().stream().map(type -> type.id().equals(updated.id()) ? updated : type).toList());
  }

  private void saveTypes(Definitions definitions, List<Type> types) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, types, definitions.rules(), definitions.genres(), definitions.tags()));
  }

  // ---- Genres ----

  public List<DefinitionRow<Genre>> listGenres() {
    return rowsOf(definitionsStore.current().genres(), Genre::id);
  }

  public void createGenre(String name, String color) throws IOException {
    Definitions definitions = definitionsStore.current();
    String id = freshId(name, definitions.genres().stream().map(Genre::id).toList());
    Genre newGenre = new Genre(id, name, color, true);
    List<Genre> updated = new ArrayList<>(definitions.genres());
    updated.add(newGenre);
    saveGenres(definitions, updated);
    usageStore.recordCreation(id, Instant.now(clock));
  }

  public void updateGenre(String id, String name, String color) throws IOException {
    Genre existing = genreOf(id);
    replaceGenre(new Genre(id, name, color, existing.active()));
  }

  public void setGenreActive(String id, boolean active) throws IOException {
    Genre existing = genreOf(id);
    replaceGenre(new Genre(id, existing.name(), existing.color(), active));
  }

  public List<String> tagNamesOfGenre(String genreId) {
    return definitionsStore.current().tags().stream().filter(tag -> tag.genreId().equals(genreId)).map(Tag::name).toList();
  }

  public List<String> rulesCitingGenre(String genreId) {
    return ruleNamesWhere(rule -> rule.requestedGenres().contains(genreId));
  }

  public void deleteGenre(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveGenres(definitions, definitions.genres().stream().filter(genre -> !genre.id().equals(id)).toList());
    usageStore.delete(id);
  }

  private Genre genreOf(String id) {
    return definitionsStore.current().genreById(id).orElseThrow(() -> new NoSuchElementException("Unknown genre " + id));
  }

  private void replaceGenre(Genre updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveGenres(definitions, definitions.genres().stream().map(genre -> genre.id().equals(updated.id()) ? updated : genre).toList());
  }

  private void saveGenres(Definitions definitions, List<Genre> genres) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, definitions.types(), definitions.rules(), genres, definitions.tags()));
  }

  // ---- Tags ----

  public List<DefinitionRow<Tag>> listTags() {
    return rowsOf(definitionsStore.current().tags(), Tag::id);
  }

  public void createTag(String name, String genreId, String searchValuesInput, boolean searchValuesMatchAny)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    if (definitions.genreById(genreId).isEmpty()) {
      throw new IllegalArgumentException("Unknown genre " + genreId);
    }
    String id = freshId(name, definitions.tags().stream().map(Tag::id).toList());
    Tag newTag = new Tag(id, name, genreId, parseContains(searchValuesInput, searchValuesMatchAny), true);
    List<Tag> updated = new ArrayList<>(definitions.tags());
    updated.add(newTag);
    saveTags(definitions, updated);
    usageStore.recordCreation(id, Instant.now(clock));
  }

  public void updateTag(String id, String name, String genreId, String searchValuesInput, boolean searchValuesMatchAny)
      throws IOException {
    Tag existing = tagOf(id);
    if (definitionsStore.current().genreById(genreId).isEmpty()) {
      throw new IllegalArgumentException("Unknown genre " + genreId);
    }
    replaceTag(new Tag(id, name, genreId, parseContains(searchValuesInput, searchValuesMatchAny), existing.active()));
  }

  public void setTagActive(String id, boolean active) throws IOException {
    Tag existing = tagOf(id);
    replaceTag(new Tag(id, existing.name(), existing.genreId(), existing.searchValues(), active));
  }

  public void deleteTag(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTags(definitions, definitions.tags().stream().filter(tag -> !tag.id().equals(id)).toList());
    usageStore.delete(id);
  }

  private Tag tagOf(String id) {
    return definitionsStore.current().tagById(id).orElseThrow(() -> new NoSuchElementException("Unknown tag " + id));
  }

  private void replaceTag(Tag updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveTags(definitions, definitions.tags().stream().map(tag -> tag.id().equals(updated.id()) ? updated : tag).toList());
  }

  private void saveTags(Definitions definitions, List<Tag> tags) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, definitions.types(), definitions.rules(), definitions.genres(), tags));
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
      String preferredDateLabel,
      List<String> requestedGenreIds)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    requireKnownTypes(definitions, typeIds);
    String id = freshId(name, definitions.rules().stream().map(Rule::id).toList());
    Rule newRule =
        new Rule(
            id,
            name,
            typeIds,
            parseOptionalContains(containsInput, containsMatchAny),
            path,
            blankToNull(fileName),
            blankToNull(preferredDateLabel),
            requestedGenreIds == null ? List.of() : requestedGenreIds,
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
      String preferredDateLabel,
      List<String> requestedGenreIds)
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
            blankToNull(preferredDateLabel),
            requestedGenreIds == null ? List.of() : requestedGenreIds,
            existing.active()));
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
            existing.preferredDateLabel(),
            existing.requestedGenres(),
            active));
  }

  private static void requireKnownTypes(Definitions definitions, List<String> typeIds) {
    for (String typeId : typeIds) {
      if (definitions.typeById(typeId).isEmpty()) {
        throw new IllegalArgumentException("Unknown type " + typeId);
      }
    }
  }

  /** A rule is never cited by anything else: it can always be deleted directly. */
  public void deleteRule(String id) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveRules(definitions, definitions.rules().stream().filter(rule -> !rule.id().equals(id)).toList());
    usageStore.delete(id);
  }

  private Rule ruleOf(String id) {
    return definitionsStore.current().ruleById(id).orElseThrow(() -> new NoSuchElementException("Unknown rule " + id));
  }

  private void replaceRule(Rule updated) throws IOException {
    Definitions definitions = definitionsStore.current();
    saveRules(definitions, definitions.rules().stream().map(rule -> rule.id().equals(updated.id()) ? updated : rule).toList());
  }

  private void saveRules(Definitions definitions, List<Rule> rules) throws IOException {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, definitions.types(), rules, definitions.genres(), definitions.tags()));
  }

  // ---- Dropdown sources ----

  /** Every type, active or not, for the rule form's type dropdown. */
  public List<Type> allTypes() {
    return definitionsStore.current().types();
  }

  /** Every genre, active or not, for the tag form's genre dropdown. */
  public List<Genre> allGenres() {
    return definitionsStore.current().genres();
  }

  // ---- Shared ----

  private List<String> ruleNamesWhere(java.util.function.Predicate<Rule> predicate) {
    return definitionsStore.current().rules().stream().filter(predicate).map(Rule::name).toList();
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

  /** A fresh, unique id for a new definition: the name slugified, with a numeric suffix on a collision. */
  private static String freshId(String name, List<String> existingIds) {
    String base = Slugifier.slugify(name);
    String candidate = base;
    int suffix = 2;
    while (existingIds.contains(candidate)) {
      candidate = base + "-" + suffix;
      suffix++;
    }
    return candidate;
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
