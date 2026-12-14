package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.text.Word;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/**
 * Runs Tesseract as an external process (architecture.md D6, 6.2). The process's stdout is
 * drained on a separate virtual thread while {@code waitFor} runs, so a large TSV output cannot
 * fill the pipe buffer and deadlock the timeout wait.
 */
@Component
class TesseractOcr {

  private final String command;
  private final String languages;
  private final Duration timeout;
  private final TesseractAvailabilityCheck tesseractAvailabilityCheck;

  TesseractOcr(PaperworkProperties properties, TesseractAvailabilityCheck tesseractAvailabilityCheck) {
    this.command = properties.tesseractCommand();
    this.languages = properties.tesseractLanguages();
    this.timeout = properties.ocrTimeout();
    this.tesseractAvailabilityCheck = tesseractAvailabilityCheck;
  }

  List<Word> recognize(Path imageFile, int imageWidth, int imageHeight) throws TextExtractionException {
    ProcessBuilder builder = new ProcessBuilder(command, imageFile.toString(), "stdout", "-l", languages, "tsv");
    Process process;
    try {
      process = builder.start();
    } catch (IOException e) {
      recheckAvailabilityIfNeeded();
      throw new TextExtractionException("Could not start Tesseract (" + command + ")", e);
    }

    try (ExecutorService reader = Executors.newVirtualThreadPerTaskExecutor()) {
      Future<String> output = reader.submit(() -> readAll(process.getInputStream()));
      boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
      if (!finished) {
        process.destroyForcibly();
        throw new TextExtractionException("Tesseract timed out after " + timeout);
      }
      if (process.exitValue() != 0) {
        recheckAvailabilityIfNeeded();
        throw new TextExtractionException("Tesseract exited with code " + process.exitValue());
      }
      return TesseractTsvParser.parse(output.get(), imageWidth, imageHeight);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      process.destroyForcibly();
      throw new TextExtractionException("Interrupted while waiting for Tesseract", e);
    } catch (ExecutionException e) {
      throw new TextExtractionException("Could not read Tesseract's output", e.getCause());
    }
  }

  /**
   * A binary that won't start or exits non-zero (missing language data is one way it does) likely
   * means Tesseract just became unavailable - recheck right away so the inbox banner shows up on
   * its very next load instead of waiting for the periodic check (architecture.md 7). Skipped when
   * already known unavailable, so a batch of failing documents does not spawn a check per document.
   */
  private void recheckAvailabilityIfNeeded() {
    if (tesseractAvailabilityCheck.current().ok()) {
      tesseractAvailabilityCheck.recheckNow();
    }
  }

  private static String readAll(InputStream input) throws IOException {
    return new String(input.readAllBytes(), StandardCharsets.UTF_8);
  }
}
