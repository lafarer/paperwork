package be.lafargue.paperwork;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.MessageSource;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The port is allocated by the OS ({@code server.port=0}), so it's only known once the web
 * server has actually started - this listens for that instead of reading {@code server.port}
 * back out of the environment, which would still read 0.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ApplicationStartup implements ApplicationListener<WebServerInitializedEvent> {

  private final Environment env;
  private final MessageSource messageSource;

  private volatile int port;

  @Override
  public void onApplicationEvent(WebServerInitializedEvent event) {
    this.port = event.getWebServer().getPort();
    SingleInstanceGuard.recordPort(this.port);
  }

  @EventListener(ApplicationReadyEvent.class)
  public void logApplicationStartup(ApplicationReadyEvent event) {
    String protocol = "http";
    if (env.getProperty("server.ssl.value-store") != null) {
      protocol = "https";
    }
    String contextPath =
        Optional.ofNullable(env.getProperty("server.servlet.context-path"))
            .filter(path -> !path.isBlank())
            .orElse("/");
    String hostAddress = "localhost";
    try {
      hostAddress = InetAddress.getLocalHost().getHostAddress();
    } catch (UnknownHostException e) {
      log.warn("The host name could not be determined, using `localhost` as fallback");
    }
    String localUrl = protocol + "://localhost:" + port + contextPath;
    log.info("----------------------------------------------------------");
    log.info(
        "PaperworkApplication '{}' is running! Access URLs:", env.getProperty("spring.application.name"));
    log.info("Local:       {}", localUrl);
    log.info("External:    {}://{}:{}{}", protocol, hostAddress, port, contextPath);
    log.info(
        "Profile(s):  {}",
        env.getActiveProfiles().length == 0
            ? String.join(",", env.getDefaultProfiles())
            : String.join(",", env.getActiveProfiles()));
    log.info("----------------------------------------------------------");
    // Explicit, not just inferred from Desktop.isDesktopSupported() (already false under prod's
    // forced java.awt.headless=true): "never in prod" should read as a choice, not an accident.
    if (PaperworkApplication.isLocalProfile()) {
      BrowserOpener.open(localUrl);
      // Skipped under DevTools too: a restart would re-run this and add a second, orphaned tray
      // icon next to the first (nothing removes it, same reasoning as SingleInstanceGuard).
      if (!PaperworkApplication.devToolsPresent()) {
        TrayIconSupport.install(localUrl, messageSource);
      }
    }
  }
}
