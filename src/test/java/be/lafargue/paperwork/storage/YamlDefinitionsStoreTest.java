package be.lafargue.paperwork.storage;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YamlDefinitionsStoreTest {

  @TempDir Path tempDir;

  private Path typesFile;
  private Path rulesFile;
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
            "fra+nld+eng",
            Duration.ofMinutes(5));
    typesFile = tempDir.resolve("data").resolve("definitions").resolve("types.yaml");
    rulesFile = tempDir.resolve("data").resolve("definitions").resolve("rules.yaml");
    store = new YamlDefinitionsStore(properties);
    store.start();
  }

  @Test
  void startsEmptyOfTypesAndRulesButSeedsTheStartingCategories() {
    assertThat(store.current().types()).isEmpty();
    assertThat(store.current().rules()).isEmpty();
    assertThat(store.current().tags()).isEmpty();
    assertThat(store.current().categories()).extracting(Category::name)
        .containsExactlyInAnyOrder("Personne", "Habitation", "Véhicule", "Compte bancaire", "Emetteur", "Employeur");
  }

  @Test
  void seedsTheStartingCategoriesOnlyWhenTheFileIsAbsent() throws IOException {
    Path categoriesFile = tempDir.resolve("data").resolve("definitions").resolve("categories.yaml");
    assertThat(Files.exists(categoriesFile)).isTrue();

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
            "fra+nld+eng",
            Duration.ofMinutes(5));
    store.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Category("personne", "personne", "#000000", true)),
            List.of()));

    YamlDefinitionsStore restarted = new YamlDefinitionsStore(properties);
    restarted.start();

    assertThat(restarted.current().categories()).extracting(Category::name).containsExactly("personne");
  }

  @Test
  void savesAndReadsBackAType() throws IOException {
    Type type = new Type("facture", "Facture", List.of("facture", "invoice"), true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(type)));

    assertThat(store.current().types()).containsExactly(type);
    assertThat(Files.readString(typesFile)).contains("\"facture\"", "\"Facture\"", "\"invoice\"", "active: true");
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
    Files.writeString(typesFile, "- id: \"facture\"\n  name: \"Facture\"\n  keywords: [\"facture\"]\n  active: true\n");

    store.reload();

    assertThat(store.current().types()).containsExactly(new Type("facture", "Facture", List.of("facture"), true));
  }

  @Test
  void anInvalidHandEditKeepsThePreviousSnapshotAndReportsAnError() throws IOException {
    Type valid = new Type("facture", "Facture", List.of("facture"), true);
    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(valid)));

    Files.writeString(typesFile, "- id: \"facture\"\n  name: \"Facture\"\n");

    store.reload();

    assertThat(store.current().types()).containsExactly(valid);
    assertThat(store.lastReloadError()).isNotBlank();
  }

  @Test
  void aMissingTypesOrRulesFileIsTreatedAsEmptyWithoutError() {
    store.reload();

    assertThat(store.current().types()).isEmpty();
    assertThat(store.current().rules()).isEmpty();
    assertThat(store.lastReloadError()).isNull();
  }

  @Test
  void savesAndReadsBackARule() throws IOException {
    Rule rule =
        new Rule(
            "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(rule)));

    assertThat(store.current().rules()).containsExactly(rule);
    assertThat(Files.readString(rulesFile))
        .contains("\"eau-swde\"", "\"Eau SWDE\"", "typeIds:\n  - \"facture\"", "contains:\n  - - \"swde\"", "\"divers/eau\"")
        .doesNotContain("fileName", "fileNameByType", "preferredDateLabel");
  }

  @Test
  void savesAndReadsBackARuleWithAPreferredDateLabel() throws IOException {
    Rule rule =
        new Rule(
            "eau-swde",
            "Eau SWDE",
            List.of("facture"),
            new ContainsExpression(List.of(List.of("swde"))),
            "divers/eau",
            null,
            "Periode du",
            true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(rule)));

    assertThat(store.current().rules()).containsExactly(rule);
    assertThat(Files.readString(rulesFile)).contains("preferredDateLabel: \"Periode du\"");
  }

  @Test
  void savesAndReadsBackARuleWithRequestedCategories() throws IOException {
    Rule rule =
        new Rule(
            "acme",
            "Fiches de paie Acme",
            List.of("paie"),
            new ContainsExpression(List.of(List.of("acme sa"))),
            "personnes/{personne}/travail/acme/fiches-de-paie",
            null,
            null,
            List.of("personne"),
            true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(rule)));

    assertThat(store.current().rules()).containsExactly(rule);
    assertThat(Files.readString(rulesFile)).contains("requestedCategories:\n  - \"personne\"");
  }

  @Test
  void savesAndReadsBackARuleWithoutContains() throws IOException {
    Rule rule =
        new Rule(
            "facture-generique",
            "Facture generique",
            List.of("facture"),
            null,
            "divers/a-classer",
            null,
            null,
            List.of(),
            true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(rule)));

    assertThat(store.current().rules()).containsExactly(rule);
    assertThat(Files.readString(rulesFile)).doesNotContain("contains:");
  }

  @Test
  void savesAndReadsBackARuleWithAFileNameOverrideAndSeveralAlternatives() throws IOException {
    Rule rule =
        new Rule(
            "engie",
            "Electricite Engie",
            List.of("facture"),
            new ContainsExpression(List.of(List.of("engie"), List.of("electrabel"))),
            "habitations/energie/engie",
            "{date}_facture_engie",
            true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(rule)));

    assertThat(store.current().rules()).containsExactly(rule);
    assertThat(Files.readString(rulesFile))
        .contains("contains:\n  - - \"engie\"\n  - - \"electrabel\"", "\"{date}_facture_engie\"");
  }

  @Test
  void savesAndReadsBackARuleWithAFileNameByTypeOverride() throws IOException {
    Rule rule =
        new Rule(
            "acme",
            "Acme",
            List.of("facture", "contrat"),
            null,
            "divers/acme",
            "{date}_{type}",
            Map.of("facture", "{emetteur}", "contrat", "{employeur}"),
            null,
            List.of(),
            true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(rule)));

    assertThat(store.current().rules()).containsExactly(rule);
    assertThat(Files.readString(rulesFile)).contains("fileNameByType:", "facture: \"{emetteur}\"", "contrat: \"{employeur}\"");
  }

  @Test
  void reloadsARulesFileWithoutFileNameByTypeForBackwardCompatibility() throws IOException {
    Files.writeString(
        rulesFile,
        "- id: \"eau-swde\"\n  name: \"Eau SWDE\"\n  active: true\n  typeIds: [facture]\n  contains: [[\"swde\"]]\n  path: \"divers/eau\"\n");

    store.reload();

    assertThat(store.lastReloadError()).isNull();
    assertThat(store.current().rules().get(0).fileNameByType()).isEmpty();
  }

  @Test
  void writesABakCopyOfTheRulesFile() throws IOException {
    Rule first =
        new Rule(
            "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true);
    Rule second =
        new Rule(
            "eau-swde",
            "Eau SWDE",
            List.of("facture"),
            new ContainsExpression(List.of(List.of("swde", "compteur"))),
            "divers/eau",
            null,
            true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(first)));
    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(second)));

    Path bak = rulesFile.resolveSibling("rules.yaml.bak");
    assertThat(Files.readString(bak)).contains("contains:\n  - - \"swde\"").doesNotContain("compteur");
  }

  @Test
  void reloadsAHandEditedRulesFile() throws IOException {
    Files.writeString(
        rulesFile,
        "- id: \"eau-swde\"\n  name: \"Eau SWDE\"\n  active: true\n  typeIds: [facture]\n  contains: [[\"swde\"]]\n  path: \"divers/eau\"\n");

    store.reload();

    assertThat(store.current().rules())
        .containsExactly(
            new Rule(
                "eau-swde",
                "Eau SWDE",
                List.of("facture"),
                new ContainsExpression(List.of(List.of("swde"))),
                "divers/eau",
                null,
                true));
  }

  @Test
  void anInvalidRulesFileKeepsThePreviousDefinitionsAndReportsAnError() throws IOException {
    Rule valid =
        new Rule(
            "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true);
    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(valid)));

    Files.writeString(rulesFile, "- id: \"eau-swde\"\n  name: \"Eau SWDE\"\n");

    store.reload();

    assertThat(store.current().rules()).containsExactly(valid);
    assertThat(store.lastReloadError()).isNotBlank();
  }

  @Test
  void savesAndReadsBackACategory() throws IOException {
    Category category = new Category("vehicule", "véhicule", "#f97316", true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(category), List.of()));

    assertThat(store.current().categories()).containsExactly(category);
    Path categoriesFile = tempDir.resolve("data").resolve("definitions").resolve("categories.yaml");
    assertThat(Files.readString(categoriesFile)).contains("\"vehicule\"", "\"véhicule\"", "\"#f97316\"", "active: true");
  }

  @Test
  void savesAndReadsBackATag() throws IOException {
    Category category = new Category("habitation", "habitation", "#22c55e", true);
    Tag tag =
        new Tag(
            "rue-de-la-paix",
            "Rue de la Paix",
            "habitation",
            new ContainsExpression(List.of(List.of("rue de la paix", "bruxelles"))),
            true);

    store.save(new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(category), List.of(tag)));

    assertThat(store.current().tags()).containsExactly(tag);
    Path tagsFile = tempDir.resolve("data").resolve("definitions").resolve("tags.yaml");
    assertThat(Files.readString(tagsFile))
        .contains(
            "\"rue-de-la-paix\"",
            "\"Rue de la Paix\"",
            "\"habitation\"",
            "searchValues:\n  - - \"rue de la paix\"\n    - \"bruxelles\"");
  }
}
