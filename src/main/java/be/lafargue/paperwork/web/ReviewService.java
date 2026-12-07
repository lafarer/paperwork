package be.lafargue.paperwork.web;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.dates.DetectedDate;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Genre;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.Detector;
import be.lafargue.paperwork.core.detection.GenreSelection;
import be.lafargue.paperwork.core.detection.KeywordMatch;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.TagCandidate;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.naming.NameTemplate;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.PhraseMatcher;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.TextPosition;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import be.lafargue.paperwork.storage.DefinitionsStore;
import be.lafargue.paperwork.storage.UsageStore;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Computes the review's proposition and records the user's choices (analyse-fonctionnelle.md 5.3,
 * 5.4, 6.2; backlog.md tranches 4 à 7). A choice is saved as soon as it is made, independently of
 * validating, so it is never lost to a later recalculation.
 */
@Component
public class ReviewService {

  private final AnalysisStore analysisStore;
  private final DefinitionsStore definitionsStore;
  private final UsageStore usageStore;
  private final Clock clock;
  private final PaperworkProperties properties;

  public ReviewService(
      AnalysisStore analysisStore,
      DefinitionsStore definitionsStore,
      UsageStore usageStore,
      Clock clock,
      PaperworkProperties properties) {
    this.analysisStore = analysisStore;
    this.definitionsStore = definitionsStore;
    this.usageStore = usageStore;
    this.clock = clock;
    this.properties = properties;
  }

  public Proposition propositionFor(String sha256) {
    Optional<Analysis> analysis = analysisStore.find(sha256);
    if (analysis.isEmpty()) {
      return Proposition.NONE;
    }
    UserChoices userChoices = Optional.ofNullable(analysis.get().userChoices()).orElse(UserChoices.NONE);
    if (analysis.get().status() != Analysis.Status.EXTRACTED) {
      List<GenreSelection> tagSelections = tagSelectionsWithoutText(userChoices.tagChoices());
      return new Proposition(
          List.of(), userChoices.type(), List.of(), userChoices.ruleId(), List.of(), userChoices.date(), tagSelections, List.of());
    }
    return Detector.detect(analysis.get().extractedText(), definitionsStore.current(), userChoices, LocalDate.now(clock));
  }

  /** Before extraction there is no text to search, but a genre already chosen keeps showing its saved value. */
  private List<GenreSelection> tagSelectionsWithoutText(Map<String, String> tagChoices) {
    List<GenreSelection> selections = new ArrayList<>();
    for (Genre genre : definitionsStore.current().activeGenres()) {
      selections.add(new GenreSelection(genre.id(), genre.name(), List.of(), tagChoices.get(genre.id())));
    }
    return selections;
  }

  public List<String> activeTypeNames() {
    return definitionsStore.current().activeTypes().stream().map(Type::name).toList();
  }

  /** Every type, active or not, for the quick rule dialog's type dropdown. */
  public List<Type> allTypes() {
    return definitionsStore.current().types();
  }

  public List<Genre> activeGenres() {
    return definitionsStore.current().activeGenres();
  }

  /** Every genre, active or not, for the quick rule dialog's requested-genres combobox. */
  public List<Genre> allGenres() {
    return definitionsStore.current().genres();
  }

  /** The active tags of one genre, for the "autres tags" group of the review's select (backlog.md tranche 10 follow-up). */
  public List<Tag> activeTagsOfGenre(String genreId) {
    return definitionsStore.current().activeTags().stream().filter(tag -> tag.genreId().equals(genreId)).toList();
  }

  /** The tag actually selected for this genre, if any, to prefill its "edit" dialog. */
  public Optional<Tag> selectedTagOf(GenreSelection selection) {
    String value = selection.selectedValue();
    if (value == null) {
      return Optional.empty();
    }
    return definitionsStore.current().tagById(value).filter(tag -> tag.genreId().equals(selection.genreId()));
  }

  /** The type actually selected, by name, if any, to prefill its "edit" dialog. */
  public Optional<Type> selectedTypeOf(Proposition proposition) {
    String name = proposition.selectedType();
    return name == null ? Optional.empty() : definitionsStore.current().typeByName(name);
  }

  /** The rule actually selected, if any, to prefill its "edit" dialog. */
  public Optional<Rule> selectedRuleOf(Proposition proposition) {
    String ruleId = proposition.selectedRuleId();
    return ruleId == null ? Optional.empty() : definitionsStore.current().ruleById(ruleId);
  }

