package be.lafargue.paperwork.storage;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Type;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlDefinitionsStoreTest {

  @TempDir Path tempDir;

  private Path typesFile;
  private YamlDefinitionsStore store;

  @BeforeEach
  void setUp() throws IOException {
    PaperworkProperties properties =
        new PaperworkProperties(
            tempDir.resolve("inbox").toString(),
            List.of(".*"),
            Duration.ofSeconds(5),
            Duration.ofSeconds(5),
            tempDir.resolve("archive").toString(),
            "divers/a-classer",
            tempDir.resolve("data").toString(),
            Duration.ofSeconds(3600),
            2,
            Duration.ofSeconds(120),
            "tesseract",
            "fra+nld+eng");
    typesFile = tempDir.resolve("data").resolve("definitions").resolve("types.yaml");
    store = new YamlDefinitionsStore(properties);
    store.start();
  }

  @Test
  void startsEmptyWhenNoFileExistsYet() {
    assertThat(store.current()).isEqualTo(Definitions.empty());
  }

  @Test
  void savesAndReadsBackAType() throws IOException {
    Type type = new Type("facture", "Facture", List.of("facture", "invoice"), true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(type)));

    assertThat(store.current().types()).containsExactly(type);
    assertThat(Files.readString(typesFile)).contains("\"facture\"", "\"Facture\"", "\"invoice\"", "actif: true");
  }

  @Test
  void writesABakCopyOfThePreviousVersion() throws IOException {
    Type first = new Type("facture", "Facture", List.of("facture"), true);
    Type second = new Type("facture", "Facture", List.of("facture", "factuur"), true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(first)));
    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(second)));

    Path bak = typesFile.resolveSibling("types.yaml.bak");
    assertThat(Files.readString(bak)).contains("\"facture\"").doesNotContain("\"factuur\"");
  }

  @Test
  void reloadsAHandEditedFile() throws IOException {
    Files.writeString(typesFile, "- id: \"facture\"\n  nom: \"Facture\"\n  mots-cles: [\"facture\"]\n  actif: true\n");

    store.reload();

    assertThat(store.current().types()).containsExactly(new Type("facture", "Facture", List.of("facture"), true));
  }

  @Test
  void anInvalidHandEditKeepsThePreviousSnapshotAndReportsAnError() throws IOException {
    Type valid = new Type("facture", "Facture", List.of("facture"), true);
    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(valid)));

    Files.writeString(typesFile, "- id: \"facture\"\n  nom: \"Facture\"\n");

    store.reload();

    assertThat(store.current().types()).containsExactly(valid);
    assertThat(store.lastReloadError()).isNotBlank();
  }

  @Test
  void aMissingFileIsTreatedAsEmptyWithoutError() {
    store.reload();

    assertThat(store.current()).isEqualTo(Definitions.empty());
    assertThat(store.lastReloadError()).isNull();
  }
}
