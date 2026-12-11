package be.lafargue.paperwork;

import java.awt.AWTException;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.Toolkit;
import java.awt.TrayIcon;
import java.net.URL;
import java.util.Locale;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;

/**
 * The one interaction surface for the packaged app (architecture.md 10, D9): clicking the app's
 * own icon again while it's already running just reactivates the existing process on macOS
 * (no new one is spawned, so {@link SingleInstanceGuard}'s redirect-and-open-browser code in
 * {@code main()} never runs again) - there's otherwise no way to reopen the browser once its tab
 * has been closed. A tray icon with "Open"/"Quit" works the same way on both platforms.
 */
@Slf4j
final class TrayIconSupport {

  private TrayIconSupport() {}

  static void install(String url, MessageSource messageSource) {
    if (!SystemTray.isSupported()) {
      log.warn("No system tray available in this environment, skipping the tray icon");
      return;
    }
    URL iconUrl = TrayIconSupport.class.getResource("/tray/paperwork-tray.png");
    if (iconUrl == null) {
      log.warn("Tray icon resource not found, skipping the tray icon");
      return;
    }
    Locale locale = Locale.getDefault();
    PopupMenu menu = new PopupMenu();

    MenuItem open = new MenuItem(messageSource.getMessage("tray_action_open", null, locale));
    open.addActionListener(event -> BrowserOpener.open(url));
    menu.add(open);

    MenuItem quit = new MenuItem(messageSource.getMessage("tray_action_quit", null, locale));
    quit.addActionListener(event -> System.exit(0));
    menu.add(quit);

    Image icon = Toolkit.getDefaultToolkit().getImage(iconUrl);
    TrayIcon trayIcon = new TrayIcon(icon, messageSource.getMessage("app_title", null, locale), menu);
    trayIcon.setImageAutoSize(true);
    try {
      SystemTray.getSystemTray().add(trayIcon);
    } catch (AWTException e) {
      log.warn("Could not add the tray icon", e);
    }
  }
}