  /**
   * Where the document would be archived with no rule applying: the configured fallback path and
   * the default {@code {date}_{type}} name (architecture.md 6.4), for the review's own preview.
   */
  public String fallbackPreview(Proposition proposition) {
    return properties.fallbackPath() + "/" + NameTemplate.defaultName(proposition.selectedDate(), proposition.selectedType());
  }

  /** The tag's name when the selection resolves to an actual tag of its genre, otherwise the free text/id as-is, for display in the review. */
  public String tagDisplayValue(GenreSelection selection) {
    String value = selection.selectedValue();
    if (value == null) {
      return null;
    }
    return definitionsStore
        .current()
        .tagById(value)
        .filter(tag -> tag.genreId().equals(selection.genreId()))
        .map(Tag::name)
        .orElse(value);
  }

  /** The name of a rule from its id, for the "par règle" filter (backlog.md tranche 9). */
  public String ruleName(String ruleId) {
    return definitionsStore.current().ruleById(ruleId).map(Rule::name).orElse(ruleId);
  }

  /** The tag ids actually retained in this proposition, for the "par tag" filter (backlog.md tranche 10). */
  public Set<String> retainedTagIds(Proposition proposition) {
    return Detector.retainedTagIds(proposition.tagSelections(), definitionsStore.current());
  }

  /**
   * How many documents in the inbox currently have each type name selected, to disable a "view in
   * inbox" link (and show its count) rather than send the user to an empty filter.
   */
  public Map<String, Long> typeCountsInInbox() {
    return analysisStore.findAll().stream()
        .map(a -> propositionFor(a.sha256()).selectedType())
        .filter(name -> name != null)
        .collect(Collectors.groupingBy(name -> name, Collectors.counting()));
  }

  /** Same as {@link #typeCountsInInbox()}, by rule id. */
  public Map<String, Long> ruleCountsInInbox() {
    return analysisStore.findAll().stream()
        .map(a -> propositionFor(a.sha256()).selectedRuleId())
        .filter(id -> id != null)
        .collect(Collectors.groupingBy(id -> id, Collectors.counting()));
  }

  /** Same as {@link #typeCountsInInbox()}, by retained tag id. */
  public Map<String, Long> tagCountsInInbox() {
    return analysisStore.findAll().stream()
        .flatMap(a -> retainedTagIds(propositionFor(a.sha256())).stream())
        .collect(Collectors.groupingBy(id -> id, Collectors.counting()));
  }

  /**
   * The genres the selected rule requests - empty when no rule is selected (nothing narrows which
   * genre the review asks for in that case).
   */
  public Set<String> requiredGenreIds(Proposition proposition) {
    if (proposition.selectedRuleId() == null) {
      return Set.of();
    }
    return definitionsStore
        .current()
        .ruleById(proposition.selectedRuleId())
        .map(rule -> (Set<String>) new HashSet<>(rule.requestedGenres()))
        .orElse(Set.of());
  }

  /**
   * Every highlighted rectangle for the document's type keywords, tags and dates
   * (analyse-fonctionnelle.md 6.2), empty until the text has been extracted.
   */
  public List<Highlight> highlightsFor(String sha256) {
    Optional<Analysis> analysis = analysisStore.find(sha256);
    if (analysis.isEmpty() || analysis.get().status() != Analysis.Status.EXTRACTED) {
      return List.of();
    }
    ExtractedText text = analysis.get().extractedText();
    Proposition proposition = propositionFor(sha256);
    Definitions definitions = definitionsStore.current();

    List<Highlight> highlights = new ArrayList<>();
    for (TypeCandidate candidate : proposition.typeCandidates()) {
      boolean selected = candidate.name().equals(proposition.selectedType());
      for (KeywordMatch match : candidate.keywordMatches()) {
        String candidateKey = candidate.name() + ":" + match.keyword();
        for (TextPosition position : match.positions()) {
          for (Rectangle rectangle : text.rectanglesOf(position)) {
            highlights.add(Highlight.type(position.page(), rectangle, candidateKey, selected));
          }
        }
      }
    }
    for (GenreSelection selection : proposition.tagSelections()) {
      String color = definitions.genreById(selection.genreId()).map(Genre::color).orElse(null);
      for (TagCandidate candidate : selection.candidates()) {
        boolean selected = candidate.id().equals(selection.selectedValue());
        for (TextPosition position : candidate.positions()) {
          for (Rectangle rectangle : text.rectanglesOf(position)) {
            highlights.add(Highlight.tag(position.page(), rectangle, selection.genreId(), color, candidate.id(), selected));
          }
        }
      }
    }
    for (DetectedDate date : proposition.dateCandidates()) {
      boolean selected = date.date().equals(proposition.selectedDate());
      String candidateKey = date.position().page() + ":" + date.position().wordStart() + ":" + date.position().wordEnd();
      for (Rectangle rectangle : text.rectanglesOf(date.position())) {
        highlights.add(Highlight.date(date.position().page(), rectangle, date.date(), candidateKey, selected));
      }
    }
    return highlights;
  }

