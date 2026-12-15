package be.lafargue.paperwork.archiving;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import be.lafargue.paperwork.extraction.ExtractionQueue;
import be.lafargue.paperwork.extraction.FixedTextExtractor;
import be.lafargue.paperwork.inbox.FileSystemInboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.InMemoryAnalysisStore;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ArchivingServiceTest {

  @TempDir Path tempDir;

  private Path inboxRoot;
  private Path archiveRoot;
  private FileSystemInboxFiles inboxFiles;
  private FileSystemArchiveFiles archiveFiles;
  private InMemoryAnalysisStore analysisStore;
  private InMemoryDefinitionsStore definitionsStore;
  private InMemoryUsageStore usageStore;
  private InboxScanner inboxScanner;
  private ArchivingService archivingService;

  @BeforeEach
  void setUp() {
    inboxRoot = tempDir.resolve("inbox");
    archiveRoot = tempDir.resolve("archive");
    PaperworkProperties properties =
        new PaperworkProperties(
            inboxRoot.toString(),
            List.of(".*"),
            Duration.ofSeconds(5),
            Duration.ofSeconds(5),
            archiveRoot.toString(),
            "divers/a-classer",
            tempDir.resolve("data").toString(),
            Duration.ofSeconds(5),
            2,
            Duration.ofSeconds(120),
            "tesseract",
            "fra+nld+eng",
            Duration.ofMinutes(5));
    inboxFiles = new FileSystemInboxFiles(properties);
    archiveFiles = new FileSystemArchiveFiles(properties);
    analysisStore = new InMemoryAnalysisStore();
    definitionsStore = new InMemoryDefinitionsStore();
    usageStore = new InMemoryUsageStore();
    Clock clock = Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC);
    ExtractionQueue extractionQueue =
        new ExtractionQueue(new FixedTextExtractor(ExtractedText.from(List.of())), analysisStore, properties, clock);
    inboxScanner = new InboxScanner(inboxFiles, properties, clock, extractionQueue);
    archivingService =
        new ArchivingService(
            inboxFiles, inboxScanner, archiveFiles, analysisStore, definitionsStore, usageStore, properties, clock);
  }

  @Test
  void movesTheDocumentToTheFallbackPathWithTheChosenDateAsName() throws IOException {
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/a-classer/2026-10-15.pdf");
    assertThat(Files.exists(archiveRoot.resolve("divers/a-classer/2026-10-15.pdf"))).isTrue();
    assertThat(Files.exists(inboxRoot.resolve("facture.pdf"))).isFalse();
    assertThat(analysisStore.find("sha-1")).isEmpty();
  }

  @Test
  void refusesToValidateWithoutADateSelected() throws IOException {
    writeInboxFile("facture.pdf");
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", ExtractedText.from(List.of()), Instant.now()));

    assertThatThrownByValidating("facture.pdf", "sha-1");
  }

  @Test
  void includesTheChosenTypeInTheArchivedName() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    writeInboxFile("facture.pdf");
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", ExtractedText.from(List.of()), Instant.now())
            .withUserChoices(new UserChoices("facture", null, LocalDate.of(2026, 10, 15))));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/a-classer/2026-10-15_facture.pdf");
  }

  @Test
  void includesTheAutoDetectedTypeEvenWithoutAnExplicitChoice() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Voici votre facture"), LocalDate.of(2026, 10, 15));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/a-classer/2026-10-15_facture.pdf");
  }

  @Test
  void usesTheChosenRulesPathAndDefaultFileNameWhenItHasNoOverride() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                                        List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau",
                    null,
                    true))));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE du mois"), LocalDate.of(2026, 10, 15));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/eau/2026-10-15_facture.pdf");
  }

  @Test
  void usesTheChosenRulesFileNameTemplateWithTheRealDateAndYear() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("paie", "Fiche de paie", List.of("fiche de paie"), true)),
            List.of(
                new Rule(
                    "acme",
                    "Fiches de paie Acme",
                                        List.of("paie"),
                    new ContainsExpression(List.of(List.of("acme sa"))),
                    "personnes/jean/travail/acme/fiches-de-paie/{annee}",
                    "{date}_fiche-de-paie_acme",
                    true))));
    writeInboxFile("fiche.pdf");
    saveChosenDate("sha-1", "fiche.pdf", textOf("Fiche de paie Acme SA du mois"), LocalDate.of(2026, 3, 1));

    String archivedPath = archivingService.validate("fiche.pdf", "sha-1");

    assertThat(archivedPath)
        .isEqualTo("personnes/jean/travail/acme/fiches-de-paie/2026/2026-03-01_fiche-de-paie_acme.pdf");
  }

  @Test
  void usesTheChosenRulesPathWithTheMonthAndDayOfTheRealDateZeroPadded() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                                        List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau/{annee}/{mois}/{jour}",
                    null,
                    true))));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE du mois"), LocalDate.of(2026, 3, 5));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/eau/2026/03/05/2026-03-05_facture.pdf");
  }

  @Test
  void usesTheOverrideFileNameForTheSelectedTypeWhenTheRuleHasOne() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(
                new Type("facture", "Facture", List.of("facture"), true),
                new Type("contrat", "Contrat", List.of("contrat"), true)),
            List.of(
                new Rule(
                    "acme",
                    "Acme",
                    List.of("facture", "contrat"),
                    new ContainsExpression(List.of(List.of("acme"))),
                    "divers/acme",
                    "{date}_{type}",
                    Map.of("facture", "{date}_facture-override"),
                    null,
                    List.of(),
                    true))));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture Acme du mois"), LocalDate.of(2026, 10, 15));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/acme/2026-10-15_facture-override.pdf");
  }

  @Test
  void fallsBackToTheRulesFileNameWhenNoOverrideMatchesTheSelectedType() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(
                new Type("facture", "Facture", List.of("facture"), true),
                new Type("contrat", "Contrat", List.of("contrat"), true)),
            List.of(
                new Rule(
                    "acme",
                    "Acme",
                    List.of("facture", "contrat"),
                    new ContainsExpression(List.of(List.of("acme"))),
                    "divers/acme",
                    "{date}_{type}",
                    Map.of("facture", "{date}_facture-override"),
                    null,
                    List.of(),
                    true))));
    writeInboxFile("contrat.pdf");
    saveChosenDate("sha-1", "contrat.pdf", textOf("Contrat Acme du mois"), LocalDate.of(2026, 10, 15));

    String archivedPath = archivingService.validate("contrat.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/acme/2026-10-15_contrat.pdf");
  }

  @Test
  void dateTokensAlsoWorkInTheirEnglishAndDutchSpelling() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                                        List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau/{year}/{month}/{day}",
                    "{datum}_eau",
                    true))));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE du mois"), LocalDate.of(2026, 3, 5));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/eau/2026/03/05/2026-03-05_eau.pdf");
  }

  @Test
  void fallsBackWhenNoRuleApplies() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                                        List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau",
                    null,
                    true))));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture Engie du mois"), LocalDate.of(2026, 10, 15));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("divers/a-classer/2026-10-15_facture.pdf");
  }

  @Test
  void refusesToValidateWhenARequestedCategoryHasNoValue() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                                        List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "habitations/{habitation}",
                    null,
                    null,                    List.of("habitation"),
                    true)),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of()));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE du mois"), LocalDate.of(2026, 10, 15));

    assertThatThrownByValidating("facture.pdf", "sha-1");
  }

  @Test
  void archivesUnderTheRetainedTagsResolvedCategoryValue() throws IOException {
    Category habitation = new Category("habitation", "habitation", "#22c55e", true);
    Tag tag =
        new Tag(
            "rue-de-la-paix",
            "Rue de la Paix",
            "habitation",
            new ContainsExpression(List.of(List.of("rue de la paix"))),
            true);
    Rule rule =
        new Rule(
            "eau-swde",
            "Eau SWDE",
                        List.of("facture"),
            new ContainsExpression(List.of(List.of("swde"))),
            "habitations/{habitation}",
            null,
            null,            List.of("habitation"),
            true);
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(rule),
            List.of(habitation),
            List.of(tag)));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE rue de la paix"), LocalDate.of(2026, 10, 15));

    String archivedPath = archivingService.validate("facture.pdf", "sha-1");

    assertThat(archivedPath).isEqualTo("habitations/rue-de-la-paix/2026-10-15_facture.pdf");
  }

  @Test
  void addsASuffixWhenTheNameAlreadyExistsInTheArchive() throws IOException {
    writeInboxFile("premiere.pdf");
    writeInboxFile("deuxieme.pdf");
    saveChosenDate("sha-1", "premiere.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));
    saveChosenDate("sha-2", "deuxieme.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));

    String first = archivingService.validate("premiere.pdf", "sha-1");
    String second = archivingService.validate("deuxieme.pdf", "sha-2");

    assertThat(first).isEqualTo("divers/a-classer/2026-10-15.pdf");
    assertThat(second).isEqualTo("divers/a-classer/2026-10-15_2.pdf");
  }

  @Test
  void deletesTheInboxSubfolderWhenItBecomesEmpty() throws IOException {
    writeInboxFile("sousdossier/facture.pdf");
    saveChosenDate("sha-1", "sousdossier/facture.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));

    archivingService.validate("sousdossier/facture.pdf", "sha-1");

    assertThat(Files.exists(inboxRoot.resolve("sousdossier"))).isFalse();
    assertThat(Files.exists(inboxRoot)).isTrue();
  }

  @Test
  void keepsTheInboxSubfolderWhenItStillHasOtherDocuments() throws IOException {
    writeInboxFile("sousdossier/facture.pdf");
    writeInboxFile("sousdossier/autre.pdf");
    saveChosenDate("sha-1", "sousdossier/facture.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));

    archivingService.validate("sousdossier/facture.pdf", "sha-1");

    assertThat(Files.exists(inboxRoot.resolve("sousdossier/autre.pdf"))).isTrue();
  }

  @Test
  void twoConcurrentValidationsForTheSameDateNeverCollideOnTheSameName() throws Exception {
    writeInboxFile("premiere.pdf");
    writeInboxFile("deuxieme.pdf");
    saveChosenDate("sha-1", "premiere.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));
    saveChosenDate("sha-2", "deuxieme.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));

    CountDownLatch ready = new CountDownLatch(2);
    CountDownLatch go = new CountDownLatch(1);
    ExecutorService executor = Executors.newFixedThreadPool(2);
    try {
      var first =
          executor.submit(
              () -> {
                ready.countDown();
                go.await();
                return archivingService.validate("premiere.pdf", "sha-1");
              });
      var second =
          executor.submit(
              () -> {
                ready.countDown();
                go.await();
                return archivingService.validate("deuxieme.pdf", "sha-2");
              });
      ready.await();
      go.countDown();

      assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder("divers/a-classer/2026-10-15.pdf", "divers/a-classer/2026-10-15_2.pdf");
    } finally {
      executor.shutdownNow();
    }
  }

  @Test
  void validateRecordsUsageOfTheTypeAndRule() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                                        List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau",
                    null,
                    true))));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE du mois"), LocalDate.of(2026, 10, 15));

    archivingService.validate("facture.pdf", "sha-1");

    assertThat(usageStore.find("facture").orElseThrow().useCount()).isEqualTo(1);
    assertThat(usageStore.find("eau-swde").orElseThrow().useCount()).isEqualTo(1);
    assertThat(usageStore.find("eau-swde").orElseThrow().lastUsedAt()).isEqualTo(Instant.parse("2026-01-01T10:00:00Z"));
  }

  @Test
  void validateRecordsUsageOfARetainedTagAndItsCategoryButNotAnUnrelatedOne() throws IOException {
    Category habitation = new Category("habitation", "habitation", "#22c55e", true);
    Tag tag =
        new Tag(
            "rue-de-la-paix",
            "Rue de la Paix",
            "habitation",
            new ContainsExpression(List.of(List.of("rue de la paix"))),
            true);
    Tag otherTag = new Tag("avenue-louise", "Avenue Louise", "habitation", new ContainsExpression(List.of(List.of("avenue louise"))), true);
    Rule rule =
        new Rule(
            "eau-swde",
            "Eau SWDE",
                        List.of("facture"),
            new ContainsExpression(List.of(List.of("swde"))),
            "habitations/{habitation}",
            null,
            null,            List.of("habitation"),
            true);
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(rule),
            List.of(habitation),
            List.of(tag, otherTag)));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE rue de la paix"), LocalDate.of(2026, 10, 15));

    archivingService.validate("facture.pdf", "sha-1");

    assertThat(usageStore.find("rue-de-la-paix").orElseThrow().useCount()).isEqualTo(1);
    assertThat(usageStore.find("habitation").orElseThrow().useCount()).isEqualTo(1);
    assertThat(usageStore.find("avenue-louise")).isEmpty();
  }

  @Test
  void validateOfAFallbackDocumentRecordsNoRuleUsage() throws IOException {
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));

    archivingService.validate("facture.pdf", "sha-1");

    assertThat(usageStore.findAll()).isEmpty();
  }

  @Test
  void previewsTheSameArchivePathThatValidateWouldUse() throws IOException {
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));

    assertThat(archivingService.preview("facture.pdf", "sha-1")).contains("divers/a-classer/2026-10-15.pdf");
  }

  @Test
  void previewAccountsForANameAlreadyTakenInTheArchiveWithoutMovingAnything() throws IOException {
    writeInboxFile("premiere.pdf");
    writeInboxFile("deuxieme.pdf");
    saveChosenDate("sha-1", "premiere.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));
    saveChosenDate("sha-2", "deuxieme.pdf", ExtractedText.from(List.of()), LocalDate.of(2026, 10, 15));
    archivingService.validate("premiere.pdf", "sha-1");

    assertThat(archivingService.preview("deuxieme.pdf", "sha-2")).contains("divers/a-classer/2026-10-15_2.pdf");
    assertThat(Files.exists(inboxRoot.resolve("deuxieme.pdf"))).isTrue();
  }

  @Test
  void previewIsEmptyWithoutADateSelected() throws IOException {
    writeInboxFile("facture.pdf");
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", ExtractedText.from(List.of()), Instant.now()));

    assertThat(archivingService.preview("facture.pdf", "sha-1")).isEmpty();
  }

  @Test
  void previewIsEmptyWhenARequestedCategoryHasNoValue() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                                        List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "habitations/{habitation}",
                    null,
                    null,                    List.of("habitation"),
                    true)),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of()));
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture SWDE du mois"), LocalDate.of(2026, 10, 15));

    assertThat(archivingService.preview("facture.pdf", "sha-1")).isEmpty();
  }

  @Test
  void previewIsReadyEvenWhenNoRuleAppliesSinceValidateWouldFallBackAnyway() throws IOException {
    writeInboxFile("facture.pdf");
    saveChosenDate("sha-1", "facture.pdf", textOf("Facture Engie du mois"), LocalDate.of(2026, 10, 15));

    assertThat(archivingService.preview("facture.pdf", "sha-1")).contains("divers/a-classer/2026-10-15.pdf");
  }

  private void assertThatThrownByValidating(String relativePath, String sha256) {
    assertThatThrownBy(() -> archivingService.validate(relativePath, sha256)).isInstanceOf(IllegalStateException.class);
  }

  private void saveChosenDate(String sha256, String relativePath, ExtractedText text, LocalDate date) {
    analysisStore.save(
        Analysis.extracted(sha256, relativePath, text, Instant.now())
            .withUserChoices(new UserChoices(null, null, date)));
  }

  private void writeInboxFile(String relativePath) throws IOException {
    Path path = inboxRoot.resolve(relativePath);
    Files.createDirectories(path.getParent());
    Files.writeString(path, "contenu fictif");
  }

  private static ExtractedText textOf(String sentence) {
    List<Word> words =
        List.of(sentence.split(" ")).stream().map(word -> new Word(word, new Rectangle(0, 0, 1, 1))).toList();
    return ExtractedText.from(List.of(new Page(1, words)));
  }
}
