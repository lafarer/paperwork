package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.config.PaperworkProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Checks that Tesseract responds and has the configured languages installed (architecture.md §7),
 * at startup and periodically - a hand-installed language pack or a fixed {@code PATH} then clears
 * the inbox banner without a restart. Mirrors {@code YamlDefinitionsStore}'s executor/periodic-
 * check idiom.
 */
@Slf4j
@Component
public class TesseractAvailabilityCheck {

  public record Status(boolean binaryAvailable, List<String> missingLanguages) {
    public boolean ok() {
      return binaryAvailable && missingLanguages.isEmpty();
    }
  }

  private static final Duration PROCESS_TIMEOUT = Duration.ofSeconds(5);

  private final String command;
  private final List<String> languages;
  private final Duration delay;

  // Optimistic until the first check runs (just after construction), to never flash the banner
  // on an app that turns out fine.
  private volatile Status status = new Status(true, List.of());

  private final ScheduledExecutorService executor =
      Executors.newSingleThreadScheduledExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "tesseract-availability-check");
            thread.setDaemon(true);
            return thread;
          });

  public TesseractAvailabilityCheck(PaperworkProperties properties) {
    this.command = properties.tesseractCommand();
    this.languages = Arrays.stream(properties.tesseractLanguages().split("\\+")).toList();
    this.delay = properties.tesseractCheckDelay();
  }

  @PostConstruct
  void start() {
    checkSafely();
    long delayMillis = delay.toMillis();
    executor.scheduleWithFixedDelay(this::checkSafely, delayMillis, delayMillis, TimeUnit.MILLISECONDS);
  }

  @PreDestroy
  void stop() {
    executor.shutdownNow();
  }

  public Status current() {
    return status;
  }

  /** Triggers an immediate check instead of waiting for the next periodic one (the inbox banner's "recheck" button). */
  public void recheckNow() {
    checkSafely();
  }

  private void checkSafely() {
    try {
      status = check();
    } catch (RuntimeException e) {
      log.warn("Could not check Tesseract availability", e);
      status = new Status(false, languages);
    }
  }

  private Status check() {
    if (execute(command, "--version").isEmpty()) {
      return new Status(false, languages);
    }
    String listLangsOutput = execute(command, "--list-langs").orElse("");
    return new Status(true, missingLanguages(listLangsOutput, languages));
  }

  /** Package-visible for its unit test: compares `tesseract --list-langs`'s output (one language
   * per line, after a header line) against the configured languages. */
  static List<String> missingLanguages(String listLangsOutput, List<String> required) {
    Set<String> installed =
        Arrays.stream(listLangsOutput.split("\\R"))
            .skip(1)
            .map(String::trim)
            .filter(line -> !line.isEmpty())
            .collect(Collectors.toSet());
    return required.stream().filter(lang -> !installed.contains(lang)).toList();
  }

  private static Optional<String> execute(String... command) {
    ProcessBuilder builder = new ProcessBuilder(command);
    Process process;
    try {
      process = builder.start();
    } catch (IOException e) {
      return Optional.empty();
    }
    try (var reader = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<String> output = reader.submit(() -> readAll(process.getInputStream()));
      boolean finished = process.waitFor(PROCESS_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
      if (!finished) {
        process.destroyForcibly();
        return Optional.empty();
      }
      if (process.exitValue() != 0) {
        return Optional.empty();
      }
      return Optional.of(output.get());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      process.destroyForcibly();
      return Optional.empty();
    } catch (ExecutionException e) {
      return Optional.empty();
    }
  }

  private static String readAll(InputStream input) throws IOException {
    return new String(input.readAllBytes(), StandardCharsets.UTF_8);
  }
}
