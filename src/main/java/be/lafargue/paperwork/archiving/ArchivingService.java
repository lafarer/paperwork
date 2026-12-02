package be.lafargue.paperwork.archiving;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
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
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
  private final PaperworkProperties properties;
  private final Clock clock;
  private final Object lock = new Object();

  public ArchivingService(
      InboxFiles inboxFiles,
      InboxScanner inboxScanner,
      ArchiveFiles archiveFiles,
      AnalysisStore analysisStore,
      DefinitionsStore definitionsStore,
      PaperworkProperties properties,
      Clock clock) {
    this.inboxFiles = inboxFiles;
    this.inboxScanner = inboxScanner;
    this.archiveFiles = archiveFiles;
    this.analysisStore = analysisStore;
    this.definitionsStore = definitionsStore;
    this.properties = properties;
    this.clock = clock;
  }

  /** Returns the relative path the document was archived under. The review must have a date and every requested value set. */
  public String validate(String relativePath, String sha256) throws IOException {
    String extension = DocumentFormat.extensionOf(relativePath);
    Proposition proposition = propositionFor(sha256);
    LocalDate date = proposition.selectedDate();
    if (date == null) {
      throw new IllegalStateException("No date selected yet");
    }
    if (!proposition.missingRequestedGenreNames().isEmpty()) {
      throw new IllegalStateException("Missing requested values: " + proposition.missingRequestedGenreNames());
    }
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

    synchronized (lock) {
      String name = FreeName.find(baseName, candidate -> archiveFiles.exists(relativeFile(folder, candidate, extension)));
      String relativeArchivePath = relativeFile(folder, name, extension);

      archiveFiles.createFolders(folder);
      Path source = inboxFiles.resolve(relativePath);
      Path target = archiveFiles.resolve(relativeArchivePath);
      DocumentMover.move(source, target);

      cleanUpAfterMove(relativePath, sha256);
      return relativeArchivePath;
    }
  }

  private static String defaultBaseName(LocalDate date, String typeName) {
    return NameTemplate.join(
        Arrays.asList(Slugifier.slugify(date.toString()), typeName != null ? Slugifier.slugify(typeName) : null));
  }

  private static Map<String, String> templateValues(
      LocalDate date, String typeName, List<GenreSelection> tagSelections, Definitions definitions) {
    Map<String, String> values = new HashMap<>(Detector.templateValues(typeName, tagSelections, definitions));
    values.put("date", date.toString());
    values.put("année", String.valueOf(date.getYear()));
    return values;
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
