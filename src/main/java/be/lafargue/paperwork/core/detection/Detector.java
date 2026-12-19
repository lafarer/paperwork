package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.dates.DateRecognizer;
import be.lafargue.paperwork.core.dates.DetectedDate;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.naming.NameTemplate;
import be.lafargue.paperwork.core.naming.PathTemplate;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.PhraseMatcher;
import be.lafargue.paperwork.core.text.TextPosition;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Detection (analyse-fonctionnelle.md 5.3): a pure, deterministic function of the extracted text,
 * the current definitions, the user's own choices (which always win over a fresh count) and
 * today's date (architecture.md 4.2). Tags are detected independently of the rule (step 2), since
 * a rule's "demande" (requested categories) depends on them (step 4): among rules otherwise equally
 * matching (same type, same optional "contains"), the ones with a resolved category win over the
 * ones without — a rule alone is never excluded for an unresolved category, it is reported missing
 * instead.
 */
public final class Detector {

  private Detector() {}

  public static Proposition detect(ExtractedText text, Definitions definitions, UserChoices userChoices, LocalDate today) {
    List<TypeCandidate> typeCandidates = matchTypes(text, definitions.activeTypes());
    String selectedType =
        userChoices.typeId() != null
            ? definitions.typeById(userChoices.typeId()).map(Type::name).orElse(null)
            : preselectType(typeCandidates);
    Optional<String> selectedTypeId =
        selectedType != null
            ? definitions.types().stream().filter(type -> type.name().equals(selectedType)).map(Type::id).findFirst()
            : Optional.empty();

    List<CategorySelection> tagSelections = matchTags(text, definitions, userChoices.tagChoices());

    // A rule's own preferred date label needs the selected rule to pick a date, which needs the
    // rule candidates, which need a date to resolve their own {date}/{annee}/... preview tokens.
    // This provisional date (ignoring any rule's label) breaks that cycle for the preview; the
    // final selectedDate below, computed once the rule is actually known, is the one that counts.
    List<DetectedDate> dateCandidates = DateRecognizer.findAll(text.pages(), today);
    LocalDate provisionalDate = userChoices.date() != null ? userChoices.date() : preselectDate(dateCandidates, null);

    List<RuleCandidate> ruleCandidates =
        matchRules(text, definitions.activeRules(), definitions, selectedType, selectedTypeId, tagSelections, provisionalDate);
    String selectedRuleId = resolveSelectedRule(ruleCandidates, userChoices, definitions);
    Optional<Rule> selectedRule = selectedRuleId != null ? definitions.ruleById(selectedRuleId) : Optional.empty();

    LocalDate selectedDate =
        userChoices.date() != null ? userChoices.date() : preselectDate(dateCandidates, selectedRule.orElse(null));

    List<String> missingRequestedCategoryNames =
        missingRequestedCategoryNames(selectedRule.orElse(null), selectedTypeId.orElse(null), definitions, tagSelections);

    // Only worth computing once nothing active matches: otherwise a deactivated rule's own
    // preview is never shown anywhere, so there is nothing to warn the inbox list about.
    List<RuleCandidate> inactiveRuleCandidates =
        ruleCandidates.isEmpty()
            ? matchRules(
                text,
                definitions.rules().stream().filter(rule -> !rule.active()).toList(),
                definitions,
                selectedType,
                selectedTypeId,
                tagSelections,
                provisionalDate)
            : List.of();

    return new Proposition(
        typeCandidates,
        selectedType,
        ruleCandidates,
        selectedRuleId,
        dateCandidates,
        selectedDate,
        tagSelections,
        missingRequestedCategoryNames,
        inactiveRuleCandidates);
  }

  private static List<TypeCandidate> matchTypes(ExtractedText text, List<Type> activeTypes) {
    String paddedText = PhraseMatcher.pad(text.normalizedText());
    List<TypeCandidate> candidates = new ArrayList<>();
    for (Type type : activeTypes) {
      List<KeywordMatch> keywordMatches =
          type.keywords().stream()
              .filter(keyword -> PhraseMatcher.matches(paddedText, keyword))
              .map(keyword -> new KeywordMatch(keyword, text.positionsOf(keyword)))
              .toList();
      if (!keywordMatches.isEmpty()) {
        candidates.add(new TypeCandidate(type.name(), keywordMatches));
      }
    }
    return candidates;
  }

