package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.Detector;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import be.lafargue.paperwork.storage.DefinitionsStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Computes the review's type proposition and records the user's choice (analyse-fonctionnelle.md
 * 5.3, 5.4, 6.2; backlog.md tranche 4). A choice is saved as soon as it is made, independently of
 * validating, so it is never lost to a later recalculation.
 */
@Component
public class ReviewService {

  private final AnalysisStore analysisStore;
  private final DefinitionsStore definitionsStore;

  public ReviewService(AnalysisStore analysisStore, DefinitionsStore definitionsStore) {
    this.analysisStore = analysisStore;
    this.definitionsStore = definitionsStore;
  }

  public Proposition propositionFor(String sha256) {
    Optional<Analysis> analysis = analysisStore.find(sha256);
    if (analysis.isEmpty()) {
      return Proposition.NONE;
    }
    UserChoices userChoices = Optional.ofNullable(analysis.get().userChoices()).orElse(UserChoices.NONE);
    if (analysis.get().status() != Analysis.Status.EXTRACTED) {
      return new Proposition(List.of(), userChoices.type());
    }
    return Detector.detect(analysis.get().extractedText(), definitionsStore.current(), userChoices);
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

    Analysis analysis =
        analysisStore.find(sha256).orElseThrow(() -> new NoSuchElementException("No analysis for " + sha256));
    analysisStore.save(analysis.withUserChoices(new UserChoices(resolvedType)));

    return propositionFor(sha256);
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
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, updatedTypes));
    return newType.name();
  }
}
