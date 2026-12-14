package be.lafargue.paperwork.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Technical parameters, bound from environment variables (relaxed binding: {@code
 * PAPERWORK_INBOX} -&gt; {@code paperwork.inbox}, etc.), see architecture.md 7. {@code inbox} and
 * {@code archive} default under the user's home folder; that default is computed here rather than
 * through a {@code ${user.home}} placeholder in {@code @DefaultValue}, which Spring Boot's
 * constructor binding does not resolve.
 */
@ConfigurationProperties(prefix = "paperwork")
public record PaperworkProperties(
    String inbox,
    @DefaultValue({".*", "._*", "@eaDir", "#recycle", "Thumbs.db", "desktop.ini"})
        List<String> inboxIgnore,
    @DefaultValue("5s") Duration inboxScanDelay,
    @DefaultValue("5s") Duration inboxStableDelay,
    String archive,
    @DefaultValue("divers/a-classer") String fallbackPath,
    String data,
    @DefaultValue("5s") Duration definitionsScanDelay,
    @DefaultValue("2") int ocrWorkers,
    @DefaultValue("120s") Duration ocrTimeout,
    @DefaultValue("tesseract") String tesseractCommand,
    @DefaultValue("fra+nld+eng") String tesseractLanguages,
    @DefaultValue("5m") Duration tesseractCheckDelay) {

  public PaperworkProperties {
    if (inbox == null) {
      inbox = defaultFolder("inbox");
    }
    if (archive == null) {
      archive = defaultFolder("archive");
    }
    if (data == null) {
      // Kept in sync with PaperworkApplication#lockFile, which resolves PAPERWORK_DATA the same
      // way before any Spring context (and so this binding) exists.
      data = System.getProperty("user.home") + "/.paperwork";
    }
  }

  private static String defaultFolder(String name) {
    return System.getProperty("user.home") + "/paperwork/" + name;
  }
}
