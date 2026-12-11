package be.lafargue.paperwork;

import be.lafargue.paperwork.config.PaperworkProperties;
import java.nio.file.Path;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.ClassUtils;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(PaperworkProperties.class)
public class PaperworkApplication {

  public static void main(String[] args) {
    if (isLocalProfile()) {
      // Spring Boot defaults java.awt.headless to true for server apps, and sets it before even
      // reading property files - spring.main.headless in application-local.properties is too
      // late. ApplicationStartup needs it off to open the browser on startup. Never flipped
      // outside "local": the Docker deployment (architecture.md 10) has no display to connect to.
      System.setProperty("java.awt.headless", "false");

      // Single-instance guard (architecture.md 10, D9): skipped under Spring DevTools, which
      // re-runs main() in the same JVM on every restart - the lock from the previous restart is
      // never released (on purpose, see SingleInstanceGuard), so a second tryLock() there would
      // find it already held by this same process, not a genuine second instance.
      if (!devToolsPresent()) {
        SingleInstanceGuard.LockOutcome outcome = SingleInstanceGuard.acquireOrFindRunningPort(lockFile());
        if (!outcome.weAreThePrimary()) {
          if (outcome.port() != null) {
            BrowserOpener.open("http://localhost:" + outcome.port() + "/");
          }
          return;
        }
      }
    }
    SpringApplication.run(PaperworkApplication.class, args);
  }

  static boolean isLocalProfile() {
    String profiles = System.getProperty("spring.profiles.active", System.getenv("SPRING_PROFILES_ACTIVE"));
    if (profiles == null) {
      return true; // spring.profiles.default=local (application.properties)
    }
    for (String profile : profiles.split(",")) {
      if (profile.trim().equals("local")) {
        return true;
      }
    }
    return false;
  }

  private static boolean devToolsPresent() {
    return ClassUtils.isPresent("org.springframework.boot.devtools.restart.Restarter", null);
  }

  // Duplicated, not shared with PaperworkProperties#data: Spring has already resolved the
  // PAPERWORK_DATA env var into that field by the time its compact constructor runs (only the
  // fallback lives there) - here, before any Spring context exists, both steps are needed.
  private static Path lockFile() {
    String dataDir = System.getenv("PAPERWORK_DATA");
    if (dataDir == null) {
      dataDir = System.getProperty("user.home") + "/.paperwork";
    }
    return Path.of(dataDir, "paperwork.lock");
  }
}
