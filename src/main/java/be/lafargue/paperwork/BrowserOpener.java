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

  /**
   * No-op without a desktop to open a browser on (Docker, CI). {@code isSupported} alone isn't
   * enough to guarantee that: on a minimal Linux JRE missing X11 libraries (no desktop
   * environment at all), {@code Desktop.isDesktopSupported()} itself can throw
   * {@link LinkageError} (observed: {@code UnsatisfiedLinkError: libXi.so.6}) instead of just
   * returning false - a failure to open a browser must never crash startup, so it's caught here
   * too, not just around {@code browse()}.
   */
  static void open(String url) {
    try {
      if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
        return;
      }
      Desktop.getDesktop().browse(new URI(url));
    } catch (IOException | URISyntaxException e) {
      log.warn("Could not open the browser automatically", e);
    } catch (LinkageError e) {
      log.warn("Could not open the browser automatically (no AWT/Desktop support in this environment)", e);
    }
  }
}
