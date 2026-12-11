package be.lafargue.paperwork;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import lombok.extern.slf4j.Slf4j;

/** Shared by {@link ApplicationStartup} and {@link PaperworkApplication} (single-instance redirect). */
@Slf4j
final class BrowserOpener {

  private BrowserOpener() {}

  /** No-op without a desktop to open a browser on (Docker, CI): {@code isSupported} covers both. */
  static void open(String url) {
    if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
      return;
    }
    try {
      Desktop.getDesktop().browse(new URI(url));
    } catch (IOException | URISyntaxException e) {
      log.warn("Could not open the browser automatically", e);
    }
  }
}
