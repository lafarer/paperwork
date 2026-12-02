package be.lafargue.paperwork.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class PaperworkPropertiesTest {

  @Test
  void defaultsTheInboxAndArchiveFoldersUnderTheUserHome() {
    Binder binder = new Binder(new MapConfigurationPropertySource(Map.of()));

    PaperworkProperties properties = binder.bindOrCreate("paperwork", Bindable.of(PaperworkProperties.class));

    String userHome = System.getProperty("user.home");
    assertThat(properties.inbox()).isEqualTo(userHome + "/paperwork/inbox");
    assertThat(properties.archive()).isEqualTo(userHome + "/paperwork/archive");
    assertThat(properties.fallbackPath()).isEqualTo("divers/a-classer");
    assertThat(properties.data()).isEqualTo(userHome + "/.paperwork");
    assertThat(properties.definitionsScanDelay()).isEqualTo(Duration.ofSeconds(5));
    assertThat(properties.ocrWorkers()).isEqualTo(2);
    assertThat(properties.ocrTimeout()).isEqualTo(Duration.ofSeconds(120));
    assertThat(properties.tesseractCommand()).isEqualTo("tesseract");
    assertThat(properties.tesseractLanguages()).isEqualTo("fra+nld+eng");
    assertThat(properties.inboxScanDelay()).isEqualTo(Duration.ofSeconds(5));
    assertThat(properties.inboxStableDelay()).isEqualTo(Duration.ofSeconds(5));
    assertThat(properties.inboxIgnore()).contains(".*", "Thumbs.db");
  }

  @Test
  void anExplicitFolderOverridesTheDefault() {
    Binder binder =
        new Binder(new MapConfigurationPropertySource(Map.of("paperwork.inbox", "/custom/inbox")));

    PaperworkProperties properties = binder.bindOrCreate("paperwork", Bindable.of(PaperworkProperties.class));

    assertThat(properties.inbox()).isEqualTo("/custom/inbox");
    assertThat(properties.archive()).isEqualTo(System.getProperty("user.home") + "/paperwork/archive");
  }
}
