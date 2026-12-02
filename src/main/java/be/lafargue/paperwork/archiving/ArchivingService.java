package be.lafargue.paperwork.archiving;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.naming.FreeName;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import be.lafargue.paperwork.storage.AnalysisStore;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Validation (architecture.md 6.4): moves a document from the inbox into the archive, with a
 * systematic fallback to {@code PAPERWORK_FALLBACK_PATH} until types, tags and rules exist
 * (backlog.md tranche 3). {@code lock} serializes validations so two documents never race for the
 * same free name.
 */
@Slf4j
@Component
public class ArchivingService {

  private final InboxFiles inboxFiles;
  private final InboxScanner inboxScanner;
  private final ArchiveFiles archiveFiles;
  private final AnalysisStore analysisStore;
  private final PaperworkProperties properties;
  private final Object lock = new Object();

  public ArchivingService(
      InboxFiles inboxFiles,
      InboxScanner inboxScanner,
      ArchiveFiles archiveFiles,
      AnalysisStore analysisStore,
      PaperworkProperties properties) {
    this.inboxFiles = inboxFiles;
    this.inboxScanner = inboxScanner;
    this.archiveFiles = archiveFiles;
    this.analysisStore = analysisStore;
    this.properties = properties;
  }

  /** Returns the relative path the document was archived under. */
  public String validate(String relativePath, String sha256, LocalDate date) throws IOException {
    String extension = DocumentFormat.extensionOf(relativePath);
    String folder = properties.fallbackPath();
    String baseName = Slugifier.slugify(date.toString());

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
