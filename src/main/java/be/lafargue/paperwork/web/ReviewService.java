package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.Detector;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.core.text.PhraseMatcher;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import be.lafargue.paperwork.storage.DefinitionsStore;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Computes the review's proposition and records the user's choices (analyse-fonctionnelle.md 5.3,
 * 5.4, 6.2; backlog.md tranches 4, 5, 6). A choice is saved as soon as it is made, independently of
 * validating, so it is never lost to a later recalculation.
 */
@Component
public class ReviewService {

  private final AnalysisStore analysisStore;
  private final DefinitionsStore definitionsStore;
  private final Clock clock;

  public ReviewService(AnalysisStore analysisStore, DefinitionsStore definitionsStore, Clock clock) {
    this.analysisStore = analysisStore;
    this.definitionsStore = definitionsStore;
    this.clock = clock;
  }

  public Proposition propositionFor(String sha256) {
    Optional<Analysis> analysis = analysisStore.find(sha256);
    if (analysis.isEmpty()) {
      return Proposition.NONE;
    }
    UserChoices userChoices = Optional.ofNullable(analysis.get().userChoices()).orElse(UserChoices.NONE);
    if (analysis.get().status() != Analysis.Status.EXTRACTED) {
      return new Proposition(List.of(), userChoices.type(), List.of(), userChoices.ruleId(), List.of(), userChoices.date());
    }
    return Detector.detect(analysis.get().extractedText(), definitionsStore.current(), userChoices, LocalDate.now(clock));
  }

  public List<String> activeTypeNames() {
    return definitionsStore.current().activeTypes().stream().map(Type::name).toList();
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
    analysisStore.save(analysis.withUserChoices(new UserChoices(resolvedType, current.ruleId(), current.date())));

    return propositionFor(sha256);
  }

  /** Saves the rule chosen among the candidates, or clears the choice when {@code ruleId} is blank. */
  public Proposition chooseRule(String sha256, String ruleId) {
    String trimmed = ruleId == null ? "" : ruleId.trim();
    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(
        analysis.withUserChoices(new UserChoices(current.type(), trimmed.isEmpty() ? null : trimmed, current.date())));

    return propositionFor(sha256);
  }

  /** Saves the date chosen among the candidates or typed by hand, or clears the choice when {@code dateInput} is blank. */
  public Proposition chooseDate(String sha256, String dateInput) {
    String trimmed = dateInput == null ? "" : dateInput.trim();
    LocalDate date = trimmed.isEmpty() ? null : LocalDate.parse(trimmed);
    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(analysis.withUserChoices(new UserChoices(current.type(), current.ruleId(), date)));

    return propositionFor(sha256);
  }

  /** Whether a draft rule's "contient" condition matches this document and how many others in the inbox. */
  public RuleTestResult testRule(String sha256, String containsInput) {
    String typeName = propositionFor(sha256).selectedType();
    if (typeName == null) {
      return new RuleTestResult(false, 0);
    }
    ContainsExpression contains = parseContains(containsInput);
    Definitions definitions = definitionsStore.current();

    boolean matchesCurrent =
        analysisStore
            .find(sha256)
            .map(Analysis::extractedText)
            .map(text -> contains.matches(PhraseMatcher.pad(text.normalizedText())))
            .orElse(false);

    long otherMatches =
        analysisStore.findAll().stream()
            .filter(a -> a.status() == Analysis.Status.EXTRACTED && !a.sha256().equals(sha256))
            .filter(a -> typeName.equals(typeNameOf(a, definitions)))
            .filter(a -> contains.matches(PhraseMatcher.pad(a.extractedText().normalizedText())))
            .count();

    return new RuleTestResult(matchesCurrent, (int) otherMatches);
  }

  /** Creates a rule prefilled with the document's own type, and selects it for this document. */
  public Proposition createRule(
      String sha256,
      String ruleName,
      String containsInput,
      String path,
      String fileNameInput,
      String preferredDateLabelInput)
      throws IOException {
    String typeName = propositionFor(sha256).selectedType();
    if (typeName == null) {
      throw new IllegalStateException("No type selected yet");
    }
    Definitions definitions = definitionsStore.current();
    String typeId =
        definitions.types().stream()
            .filter(type -> type.name().equals(typeName))
            .map(Type::id)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Unknown type " + typeName));

    Rule newRule =
        new Rule(
            Slugifier.slugify(ruleName),
            ruleName,
            typeId,
            parseContains(containsInput),
            path,
            blankToNull(fileNameInput),
            blankToNull(preferredDateLabelInput),
            true);
    List<Rule> updatedRules = new ArrayList<>(definitions.rules());
    updatedRules.add(newRule);
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, definitions.types(), updatedRules));

    Analysis analysis = analysisOf(sha256);
    UserChoices current = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    analysisStore.save(analysis.withUserChoices(new UserChoices(typeName, newRule.id(), current.date())));

    return propositionFor(sha256);
  }

  private Analysis analysisOf(String sha256) {
    return analysisStore.find(sha256).orElseThrow(() -> new NoSuchElementException("No analysis for " + sha256));
  }

  private String typeNameOf(Analysis analysis, Definitions definitions) {
    UserChoices choices = Optional.ofNullable(analysis.userChoices()).orElse(UserChoices.NONE);
    return Detector.detect(analysis.extractedText(), definitions, choices, LocalDate.now(clock)).selectedType();
  }

  private static ContainsExpression parseContains(String input) {
    List<String> texts = Arrays.stream(input.split(",")).map(String::trim).filter(text -> !text.isEmpty()).toList();
    if (texts.isEmpty()) {
      throw new IllegalArgumentException("At least one text is required");
    }
    return new ContainsExpression(List.of(texts));
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }

  private String resolveOrCreateType(String typedName) throws IOException {
    Definitions definitions = definitionsStore.current();
    Optional<Type> existing =
        definitions.activeTypes().stream().filter(type -> type.name().equalsIgnoreCase(typedName)).findFirst();
    if (existing.isPresent()) {
      return existing.get().name();
    }
    Type newType = new Type(Slugifier.slugify(typedName), typedName, List.of(), true);
    List<Type> updatedTypes = new ArrayList<>(definitions.types());
    updatedTypes.add(newType);
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, updatedTypes, definitions.rules()));
    return newType.name();
  }
}
