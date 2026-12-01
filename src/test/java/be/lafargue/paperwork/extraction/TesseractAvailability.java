package be.lafargue.paperwork.extraction;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Lets {@code @Tag("tesseract")} tests skip cleanly when the tool is not installed. */
final class TesseractAvailability {

  private TesseractAvailability() {}

  static boolean isAvailable() {
    try {
      Process process = new ProcessBuilder("tesseract", "--version").redirectErrorStream(true).start();
      boolean finished = process.waitFor(5, TimeUnit.SECONDS);
      if (!finished) {
        process.destroyForcibly();
        return false;
      }
      return process.exitValue() == 0;
    } catch (IOException e) {
      return false;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
