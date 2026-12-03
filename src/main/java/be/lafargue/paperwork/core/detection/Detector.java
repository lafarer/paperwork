package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.dates.DateRecognizer;
import be.lafargue.paperwork.core.dates.DetectedDate;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Genre;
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
 * a rule's "tags précis" condition and "demande" (requested genres) depend on them (step 4).
 */
public final class Detector {

  private Detector() {}

  public static Proposition detect(ExtractedText text, Definitions definitions, UserChoices userChoices, LocalDate today) {
    List<TypeCandidate> typeCandidates = matchTypes(text, definitions.activeTypes());
    String selectedType = userChoices.type() != null ? userChoices.type() : preselectType(typeCandidates);

    List<GenreSelection> tagSelections = matchTags(text, definitions, userChoices.tagChoices());
    Set<String> retainedTagIds = retainedTagIds(tagSelections, definitions);

    // A rule's own preferred date label needs the selected rule to pick a date, which needs the
    // rule candidates, which need a date to resolve their own {date}/{annee}/... preview tokens.
    // This provisional date (ignoring any rule's label) breaks that cycle for the preview; the
    // final selectedDate below, computed once the rule is actually known, is the one that counts.
    List<DetectedDate> dateCandidates = DateRecognizer.findAll(text.pages(), today);
    LocalDate provisionalDate = userChoices.date() != null ? userChoices.date() : preselectDate(dateCandidates, null);

    List<RuleCandidate> ruleCandidates =
        matchRules(text, definitions, selectedType, retainedTagIds, tagSelections, provisionalDate);
    String selectedRuleId = resolveSelectedRule(ruleCandidates, userChoices.ruleId());
    Optional<Rule> selectedRule = selectedRuleId != null ? definitions.ruleById(selectedRuleId) : Optional.empty();

    LocalDate selectedDate =
        userChoices.date() != null ? userChoices.date() : preselectDate(dateCandidates, selectedRule.orElse(null));

    List<String> missingRequestedGenreNames = missingRequestedGenreNames(selectedRule.orElse(null), definitions, tagSelections);

    return new Proposition(
        typeCandidates,
        selectedType,
        ruleCandidates,
        selectedRuleId,
        dateCandidates,
        selectedDate,
        tagSelections,
        missingRequestedGenreNames);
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

  /** One tag found per genre is retained automatically; several leaves none retained until the user chooses. */
  private static List<GenreSelection> matchTags(ExtractedText text, Definitions definitions, Map<String, String> tagChoices) {
    String paddedText = PhraseMatcher.pad(text.normalizedText());
    List<GenreSelection> selections = new ArrayList<>();
    for (Genre genre : definitions.activeGenres()) {
      List<TagCandidate> candidates = new ArrayList<>();
      for (Tag tag : definitions.activeTags()) {
        if (!tag.genreId().equals(genre.id())) {
          continue;
        }
        Optional<List<String>> matchedAlternative = tag.searchValues().matchingAlternative(paddedText);
        if (matchedAlternative.isPresent()) {
          List<TextPosition> positions =
              matchedAlternative.get().stream().flatMap(value -> text.positionsOf(value).stream()).toList();
          candidates.add(new TagCandidate(tag.id(), tag.name(), positions));
        }
      }
      String saved = tagChoices.get(genre.id());
      String selectedValue = saved != null ? saved : (candidates.size() == 1 ? candidates.get(0).id() : null);
      selections.add(new GenreSelection(genre.id(), genre.name(), candidates, selectedValue));
    }
    return selections;
  }

  /** Only a selection whose value is an actual tag of its own genre counts as a "retained tag" (free text does not). */
  public static Set<String> retainedTagIds(List<GenreSelection> tagSelections, Definitions definitions) {
    Set<String> ids = new HashSet<>();
    for (GenreSelection selection : tagSelections) {
      String value = selection.selectedValue();
      if (value == null) {
        continue;
      }
      definitions
          .tagById(value)
          .filter(tag -> tag.genreId().equals(selection.genreId()))
          .ifPresent(tag -> ids.add(tag.id()));
    }
    return ids;
  }

  private static List<RuleCandidate> matchRules(
      ExtractedText text,
      Definitions definitions,
      String selectedType,
      Set<String> retainedTagIds,
      List<GenreSelection> tagSelections,
      LocalDate previewDate) {
    if (selectedType == null) {
      return List.of();
    }
    Optional<String> selectedTypeId =
        definitions.types().stream().filter(type -> type.name().equals(selectedType)).map(Type::id).findFirst();
    if (selectedTypeId.isEmpty()) {
      return List.of();
    }
    String paddedText = PhraseMatcher.pad(text.normalizedText());
    Map<String, String> previewValues = templateValues(selectedType, tagSelections, definitions, previewDate);

    List<RuleCandidate> candidates = new ArrayList<>();
    for (Rule rule : definitions.activeRules()) {
      if (!rule.typeId().equals(selectedTypeId.get()) || !rule.contains().matches(paddedText)) {
        continue;
      }
      if (!retainedTagIds.containsAll(rule.preciseTags())) {
        continue;
      }
      String pathPreview = PathTemplate.resolve(rule.path(), previewValues);
      String fileNamePreview =
          rule.fileName() != null
              ? PathTemplate.resolve(rule.fileName(), previewValues)
              : NameTemplate.defaultName(previewDate, selectedType);
      candidates.add(new RuleCandidate(rule.id(), rule.name(), pathPreview, fileNamePreview));
    }
    return candidates;
  }

  /**
   * {@code {type}}, one entry per genre whose value is known, keyed by the genre's own name
   * slugified (analyse-fonctionnelle.md 4.3) — a rule always writes {@code {personne}}, never
   * {@code {Personne}}, whatever case or accent the genre was named with — and, when {@code date}
   * is known, the date tokens in their French/English/Dutch spelling.
   */
  public static Map<String, String> templateValues(
      String selectedType, List<GenreSelection> tagSelections, Definitions definitions, LocalDate date) {
    Map<String, String> values = new HashMap<>();
    if (selectedType != null) {
      values.put("type", Slugifier.slugify(selectedType));
    }
    for (GenreSelection selection : tagSelections) {
      String resolved = resolvedValue(selection, definitions);
      if (resolved != null) {
        values.put(Slugifier.slugify(selection.genreName()), Slugifier.slugify(resolved));
      }
    }
    if (date != null) {
      putAll(values, date.toString(), "date", "datum");
      putAll(values, String.valueOf(date.getYear()), "annee", "year", "jaar");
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

  /** The tag's own name when the selection is an actual tag of this genre, otherwise the free text as typed, or {@code null}. */
  private static String resolvedValue(GenreSelection selection, Definitions definitions) {
    String value = selection.selectedValue();
    if (value == null || value.isBlank()) {
      return null;
    }
    return definitions
        .tagById(value)
        .filter(tag -> tag.genreId().equals(selection.genreId()))
        .map(Tag::name)
        .orElse(value);
  }

  /** Honors a saved choice only as long as it is still a valid candidate (the type or tags may have changed since). */
  private static String resolveSelectedRule(List<RuleCandidate> candidates, String savedChoice) {
    if (savedChoice != null && candidates.stream().anyMatch(candidate -> candidate.id().equals(savedChoice))) {
      return savedChoice;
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

  /** A requested genre (analyse-fonctionnelle.md 3.4) whose value is neither a retained tag nor free text is missing. */
  private static List<String> missingRequestedGenreNames(Rule selectedRule, Definitions definitions, List<GenreSelection> tagSelections) {
    if (selectedRule == null || selectedRule.requestedGenres().isEmpty()) {
      return List.of();
    }
    Map<String, GenreSelection> selectionByGenreId =
        tagSelections.stream().collect(Collectors.toMap(GenreSelection::genreId, selection -> selection));
    List<String> missing = new ArrayList<>();
    for (String genreId : selectedRule.requestedGenres()) {
      GenreSelection selection = selectionByGenreId.get(genreId);
      String resolved = selection != null ? resolvedValue(selection, definitions) : null;
      if (resolved == null) {
        definitions.genreById(genreId).ifPresent(genre -> missing.add(genre.name()));
      }
    }
    return missing;
  }
}