  private static String preselectType(List<TypeCandidate> candidates) {
    if (candidates.isEmpty()) {
      return null;
    }
    int maxCount = candidates.stream().mapToInt(TypeCandidate::matchCount).max().orElseThrow();
    List<TypeCandidate> withMaxCount = candidates.stream().filter(c -> c.matchCount() == maxCount).toList();
    return withMaxCount.size() == 1 ? withMaxCount.get(0).name() : null;
  }

  /** One tag found per category is retained automatically; several leaves none retained until the user chooses. */
  private static List<CategorySelection> matchTags(ExtractedText text, Definitions definitions, Map<String, String> tagChoices) {
    String paddedText = PhraseMatcher.pad(text.normalizedText());
    List<CategorySelection> selections = new ArrayList<>();
    for (Category category : definitions.activeCategories()) {
      List<TagCandidate> candidates = new ArrayList<>();
      for (Tag tag : definitions.activeTags()) {
        if (!tag.categoryId().equals(category.id())) {
          continue;
        }
        Optional<List<String>> matchedAlternative = tag.searchValues().matchingAlternative(paddedText);
        if (matchedAlternative.isPresent()) {
          List<TextPosition> positions =
              matchedAlternative.get().stream().flatMap(value -> text.positionsOf(value).stream()).toList();
          candidates.add(new TagCandidate(tag.id(), tag.name(), positions));
        }
      }
      String saved = tagChoices.get(category.id());
      String selectedValue = saved != null ? saved : (candidates.size() == 1 ? candidates.get(0).id() : null);
      selections.add(new CategorySelection(category.id(), category.name(), candidates, selectedValue));
    }
    return selections;
  }

  /** Only a selection whose value is an actual tag of its own category counts as a "retained tag" (free text does not). */
  public static Set<String> retainedTagIds(List<CategorySelection> tagSelections, Definitions definitions) {
    Set<String> ids = new HashSet<>();
    for (CategorySelection selection : tagSelections) {
      String value = selection.selectedValue();
      if (value == null) {
        continue;
      }
      definitions
          .tagById(value)
          .filter(tag -> tag.categoryId().equals(selection.categoryId()))
          .ifPresent(tag -> ids.add(tag.id()));
    }
    return ids;
  }

  /** Matches {@code rulePool} (active or inactive rules) against the type, text and resolved categories. */
  private static List<RuleCandidate> matchRules(
      ExtractedText text,
      List<Rule> rulePool,
      Definitions definitions,
      String selectedType,
      Optional<String> selectedTypeId,
      List<CategorySelection> tagSelections,
      LocalDate previewDate) {
    if (selectedType == null || selectedTypeId.isEmpty()) {
      return List.of();
    }
    String paddedText = PhraseMatcher.pad(text.normalizedText());
    Map<String, String> previewValues = templateValues(selectedType, tagSelections, definitions, previewDate);
    Map<String, CategorySelection> selectionByCategoryId = selectionByCategoryId(tagSelections);

    List<Rule> typeAndTextMatches =
        rulePool.stream()
            .filter(rule -> rule.typeIds().contains(selectedTypeId.get()))
            .filter(rule -> rule.contains() == null || rule.contains().matches(paddedText))
            .toList();
    boolean anyCategoriesResolved =
        typeAndTextMatches.stream()
            .anyMatch(rule -> requestedCategoriesResolved(rule, selectedTypeId.get(), selectionByCategoryId, definitions));
    List<Rule> matchingRules =
        anyCategoriesResolved
            ? typeAndTextMatches.stream()
                .filter(rule -> requestedCategoriesResolved(rule, selectedTypeId.get(), selectionByCategoryId, definitions))
                .toList()
            : typeAndTextMatches;

    List<RuleCandidate> candidates = new ArrayList<>();
    for (Rule rule : matchingRules) {
      String pathPreview = PathTemplate.resolve(rule.path(), previewValues);
      String pattern = rule.fileNamePatternFor(selectedTypeId.get());
      String fileNamePreview =
          pattern != null
              ? PathTemplate.resolveFileName(pattern, previewValues)
              : NameTemplate.defaultName(previewDate, selectedType);
      candidates.add(new RuleCandidate(rule.id(), rule.name(), pathPreview, fileNamePreview));
    }
    return candidates;
  }