  /** A hand-edit error on the definitions files, if any (analyse-fonctionnelle.md 9.3). */
  public String lastDefinitionsError() {
    return definitionsStore.lastReloadError();
  }

  /** Saves the type chosen or typed in the review, creating it if it is a new name. */
  public Proposition chooseType(String sha256, String typeInput) throws IOException {
    String trimmed = typeInput == null ? "" : typeInput.trim();
    String resolvedType = trimmed.isEmpty() ? null : resolveOrCreateType(trimmed);

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(new UserChoices(resolvedType, current.ruleId(), current.date(), current.tagChoices())));

    return propositionFor(sha256);
  }

  /** Saves the rule chosen among the candidates, or clears the choice when {@code ruleId} is blank. */
  public Proposition chooseRule(String sha256, String ruleId) {
    String trimmed = ruleId == null ? "" : ruleId.trim();
    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(
            new UserChoices(current.type(), trimmed.isEmpty() ? null : trimmed, current.date(), current.tagChoices())));

    return propositionFor(sha256);
  }

  /** Saves the date chosen among the candidates or typed by hand, or clears the choice when {@code dateInput} is blank. */
  public Proposition chooseDate(String sha256, String dateInput) {
    String trimmed = dateInput == null ? "" : dateInput.trim();
    LocalDate date = trimmed.isEmpty() ? null : LocalDate.parse(trimmed);
    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(new UserChoices(current.type(), current.ruleId(), date, current.tagChoices())));

    return propositionFor(sha256);
  }

  /**
   * Saves the tag chosen or typed for a genre: resolved by name against the genre's active tags,
   * else kept as free text, or cleared when {@code valueInput} is blank.
   */
  public Proposition chooseTag(String sha256, String genreId, String valueInput) {
    String trimmed = valueInput == null ? "" : valueInput.trim();
    String resolvedValue = trimmed.isEmpty() ? null : resolveTagByName(genreId, trimmed);

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    Map<String, String> updatedChoices = new HashMap<>(current.tagChoices());
    if (resolvedValue == null) {
      updatedChoices.remove(genreId);
    } else {
      updatedChoices.put(genreId, resolvedValue);
    }
    analysisStore.save(
        analysis.withUserChoices(new UserChoices(current.type(), current.ruleId(), current.date(), updatedChoices)));

    return propositionFor(sha256);
  }

  private String resolveTagByName(String genreId, String typedName) {
    return definitionsStore.current().activeTags().stream()
        .filter(tag -> tag.genreId().equals(genreId))
        .filter(tag -> tag.name().equalsIgnoreCase(typedName))
        .findFirst()
        .map(Tag::id)
        .orElse(typedName);
  }

  /** Creates a tag for the given genre from the value typed in the review, and selects it. */
  public Proposition createTag(
      String sha256, String genreId, String tagName, String searchValuesInput, boolean searchValuesMatchAny)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    if (definitions.genreById(genreId).isEmpty()) {
      throw new IllegalStateException("Unknown genre " + genreId);
    }
    Tag newTag =
        new Tag(Slugifier.slugify(tagName), tagName, genreId, parseContains(searchValuesInput, searchValuesMatchAny), true);
    List<Tag> updatedTags = new ArrayList<>(definitions.tags());
    updatedTags.add(newTag);
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, definitions.types(), definitions.rules(), definitions.genres(), updatedTags));
    usageStore.recordCreation(newTag.id(), Instant.now(clock));

    return chooseTag(sha256, genreId, newTag.id());
  }

  /** Creates a type with its keywords from the review's dialog, and selects it for this document. */
  public Proposition createType(String sha256, String typeName, String keywordsInput) throws IOException {
    resolveOrCreateType(typeName, parseIdList(keywordsInput));
    return chooseType(sha256, typeName);
  }

  /** Whether a draft rule's "contient" condition matches this document and how many others in the inbox. */
  public RuleTestResult testRule(String sha256, String containsInput, boolean containsMatchAny) {
    ContainsExpression contains = parseOptionalContains(containsInput, containsMatchAny);

    boolean matchesCurrent =
        analysisStore
            .find(sha256)
            .map(Analysis::extractedText)
            .map(text -> contains == null || contains.matches(PhraseMatcher.pad(text.normalizedText())))
            .orElse(false);

    // Without a selected type yet, there is no "other documents of the same type" group to count.
    String typeName = propositionFor(sha256).selectedType();
    long otherMatches =
        typeName == null
            ? 0
            : analysisStore.findAll().stream()
                .filter(a -> a.status() == Analysis.Status.EXTRACTED && !a.sha256().equals(sha256))
                .filter(a -> typeName.equals(typeNameOf(a, definitionsStore.current())))
                .filter(a -> contains == null || contains.matches(PhraseMatcher.pad(a.extractedText().normalizedText())))
                .count();

    return new RuleTestResult(matchesCurrent, (int) otherMatches);
  }

  /** Creates a rule with the chosen type, prefilled with the document's own type when it has one, and selects it for this document. */
  public Proposition createRule(
      String sha256,
      String ruleName,
      String typeId,
      String containsInput,
      boolean containsMatchAny,
      String path,
      String fileNameInput,
      String preferredDateLabelInput,
      List<String> requestedGenreIds)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    Type type = definitions.typeById(typeId).orElseThrow(() -> new IllegalArgumentException("Unknown type " + typeId));

    Rule newRule =
        new Rule(
            Slugifier.slugify(ruleName),
            ruleName,
            typeId,
            parseOptionalContains(containsInput, containsMatchAny),
            path,
            blankToNull(fileNameInput),
            blankToNull(preferredDateLabelInput),
            requestedGenreIds == null ? List.of() : requestedGenreIds,
            true);
    List<Rule> updatedRules = new ArrayList<>(definitions.rules());
    updatedRules.add(newRule);
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, definitions.types(), updatedRules, definitions.genres(), definitions.tags()));
    usageStore.recordCreation(newRule.id(), Instant.now(clock));

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(new UserChoices(type.name(), newRule.id(), current.date(), current.tagChoices())));

    return propositionFor(sha256);
  }

  /** Updates an existing rule from the review's edit dialog; its type can change, and the document follows. */
  public Proposition updateRule(
      String sha256,
      String ruleId,
      String ruleName,
      String typeId,
      String containsInput,
      boolean containsMatchAny,
      String path,
      String fileNameInput,
      String preferredDateLabelInput,
      List<String> requestedGenreIds)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    Rule existing = definitions.ruleById(ruleId).orElseThrow(() -> new NoSuchElementException("No rule " + ruleId));
    Type type = definitions.typeById(typeId).orElseThrow(() -> new IllegalArgumentException("Unknown type " + typeId));

    Rule updated =
        new Rule(
            ruleId,
            ruleName,
            typeId,
            parseOptionalContains(containsInput, containsMatchAny),
            path,
            blankToNull(fileNameInput),
            blankToNull(preferredDateLabelInput),
            requestedGenreIds == null ? List.of() : requestedGenreIds,
            existing.active());
    List<Rule> updatedRules = definitions.rules().stream().map(rule -> rule.id().equals(ruleId) ? updated : rule).toList();
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, definitions.types(), updatedRules, definitions.genres(), definitions.tags()));

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(analysis.withUserChoices(new UserChoices(type.name(), ruleId, current.date(), current.tagChoices())));

    return propositionFor(sha256);
  }

  private Analysis analysisOf(String sha256) {
    return analysisStore.find(sha256).orElseThrow(() -> new NoSuchElementException("No analysis for " + sha256));
  }

  private String typeNameOf(Analysis analysis, Definitions definitions) {
    UserChoices choices = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    return Detector.detect(analysis.extractedText(), definitions, choices, LocalDate.now(clock)).selectedType();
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

  private static List<String> parseIdList(String input) {
    if (input == null || input.isBlank()) {
      return List.of();
    }
    return Arrays.stream(input.split(",")).map(String::trim).filter(text -> !text.isEmpty()).toList();
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private String resolveOrCreateType(String typedName) throws IOException {
    return resolveOrCreateType(typedName, List.of());
  }

  private String resolveOrCreateType(String typedName, List<String> keywords) throws IOException {
    Definitions definitions = definitionsStore.current();
    Optional<Type> existing =
        definitions.activeTypes().stream().filter(type -> type.name().equalsIgnoreCase(typedName)).findFirst();
    if (existing.isPresent()) {
      return existing.get().name();
    }
    Type newType = new Type(Slugifier.slugify(typedName), typedName, keywords, true);
    List<Type> updatedTypes = new ArrayList<>(definitions.types());
    updatedTypes.add(newType);
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, updatedTypes, definitions.rules(), definitions.genres(), definitions.tags()));
    usageStore.recordCreation(newType.id(), Instant.now(clock));
    return newType.name();
  }
}
