package be.lafargue.paperwork.web;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.dates.DetectedDate;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.Detector;
import be.lafargue.paperwork.core.detection.CategorySelection;
import be.lafargue.paperwork.core.detection.KeywordMatch;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.RuleCandidate;
import be.lafargue.paperwork.core.detection.TagCandidate;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.naming.NameTemplate;
import be.lafargue.paperwork.core.naming.Ids;
import be.lafargue.paperwork.core.naming.PathTemplate;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.PhraseMatcher;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.TextPosition;
import be.lafargue.paperwork.core.text.Word;
import be.lafargue.paperwork.extraction.TesseractAvailabilityCheck;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import be.lafargue.paperwork.storage.DefinitionsStore;
import be.lafargue.paperwork.storage.Usage;
import be.lafargue.paperwork.storage.UsageStore;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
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
  private final TesseractAvailabilityCheck tesseractAvailabilityCheck;

  public ReviewService(
      AnalysisStore analysisStore,
      DefinitionsStore definitionsStore,
      UsageStore usageStore,
      Clock clock,
      PaperworkProperties properties,
      TesseractAvailabilityCheck tesseractAvailabilityCheck) {
    this.analysisStore = analysisStore;
    this.definitionsStore = definitionsStore;
    this.usageStore = usageStore;
    this.clock = clock;
    this.properties = properties;
    this.tesseractAvailabilityCheck = tesseractAvailabilityCheck;
  }

  public Proposition propositionFor(String sha256) {
    Optional<Analysis> analysis = analysisStore.find(sha256);
    if (analysis.isEmpty()) {
      return Proposition.NONE;
    }
    UserChoices userChoices = Optional.ofNullable(analysis.get().userChoices()).orElse(UserChoices.NONE);
    if (analysis.get().status() != Analysis.Status.EXTRACTED) {
      List<CategorySelection> tagSelections = tagSelectionsWithoutText(userChoices.tagChoices());
      String typeName =
          userChoices.typeId() != null ? definitionsStore.current().typeById(userChoices.typeId()).map(Type::name).orElse(null) : null;
      return new Proposition(
          List.of(),
          typeName,
          List.of(),
          userChoices.ruleId(),
          List.of(),
          userChoices.date(),
          tagSelections,
          List.of(),
          List.of());
    }
    return Detector.detect(analysis.get().extractedText(), definitionsStore.current(), userChoices, LocalDate.now(clock));
  }

  /** Before extraction there is no text to search, but a category already chosen keeps showing its saved value. */
  private List<CategorySelection> tagSelectionsWithoutText(Map<String, String> tagChoices) {
    List<CategorySelection> selections = new ArrayList<>();
    for (Category category : definitionsStore.current().activeCategories()) {
      selections.add(new CategorySelection(category.id(), category.name(), List.of(), tagChoices.get(category.id())));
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

  public List<Category> activeCategories() {
    return definitionsStore.current().activeCategories();
  }

  /** Every category, active or not, for the quick rule dialog's requested-categories combobox. */
  public List<Category> allCategories() {
    return definitionsStore.current().categories();
  }

  /** The active tags of one category, for the "autres tags" group of the review's select (backlog.md tranche 10 follow-up). */
  public List<Tag> activeTagsOfCategory(String categoryId) {
    return definitionsStore.current().activeTags().stream().filter(tag -> tag.categoryId().equals(categoryId)).toList();
  }

  /** The tag actually selected for this category, if any, to prefill its "edit" dialog. */
  public Optional<Tag> selectedTagOf(CategorySelection selection) {
    String value = selection.selectedValue();
    if (value == null) {
      return Optional.empty();
    }
    return definitionsStore.current().tagById(value).filter(tag -> tag.categoryId().equals(selection.categoryId()));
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

  /**
   * The path/name preview for a rule picked by hand (the review's rule search), when it is not
   * already one of the detected candidates - those already carry their own preview via {@link
   * Proposition#selectedRuleCandidate()}. Empty once the rule has been deleted or deactivated since
   * it was picked (Detector.resolveSelectedRule then ignores it and falls back as usual).
   */
  public Optional<RuleCandidate> manualRuleCandidate(Proposition proposition) {
    if (proposition.selectedRuleId() == null || proposition.selectedRuleCandidate().isPresent()) {
      return Optional.empty();
    }
    return definitionsStore.current().ruleById(proposition.selectedRuleId()).filter(Rule::active).map(rule -> previewOf(rule, proposition));
  }

  /**
   * Active rules whose name matches {@code query} (analyse-fonctionnelle.md 4, normalized text),
   * excluding those already shown as a detected candidate, for the review's rule search combobox.
   * Ranked by use count then name, capped at 20 - a type-ahead, not an exhaustive list.
   */
  public List<RuleCandidate> searchRules(Proposition proposition, String query) {
    String normalizedQuery = PhraseMatcher.normalizePhrase(query == null ? "" : query);
    Set<String> candidateIds = proposition.ruleCandidates().stream().map(RuleCandidate::id).collect(Collectors.toSet());
    return definitionsStore.current().activeRules().stream()
        .filter(rule -> !candidateIds.contains(rule.id()))
        .filter(rule -> normalizedQuery.isEmpty() || PhraseMatcher.normalizePhrase(rule.name()).contains(normalizedQuery))
        .sorted(
            Comparator.<Rule>comparingInt(rule -> -usageStore.find(rule.id()).map(Usage::useCount).orElse(0))
                .thenComparing(Rule::name, String.CASE_INSENSITIVE_ORDER))
        .limit(20)
        .map(rule -> previewOf(rule, proposition))
        .toList();
  }

  /**
   * A rule's own path/name preview in the context of this proposition's current type, tags and
   * date, regardless of whether the rule's own conditions (type, "contains", requested categories)
   * are actually satisfied - unlike {@code Detector.matchRules}, this is for a rule picked by hand,
   * which does not need to match anything.
   */
  private RuleCandidate previewOf(Rule rule, Proposition proposition) {
    Definitions definitions = definitionsStore.current();
    Map<String, String> values =
        Detector.templateValues(proposition.selectedType(), proposition.tagSelections(), definitions, proposition.selectedDate());
    Optional<String> selectedTypeId =
        proposition.selectedType() != null ? definitions.typeByName(proposition.selectedType()).map(Type::id) : Optional.empty();
    String pathPreview = PathTemplate.resolve(rule.path(), values);
    String pattern = selectedTypeId.map(rule::fileNamePatternFor).orElse(rule.fileName());
    String fileNamePreview =
        pattern != null
            ? PathTemplate.resolveFileName(pattern, values)
            : NameTemplate.defaultName(proposition.selectedDate(), proposition.selectedType());
    return new RuleCandidate(rule.id(), rule.name(), pathPreview, fileNamePreview);
  }

  /** The tag's name when the selection resolves to an actual tag of its category, otherwise the free text/id as-is, for display in the review. */
  public String tagDisplayValue(CategorySelection selection) {
    String value = selection.selectedValue();
    if (value == null) {
      return null;
    }
    return definitionsStore
        .current()
        .tagById(value)
        .filter(tag -> tag.categoryId().equals(selection.categoryId()))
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
   * The categories the selected rule requests - empty when no rule is selected (nothing narrows which
   * category the review asks for in that case).
   */
  public Set<String> requiredCategoryIds(Proposition proposition) {
    if (proposition.selectedRuleId() == null) {
      return Set.of();
    }
    return definitionsStore
        .current()
        .ruleById(proposition.selectedRuleId())
        .map(rule -> (Set<String>) new HashSet<>(rule.requestedCategories()))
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
        for (TextPosition position : match.positions()) {
          for (Rectangle rectangle : text.rectanglesOf(position)) {
            highlights.add(Highlight.type(position.page(), rectangle, candidate.name(), selected));
          }
        }
      }
    }
    for (CategorySelection selection : proposition.tagSelections()) {
      String color = definitions.categoryById(selection.categoryId()).map(Category::color).orElse(null);
      for (TagCandidate candidate : selection.candidates()) {
        boolean selected = candidate.id().equals(selection.selectedValue());
        for (TextPosition position : candidate.positions()) {
          for (Rectangle rectangle : text.rectanglesOf(position)) {
            highlights.add(Highlight.tag(position.page(), rectangle, selection.categoryId(), color, candidate.id(), selected));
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

  /**
   * The distinct text(s) actually found in the document at these positions, for a candidate's own
   * highlight-toggle tooltip (analyse-fonctionnelle.md 6.2) - the real surface occurrence, not the
   * configured keyword/tag name, which can differ (case, accents, an alternate search value).
   */
  public String detectedTextOf(String sha256, List<TextPosition> positions) {
    return analysisStore
        .find(sha256)
        .map(Analysis::extractedText)
        .map(text -> positions.stream().map(text::textOf).distinct().collect(Collectors.joining(", ")))
        .orElse("");
  }

  /** One highlight's kind, toggle key and default visibility - same semantics as {@link Highlight}, word-indexed instead of rectangle-based. */
  private record Mark(String kind, String candidateKey, boolean visibleByDefault) {}

  /**
   * The same candidates as {@link #highlightsFor} (same {@code kind}/{@code candidateKey}, so the
   * same badge click toggles both), but as text segments for the "Texte extrait" tab instead of
   * rectangles for the image/PDF overlay - no per-category color there (analyse-fonctionnelle.md
   * 6.2 only asks for the detected words, not color fidelity with the image view).
   */
  public List<HighlightedPageText> textHighlightsFor(String sha256) {
    Optional<Analysis> analysis = analysisStore.find(sha256);
    if (analysis.isEmpty() || analysis.get().status() != Analysis.Status.EXTRACTED) {
      return List.of();
    }
    ExtractedText text = analysis.get().extractedText();
    Proposition proposition = propositionFor(sha256);

    Map<Integer, Map<Integer, Mark>> marksByPage = new HashMap<>();
    for (TypeCandidate candidate : proposition.typeCandidates()) {
      boolean selected = candidate.name().equals(proposition.selectedType());
      Mark mark = new Mark("type", candidate.name(), selected);
      for (KeywordMatch match : candidate.keywordMatches()) {
        match.positions().forEach(position -> markRange(marksByPage, position, mark));
      }
    }
    for (CategorySelection selection : proposition.tagSelections()) {
      for (TagCandidate candidate : selection.candidates()) {
        boolean selected = candidate.id().equals(selection.selectedValue());
        Mark mark = new Mark("tag", candidate.id(), selected);
        candidate.positions().forEach(position -> markRange(marksByPage, position, mark));
      }
    }
    for (DetectedDate date : proposition.dateCandidates()) {
      boolean selected = date.date().equals(proposition.selectedDate());
      String candidateKey = date.position().page() + ":" + date.position().wordStart() + ":" + date.position().wordEnd();
      markRange(marksByPage, date.position(), new Mark("date", candidateKey, selected));
    }

    return text.pages().stream()
        .map(page -> new HighlightedPageText(page.number(), segmentsOf(page, marksByPage.getOrDefault(page.number(), Map.of()))))
        .toList();
  }

  /** Marks every word of {@code position} with {@code mark} - a word already marked (an earlier, overlapping match) keeps its first mark. */
  private static void markRange(Map<Integer, Map<Integer, Mark>> marksByPage, TextPosition position, Mark mark) {
    Map<Integer, Mark> marks = marksByPage.computeIfAbsent(position.page(), p -> new HashMap<>());
    for (int wordIndex = position.wordStart(); wordIndex <= position.wordEnd(); wordIndex++) {
      marks.putIfAbsent(wordIndex, mark);
    }
  }

  /** Groups a page's words into plain/highlighted runs, a space ahead of every segment but the page's first. */
  private static List<TextSegment> segmentsOf(Page page, Map<Integer, Mark> marks) {
    List<TextSegment> segments = new ArrayList<>();
    List<Word> words = page.words();
    int index = 0;
    while (index < words.size()) {
      Mark mark = marks.get(index);
      int start = index;
      while (index < words.size() && Objects.equals(marks.get(index), mark)) {
        index++;
      }
      String prefix = segments.isEmpty() ? "" : " ";
      String segmentText = prefix + words.subList(start, index).stream().map(Word::text).collect(Collectors.joining(" "));
      segments.add(
          mark == null
              ? new TextSegment(segmentText, null, null, false)
              : new TextSegment(segmentText, mark.kind(), mark.candidateKey(), mark.visibleByDefault()));
    }
    return segments;
  }

  /** A hand-edit error on the definitions files, if any (analyse-fonctionnelle.md 9.3). */
  public String lastDefinitionsError() {
    return definitionsStore.lastReloadError();
  }

  /** Whether Tesseract responds and has the configured languages installed (architecture.md 7). */
  public TesseractAvailabilityCheck.Status tesseractStatus() {
    return tesseractAvailabilityCheck.current();
  }

  /** Forces an immediate Tesseract check instead of waiting for the next periodic one. */
  public void recheckTesseract() {
    tesseractAvailabilityCheck.recheckNow();
  }

  /** Saves the type chosen or typed in the review, creating it if it is a new name. */
  public Proposition chooseType(String sha256, String typeInput) throws IOException {
    String trimmed = typeInput == null ? "" : typeInput.trim();
    String resolvedTypeId = trimmed.isEmpty() ? null : resolveOrCreateType(trimmed);

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(
            new UserChoices(
                resolvedTypeId,
                current.ruleId(),
                current.date(),
                current.tagChoices(),
                current.manualRuleId(),
                current.ruleExplicitlyCleared())));

    return propositionFor(sha256);
  }

  /**
   * Saves the rule chosen among the candidates; a blank {@code ruleId} is remembered as an
   * explicit refusal ({@code ruleExplicitlyCleared}), the only way to decline a sole detected
   * candidate (Detector.resolveSelectedRule would otherwise silently reselect it) - the review no
   * longer has its own "Aucune" item among the candidates, the combobox's "show-clear" is what
   * posts blank nowadays ({@link #chooseManualRule}), but this stays just as correct if ever
   * called that way again. Either way, clears any rule picked by hand instead (the review's rule
   * search): the two are mutually exclusive, and picking a candidate is always the more explicit,
   * more recent choice.
   */
  public Proposition chooseRule(String sha256, String ruleId) {
    String trimmed = ruleId == null ? "" : ruleId.trim();
    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(
            new UserChoices(
                current.typeId(), trimmed.isEmpty() ? null : trimmed, current.date(), current.tagChoices(), null, trimmed.isEmpty())));

    return propositionFor(sha256);
  }

  /**
   * Saves a rule picked by hand in the review's rule search - and, either way, clears any
   * candidate choice instead, for the same reason as {@link #chooseRule}. The combobox's own
   * "show-clear" is the review's only way to explicitly land on "no rule" (there is no separate
   * "Aucune" item among the candidates): a blank {@code manualRuleId} is therefore remembered the
   * same way {@link #chooseRule}'s own "Aucune" is - the only way to decline a sole remaining
   * candidate, which would otherwise be silently reselected.
   */
  public Proposition chooseManualRule(String sha256, String manualRuleId) {
    String trimmed = manualRuleId == null ? "" : manualRuleId.trim();
    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(
            new UserChoices(
                current.typeId(), null, current.date(), current.tagChoices(), trimmed.isEmpty() ? null : trimmed, trimmed.isEmpty())));

    return propositionFor(sha256);
  }

  /** Saves the date chosen among the candidates or typed by hand, or clears the choice when {@code dateInput} is blank. */
  public Proposition chooseDate(String sha256, String dateInput) {
    String trimmed = dateInput == null ? "" : dateInput.trim();
    LocalDate date = trimmed.isEmpty() ? null : LocalDate.parse(trimmed);
    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(
            new UserChoices(
                current.typeId(), current.ruleId(), date, current.tagChoices(), current.manualRuleId(), current.ruleExplicitlyCleared())));

    return propositionFor(sha256);
  }

  /**
   * Saves the tag chosen or typed for a category: resolved by name against the category's active tags,
   * else kept as free text, or cleared when {@code valueInput} is blank.
   */
  public Proposition chooseTag(String sha256, String categoryId, String valueInput) {
    String trimmed = valueInput == null ? "" : valueInput.trim();
    String resolvedValue = trimmed.isEmpty() ? null : resolveTagByName(categoryId, trimmed);

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    Map<String, String> updatedChoices = new HashMap<>(current.tagChoices());
    if (resolvedValue == null) {
      updatedChoices.remove(categoryId);
    } else {
      updatedChoices.put(categoryId, resolvedValue);
    }
    analysisStore.save(
        analysis.withUserChoices(
            new UserChoices(
                current.typeId(),
                current.ruleId(),
                current.date(),
                updatedChoices,
                current.manualRuleId(),
                current.ruleExplicitlyCleared())));

    return propositionFor(sha256);
  }

  private String resolveTagByName(String categoryId, String typedName) {
    return definitionsStore.current().activeTags().stream()
        .filter(tag -> tag.categoryId().equals(categoryId))
        .filter(tag -> tag.name().equalsIgnoreCase(typedName))
        .findFirst()
        .map(Tag::id)
        .orElse(typedName);
  }

  /** Creates a tag for the given category from the value typed in the review, and selects it. */
  public Proposition createTag(
      String sha256, String categoryId, String tagName, String searchValuesInput, boolean searchValuesMatchAny)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    if (definitions.categoryById(categoryId).isEmpty()) {
      throw new IllegalStateException("Unknown category " + categoryId);
    }
    Tag newTag =
        new Tag(Ids.fresh(), tagName, categoryId, parseContains(searchValuesInput, searchValuesMatchAny), true);
    List<Tag> updatedTags = new ArrayList<>(definitions.tags());
    updatedTags.add(newTag);
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, definitions.types(), definitions.rules(), definitions.categories(), updatedTags));
    usageStore.recordCreation(newTag.id(), Instant.now(clock));

    return chooseTag(sha256, categoryId, newTag.id());
  }

  /** Creates a type with its keywords from the review's dialog, and selects it for this document. */
  public Proposition createType(String sha256, String typeName, String keywordsInput) throws IOException {
    resolveOrCreateType(typeName, parseIdList(keywordsInput));
    return chooseType(sha256, typeName);
  }

  /** Creates a rule with the chosen type, prefilled with the document's own type when it has one, and selects it for this document. */
  public Proposition createRule(
      String sha256,
      String ruleName,
      List<String> typeIds,
      String containsInput,
      boolean containsMatchAny,
      String path,
      String fileNameInput,
      String preferredDateLabelInput,
      List<String> requestedCategoryIds)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    Type type = firstKnownType(definitions, typeIds);

    Rule newRule =
        new Rule(
            Ids.fresh(),
            ruleName,
            typeIds,
            parseOptionalContains(containsInput, containsMatchAny),
            path,
            blankToNull(fileNameInput),
            Map.of(),
            blankToNull(preferredDateLabelInput),
            requestedCategoryIds == null ? List.of() : requestedCategoryIds,
            true);
    List<Rule> updatedRules = new ArrayList<>(definitions.rules());
    updatedRules.add(newRule);
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, definitions.types(), updatedRules, definitions.categories(), definitions.tags()));
    usageStore.recordCreation(newRule.id(), Instant.now(clock));

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(new UserChoices(type.id(), newRule.id(), current.date(), current.tagChoices())));

    return propositionFor(sha256);
  }

  /** Updates an existing rule from the review's edit dialog; its type can change, and the document follows. */
  public Proposition updateRule(
      String sha256,
      String ruleId,
      String ruleName,
      List<String> typeIds,
      String containsInput,
      boolean containsMatchAny,
      String path,
      String fileNameInput,
      String preferredDateLabelInput,
      List<String> requestedCategoryIds)
      throws IOException {
    Definitions definitions = definitionsStore.current();
    Rule existing = definitions.ruleById(ruleId).orElseThrow(() -> new NoSuchElementException("No rule " + ruleId));
    Type type = firstKnownType(definitions, typeIds);

    Rule updated =
        new Rule(
            ruleId,
            ruleName,
            typeIds,
            parseOptionalContains(containsInput, containsMatchAny),
            path,
            blankToNull(fileNameInput),
            Map.of(),
            blankToNull(preferredDateLabelInput),
            requestedCategoryIds == null ? List.of() : requestedCategoryIds,
            existing.active());
    List<Rule> updatedRules = definitions.rules().stream().map(rule -> rule.id().equals(ruleId) ? updated : rule).toList();
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, definitions.types(), updatedRules, definitions.categories(), definitions.tags()));

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(analysis.withUserChoices(new UserChoices(type.id(), ruleId, current.date(), current.tagChoices())));

    return propositionFor(sha256);
  }

  private Analysis analysisOf(String sha256) {
    return analysisStore.find(sha256).orElseThrow(() -> new NoSuchElementException("No analysis for " + sha256));
  }

  /** Validates every typeId and returns the first one, used as the document's selected type. */
  private static Type firstKnownType(Definitions definitions, List<String> typeIds) {
    for (String typeId : typeIds) {
      if (definitions.typeById(typeId).isEmpty()) {
        throw new IllegalArgumentException("Unknown type " + typeId);
      }
    }
    return definitions.typeById(typeIds.get(0)).orElseThrow();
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

  /** Resolves a typed type name to its id, creating the type first if it's new. */
  private String resolveOrCreateType(String typedName) throws IOException {
    return resolveOrCreateType(typedName, List.of());
  }

  private String resolveOrCreateType(String typedName, List<String> keywords) throws IOException {
    Definitions definitions = definitionsStore.current();
    Optional<Type> existing =
        definitions.activeTypes().stream().filter(type -> type.name().equalsIgnoreCase(typedName)).findFirst();
    if (existing.isPresent()) {
      return existing.get().id();
    }
    Type newType = new Type(Ids.fresh(), typedName, keywords, true);
    List<Type> updatedTypes = new ArrayList<>(definitions.types());
    updatedTypes.add(newType);
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, updatedTypes, definitions.rules(), definitions.categories(), definitions.tags()));
    usageStore.recordCreation(newType.id(), Instant.now(clock));
    return newType.id();
  }
}