  /**
   * {@code {type}}, one entry per category whose value is known, keyed by the category's own name
   * slugified (analyse-fonctionnelle.md 4.3) — a rule always writes {@code {personne}}, never
   * {@code {Personne}}, whatever case or accent the category was named with — and, when {@code date}
   * is known, the date tokens in their French/English/Dutch spelling.
   */
  public static Map<String, String> templateValues(
      String selectedType, List<CategorySelection> tagSelections, Definitions definitions, LocalDate date) {
    Map<String, String> values = new HashMap<>();
    if (selectedType != null) {
      values.put("type", Slugifier.slugify(selectedType));
    }
    for (CategorySelection selection : tagSelections) {
      String resolved = resolvedValue(selection, definitions);
      if (resolved != null) {
        values.put(Slugifier.slugify(selection.categoryName()), Slugifier.slugify(resolved));
      }
    }
    if (date != null) {
      putAll(values, date.toString(), "date", "datum");
      putAll(values, String.valueOf(date.getYear()), "annee", "year", "jaar");
      putAll(values, String.valueOf(date.getYear() - 1), "annee-1", "year-1", "jaar-1");
      putAll(values, String.valueOf(date.getYear() + 1), "annee+1", "year+1", "jaar+1");
      putAll(values, String.format("%02d", date.getMonthValue()), "mois", "month", "maand");
      putAll(values, String.format("%02d", date.getDayOfMonth()), "jour", "day", "dag");
    }
    return values;
  }

  private static void putAll(Map<String, String> values, String value, String... tokens) {
    for (String token : tokens) {
      values.put(token, value);
    }
  }

  /** The tag's own name when the selection is an actual tag of this category, otherwise the free text as typed, or {@code null}. */
  private static String resolvedValue(CategorySelection selection, Definitions definitions) {
    String value = selection.selectedValue();
    if (value == null || value.isBlank()) {
      return null;
    }
    return definitions
        .tagById(value)
        .filter(tag -> tag.categoryId().equals(selection.categoryId()))
        .map(Tag::name)
        .orElse(value);
  }

  /**
   * A rule picked by hand in the review's rule search ({@code manualRuleId}) always wins, as long
   * as it still exists and is active - unlike a candidate's own {@code ruleId}, it is never
   * reassessed against the current type or tags (that is the point of picking one by hand: none of
   * them had to match in the first place). Failing that, a saved candidate choice only wins while
   * still a valid candidate (the type or tags may have changed since) - and failing that, an
   * explicit "Aucune" ({@code ruleExplicitlyCleared}) blocks the usual single-candidate
   * preselection below, the only way otherwise to decline a sole detected candidate.
   */
  private static String resolveSelectedRule(List<RuleCandidate> candidates, UserChoices userChoices, Definitions definitions) {
    String manualChoice = userChoices.manualRuleId();
    if (manualChoice != null && definitions.ruleById(manualChoice).filter(Rule::active).isPresent()) {
      return manualChoice;
    }
    String savedChoice = userChoices.ruleId();
    if (savedChoice != null && candidates.stream().anyMatch(candidate -> candidate.id().equals(savedChoice))) {
      return savedChoice;
    }
    if (userChoices.ruleExplicitlyCleared()) {
      return null; // The candidates' own "Aucune" - never re-silently-preselect a sole candidate.
    }
    return candidates.size() == 1 ? candidates.get(0).id() : null;
  }

