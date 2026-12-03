package be.lafargue.paperwork.archiving;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.Detector;
import be.lafargue.paperwork.core.detection.GenreSelection;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.naming.FreeName;
import be.lafargue.paperwork.core.naming.NameTemplate;
import be.lafargue.paperwork.core.naming.PathTemplate;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import be.lafargue.paperwork.storage.DefinitionsStore;
import be.lafargue.paperwork.storage.UsageStore;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Validation (architecture.md 6.4): moves a document from the inbox into the archive, using the
 * path and name of the rule chosen in the review (tranche 5) and the date chosen in the review
 * (tranche 6), with a systematic fallback to {@code PAPERWORK_FALLBACK_PATH} and the default
 * {@code {date}_{type}} name when no rule applies (backlog.md tranche 3, 4). {@code lock}
 * serializes validations so two documents never race for the same free name.
 */
@Slf4j
@Component
public class ArchivingService {

  private final InboxFiles inboxFiles;
  private final InboxScanner inboxScanner;
  private final ArchiveFiles archiveFiles;
  private final AnalysisStore analysisStore;
  private final DefinitionsStore definitionsStore;
  private final UsageStore usageStore;
  private final PaperworkProperties properties;
  private final Clock clock;
  private final Object lock = new Object();

  public ArchivingService(
      InboxFiles inboxFiles,
      InboxScanner inboxScanner,
      ArchiveFiles archiveFiles,
      AnalysisStore analysisStore,
      DefinitionsStore definitionsStore,
      UsageStore usageStore,
      PaperworkProperties properties,
      Clock clock) {
    this.inboxFiles = inboxFiles;
    this.inboxScanner = inboxScanner;
    this.archiveFiles = archiveFiles;
    this.analysisStore = analysisStore;
    this.definitionsStore = definitionsStore;
    this.usageStore = usageStore;
    this.properties = properties;
    this.clock = clock;
  }

  /** Returns the relative path the document was archived under. The review must have a date and every requested value set. */
  public String validate(String relativePath, String sha256) throws IOException {
    Proposition proposition = propositionFor(sha256);
    if (proposition.selectedDate() == null) {
      throw new IllegalStateException("No date selected yet");
    }
    if (!proposition.missingRequestedGenreNames().isEmpty()) {
      throw new IllegalStateException("Missing requested values: " + proposition.missingRequestedGenreNames());
    }
    Target target = targetOf(relativePath, proposition);

    synchronized (lock) {
      String relativeArchivePath = relativeFile(target.folder(), freeName(target), target.extension());

      archiveFiles.createFolders(target.folder());
      Path source = inboxFiles.resolve(relativePath);
      Path archiveTarget = archiveFiles.resolve(relativeArchivePath);
      DocumentMover.move(source, archiveTarget);

      recordUsage(proposition);
      cleanUpAfterMove(relativePath, sha256);
      return relativeArchivePath;
    }
  }

  /** Bumps the use count of the type, the retained tags (and their genres) and the rule, after a successful move (analyse-fonctionnelle.md 6.2, 3.7). */
  private void recordUsage(Proposition proposition) {
    Definitions definitions = definitionsStore.current();
    Set<String> ids = new HashSet<>();
    if (proposition.selectedType() != null) {
      definitions.typeByName(proposition.selectedType()).map(Type::id).ifPresent(ids::add);
    }
    if (proposition.selectedRuleId() != null) {
      ids.add(proposition.selectedRuleId());
    }
    for (String tagId : Detector.retainedTagIds(proposition.tagSelections(), definitions)) {
      ids.add(tagId);
      definitions.tagById(tagId).map(Tag::genreId).ifPresent(ids::add);
    }
    usageStore.recordUsage(ids, Instant.now(clock));
  }

  /**
   * The relative archive path this document would be given right now, without moving anything
   * (backlog.md tranche 9 : aperçu avant la validation groupée). Empty when the review is not
   * complete yet (no date, or a requested value still missing) — the same precondition as {@link
   * #validate}. Not under the archiving lock: a concurrent validation of another document may
   * still change which suffix is actually free by the time of the real validation.
   */
  public Optional<String> preview(String relativePath, String sha256) {
    Proposition proposition = propositionFor(sha256);
    if (proposition.selectedDate() == null || !proposition.missingRequestedGenreNames().isEmpty()) {
      return Optional.empty();
    }
    Target target = targetOf(relativePath, proposition);
    return Optional.of(relativeFile(target.folder(), freeName(target), target.extension()));
  }

  private String freeName(Target target) {
    return FreeName.find(
        target.baseName(), candidate -> archiveFiles.exists(relativeFile(target.folder(), candidate, target.extension())));
  }

  private Target targetOf(String relativePath, Proposition proposition) {
    String extension = DocumentFormat.extensionOf(relativePath);
    LocalDate date = proposition.selectedDate();
    String typeName = proposition.selectedType();
    Map<String, String> values =
        templateValues(date, typeName, proposition.tagSelections(), definitionsStore.current());

    Optional<Rule> selectedRule =
        proposition.selectedRuleId() != null
            ? definitionsStore.current().ruleById(proposition.selectedRuleId())
            : Optional.empty();

    String folder = selectedRule.map(rule -> PathTemplate.resolve(rule.path(), values)).orElseGet(properties::fallbackPath);
    String baseName =
        selectedRule
            .map(Rule::fileName)
            .map(fileName -> PathTemplate.resolve(fileName, values))
            .orElseGet(() -> defaultBaseName(date, typeName));
    return new Target(folder, baseName, extension);
  }

  private record Target(String folder, String baseName, String extension) {}

  private static String defaultBaseName(LocalDate date, String typeName) {
    return NameTemplate.join(
        Arrays.asList(Slugifier.slugify(date.toString()), typeName != null ? Slugifier.slugify(typeName) : null));
  }

  /**
   * Date tokens have one spelling per supported language (fr/en/nl) since a rule's author may
   * write in any of them; every genre-derived token, by contrast, has only the one spelling of its
   * own (slugified) name, which comes from the user (analyse-fonctionnelle.md 4.3).
   */
  private static Map<String, String> templateValues(
      LocalDate date, String typeName, List<GenreSelection> tagSelections, Definitions definitions) {
    Map<String, String> values = new HashMap<>(Detector.templateValues(typeName, tagSelections, definitions));
    putAll(values, date.toString(), "date", "datum");
    putAll(values, String.valueOf(date.getYear()), "annee", "year", "jaar");
    putAll(values, String.format("%02d", date.getMonthValue()), "mois", "month", "maand");
    putAll(values, String.format("%02d", date.getDayOfMonth()), "jour", "day", "dag");
    return values;
  }

  private static void putAll(Map<String, String> values, String value, String... tokens) {
    for (String token : tokens) {
      values.put(token, value);
    }
  }

  /** The current proposition: the user's own choices win over a fresh detection. */
  private Proposition propositionFor(String sha256) {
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

  private void cleanUpAfterMove(String relativePath, String sha256) {
    try {
      analysisStore.delete(sha256);
    } catch (RuntimeException e) {
      log.warn("Could not delete the analysis of {} after archiving", relativePath, e);
    }
    try {
      inboxFiles.deleteEmptyParents(relativePath);
    } catch (IOException e) {
      log.warn("Could not clean up the inbox subfolder of {} after archiving", relativePath, e);
    }
    inboxScanner.forget(relativePath);
  }

  private static String relativeFile(String folder, String name, String extension) {
    return folder + "/" + name + "." + extension;
  }
}
