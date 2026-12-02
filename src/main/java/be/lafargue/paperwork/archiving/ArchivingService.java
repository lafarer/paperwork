package be.lafargue.paperwork.archiving;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.detection.Detector;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.naming.FreeName;
import be.lafargue.paperwork.core.naming.NameTemplate;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import be.lafargue.paperwork.storage.DefinitionsStore;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Validation (architecture.md 6.4): moves a document from the inbox into the archive, with a
 * systematic fallback to {@code PAPERWORK_FALLBACK_PATH} until tags and rules exist (backlog.md
 * tranche 3). The name includes the type chosen in the review, if any (tranche 4). {@code lock}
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
  private final Object lock = new Object();

  public ArchivingService(
      InboxFiles inboxFiles,
      InboxScanner inboxScanner,
      ArchiveFiles archiveFiles,
      AnalysisStore analysisStore,
      DefinitionsStore definitionsStore,
      PaperworkProperties properties) {
    this.inboxFiles = inboxFiles;
    this.inboxScanner = inboxScanner;
    this.archiveFiles = archiveFiles;
    this.analysisStore = analysisStore;
    this.definitionsStore = definitionsStore;
    this.properties = properties;
  }

  /** Returns the relative path the document was archived under. */
  public String validate(String relativePath, String sha256, LocalDate date) throws IOException {
    String extension = DocumentFormat.extensionOf(relativePath);
    String folder = properties.fallbackPath();
    String typeName = chosenType(sha256);
    String baseName =
        NameTemplate.join(
            Arrays.asList(
                Slugifier.slugify(date.toString()), typeName != null ? Slugifier.slugify(typeName) : null));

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

  /** The type to use for naming: the proposition's selection, which is the user's own choice when there is one. */
  private String chosenType(String sha256) {
    Optional<Analysis> analysis = analysisStore.find(sha256);
    if (analysis.isEmpty()) {
      return null;
    }
    UserChoices userChoices = Optional.ofNullable(analysis.get().userChoices()).orElse(UserChoices.NONE);
    if (analysis.get().status() != Analysis.Status.EXTRACTED) {
      return userChoices.type();
    }
    return Detector.detect(analysis.get().extractedText(), definitionsStore.current(), userChoices).selectedType();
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