  /**
   * The date whose label matches the selected rule's preferred label; failing that, one whose
   * label looks like an issuance date; failing that, the first date of the document
   * (analyse-fonctionnelle.md 7).
   */
  private static LocalDate preselectDate(List<DetectedDate> candidates, Rule selectedRule) {
    if (candidates.isEmpty()) {
      return null;
    }
    if (selectedRule != null && selectedRule.preferredDateLabel() != null) {
      String preferred = PhraseMatcher.normalizePhrase(selectedRule.preferredDateLabel());
      Optional<DetectedDate> byPreferredLabel =
          candidates.stream()
              .filter(candidate -> PhraseMatcher.normalizePhrase(candidate.label()).equals(preferred))
              .findFirst();
      if (byPreferredLabel.isPresent()) {
        return byPreferredLabel.get().date();
      }
    }
    Optional<DetectedDate> issuanceLike = candidates.stream().filter(Detector::looksLikeAnIssuanceDate).findFirst();
    if (issuanceLike.isPresent()) {
      return issuanceLike.get().date();
    }
    return candidates.get(0).date();
  }

  private static boolean looksLikeAnIssuanceDate(DetectedDate candidate) {
    String label = PhraseMatcher.normalizePhrase(candidate.label());
    return label.equals("date") || label.endsWith(" le") || label.contains("emission") || label.contains("emis");
  }

  /** A requested category (analyse-fonctionnelle.md 3.4) whose value is neither a retained tag nor free text is missing. */
  private static List<String> missingRequestedCategoryNames(
      Rule selectedRule, String selectedTypeId, Definitions definitions, List<CategorySelection> tagSelections) {
    if (selectedRule == null || selectedTypeId == null || selectedRule.requestedCategories().isEmpty()) {
      return List.of();
    }
    Map<String, CategorySelection> selectionByCategoryId = selectionByCategoryId(tagSelections);
    List<String> missing = new ArrayList<>();
    for (String categoryId : requiredCategoryIdsFor(selectedRule, selectedTypeId, definitions)) {
      CategorySelection selection = selectionByCategoryId.get(categoryId);
      String resolved = selection != null ? resolvedValue(selection, definitions) : null;
      if (resolved == null) {
        definitions.categoryById(categoryId).ifPresent(category -> missing.add(category.name()));
      }
    }
    return missing;
  }

  /**
   * Whether every category a rule requests (analyse-fonctionnelle.md 3.4) has a resolved value. Used
   * to break a tie between rules that otherwise equally match (same type, same "contains"): among
   * those, the ones with a resolved category win over the ones without. A rule alone is never
   * excluded by this — see {@code matchRules}.
   */
  private static boolean requestedCategoriesResolved(
      Rule rule, String selectedTypeId, Map<String, CategorySelection> selectionByCategoryId, Definitions definitions) {
    for (String categoryId : requiredCategoryIdsFor(rule, selectedTypeId, definitions)) {
      CategorySelection selection = selectionByCategoryId.get(categoryId);
      if (selection == null || resolvedValue(selection, definitions) == null) {
        return false;
      }
    }
    return true;
  }

  /**
   * Of a rule's requested categories, only those whose {@code {token}} actually appears in the
   * path or in the file name pattern for {@code selectedTypeId} (two typeIds of the same rule can
   * use different categories in their own {@code fileNameByType} override - analyse-fonctionnelle.md
   * 3.4): a category requested for another type is neither missing nor required for this one.
   */
  private static Set<String> requiredCategoryIdsFor(Rule rule, String selectedTypeId, Definitions definitions) {
    Set<String> usedTokens = new HashSet<>(PathTemplate.tokensIn(rule.path()));
    String fileNamePattern = rule.fileNamePatternFor(selectedTypeId);
    if (fileNamePattern != null) {
      usedTokens.addAll(PathTemplate.tokensIn(fileNamePattern));
    }
    Set<String> required = new HashSet<>();
    for (String categoryId : rule.requestedCategories()) {
      definitions
          .categoryById(categoryId)
          .filter(category -> usedTokens.contains(Slugifier.slugify(category.name())))
          .ifPresent(category -> required.add(categoryId));
    }
    return required;
  }

  private static Map<String, CategorySelection> selectionByCategoryId(List<CategorySelection> tagSelections) {
    return tagSelections.stream().collect(Collectors.toMap(CategorySelection::categoryId, selection -> selection));
  }
}
