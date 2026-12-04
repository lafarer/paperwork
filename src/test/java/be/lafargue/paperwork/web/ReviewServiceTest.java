package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Genre;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.KeywordMatch;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.TextPosition;
import be.lafargue.paperwork.core.text.Word;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.InMemoryAnalysisStore;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReviewServiceTest {

  private InMemoryAnalysisStore analysisStore;
  private InMemoryDefinitionsStore definitionsStore;
  private InMemoryUsageStore usageStore;
  private ReviewService reviewService;

  @BeforeEach
  void setUp() {
    analysisStore = new InMemoryAnalysisStore();
    definitionsStore = new InMemoryDefinitionsStore();
    usageStore = new InMemoryUsageStore();
    Clock clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
    PaperworkProperties properties =
        new PaperworkProperties(
            "/inbox",
            List.of(".*", "._*", "@eaDir", "#recycle", "Thumbs.db", "desktop.ini"),
            Duration.ofSeconds(5),
            Duration.ofSeconds(5),
            "/archive",
            "divers/a-classer",
            "/data",
            Duration.ofSeconds(5),
            2,
            Duration.ofSeconds(120),
            "tesseract",
            "fra+nld+eng");
    reviewService = new ReviewService(analysisStore, definitionsStore, usageStore, clock, properties);
  }

  @Test
  void propositionForAnUnknownDocumentIsEmpty() {
    assertThat(reviewService.propositionFor("missing")).isEqualTo(Proposition.NONE);
  }

  @Test
  void propositionForADocumentNotYetExtractedHasNoCandidatesButKeepsASavedChoice() {
    Analysis waiting =
        Analysis.waiting("sha-1", "facture.pdf", Instant.now()).withUserChoices(new UserChoices("Facture"));
    analysisStore.save(waiting);

    Proposition proposition = reviewService.propositionFor("sha-1");

    assertThat(proposition.typeCandidates()).isEmpty();
    assertThat(proposition.selectedType()).isEqualTo("Facture");
  }

  @Test
  void propositionForAnExtractedDocumentDetectsTypes() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Voici votre facture"), Instant.now()));

    Proposition proposition = reviewService.propositionFor("sha-1");

    assertThat(proposition.typeCandidates())
        .containsExactly(
            new TypeCandidate("Facture", List.of(new KeywordMatch("facture", List.of(new TextPosition(1, 2, 2))))));
    assertThat(proposition.selectedType()).isEqualTo("Facture");
  }

  @Test
  void choosingAnExistingTypeSavesItAndDoesNotDuplicateTheDefinition() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    Proposition proposition = reviewService.chooseType("sha-1", "Facture");

    assertThat(proposition.selectedType()).isEqualTo("Facture");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices()).isEqualTo(new UserChoices("Facture"));
    assertThat(definitionsStore.current().types()).hasSize(1);
  }

  @Test
  void choosingAnUnknownNameCreatesANewTypeWithNoKeywords() throws IOException {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    reviewService.chooseType("sha-1", "Nouveau Type");

    Type created = definitionsStore.current().types().get(0);
    assertThat(created.id()).isEqualTo("nouveau-type");
    assertThat(created.name()).isEqualTo("Nouveau Type");
    assertThat(created.keywords()).isEmpty();
    assertThat(created.active()).isTrue();
    assertThat(usageStore.find("nouveau-type").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTypeSavesItsKeywordsAndSelectsItForTheCurrentDocument() throws IOException {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    Proposition proposition = reviewService.createType("sha-1", "Avis d'echeance", "echeance, avis");

    Type created = definitionsStore.current().types().get(0);
    assertThat(created.id()).isEqualTo("avis-d-echeance");
    assertThat(created.keywords()).containsExactly("echeance", "avis");
    assertThat(proposition.selectedType()).isEqualTo("Avis d'echeance");
    assertThat(usageStore.find("avis-d-echeance").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTypeOfAnExistingNameReusesItInsteadOfDuplicating() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    reviewService.createType("sha-1", "Facture", "invoice");

    assertThat(definitionsStore.current().types()).hasSize(1);
    assertThat(definitionsStore.current().types().get(0).keywords()).containsExactly("facture");
  }

  @Test
  void clearingTheTypeSavesANullChoice() throws IOException {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now())
            .withUserChoices(new UserChoices("Facture")));

    Proposition proposition = reviewService.chooseType("sha-1", "  ");

    assertThat(proposition.selectedType()).isNull();
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().type()).isNull();
  }

  @Test
  void choosingARuleSavesItAndKeepsTheTypeChoice() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", "facture", new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("Facture")));

    Proposition proposition = reviewService.chooseRule("sha-1", "eau-swde");

    assertThat(proposition.selectedRuleId()).isEqualTo("eau-swde");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices())
        .isEqualTo(new UserChoices("Facture", "eau-swde"));
  }

  @Test
  void clearingTheRuleSavesANullChoice() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("Facture", "eau-swde")));

    reviewService.chooseRule("sha-1", " ");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isNull();
  }

  @Test
  void choosingADateSavesItAndKeepsTheTypeAndRuleChoices() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("Facture", "eau-swde")));

    Proposition proposition = reviewService.chooseDate("sha-1", "2026-10-15");

    assertThat(proposition.selectedDate()).isEqualTo(LocalDate.of(2026, 10, 15));
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices())
        .isEqualTo(new UserChoices("Facture", "eau-swde", LocalDate.of(2026, 10, 15)));
  }

  @Test
  void clearingTheDateSavesANullChoice() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("Facture", "eau-swde", LocalDate.of(2026, 10, 15))));

    reviewService.chooseDate("sha-1", " ");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().date()).isNull();
  }

  @Test
  void testRuleReportsAMatchOnTheCurrentDocumentAndCountsOtherMatchingDocumentsOfTheSameType() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));
    analysisStore.save(Analysis.extracted("sha-2", "autre.pdf", textOf("facture swde encore"), Instant.now()));
    analysisStore.save(Analysis.extracted("sha-3", "sans-rapport.pdf", textOf("facture engie"), Instant.now()));

    RuleTestResult result = reviewService.testRule("sha-1", "swde", false);

    assertThat(result.matchesCurrentDocument()).isTrue();
    assertThat(result.otherMatchCount()).isEqualTo(1);
  }

  @Test
  void testRuleStillMatchesTheCurrentDocumentWithoutASelectedType() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));
    analysisStore.save(Analysis.extracted("sha-2", "autre.pdf", textOf("facture swde encore"), Instant.now()));

    RuleTestResult result = reviewService.testRule("sha-1", "swde", false);

    assertThat(result.matchesCurrentDocument()).isTrue();
    assertThat(result.otherMatchCount()).isZero();
  }

  @Test
  void testRuleMatchesAnyOfTheCommaSeparatedTextsWhenInAnyMode() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture electrabel du mois"), Instant.now()));

    RuleTestResult allMode = reviewService.testRule("sha-1", "engie, electrabel", false);
    RuleTestResult anyMode = reviewService.testRule("sha-1", "engie, electrabel", true);

    assertThat(allMode.matchesCurrentDocument()).isFalse();
    assertThat(anyMode.matchesCurrentDocument()).isTrue();
  }

  @Test
  void createRulePersistsItAndSelectsItForTheCurrentDocument() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    Proposition proposition = reviewService.createRule("sha-1", "Eau SWDE", "facture", "swde", false, "divers/eau", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.id()).isEqualTo("eau-swde");
    assertThat(created.typeId()).isEqualTo("facture");
    assertThat(created.path()).isEqualTo("divers/eau");
    assertThat(created.fileName()).isNull();
    assertThat(created.preferredDateLabel()).isNull();
    assertThat(proposition.selectedRuleId()).isEqualTo("eau-swde");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isEqualTo("eau-swde");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().type()).isEqualTo("Facture");
    assertThat(usageStore.find("eau-swde").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createRuleWorksWithoutAPreviouslySelectedTypeAndSelectsItForTheDocument() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("un document sans mot-cle"), Instant.now()));

    reviewService.createRule("sha-1", "Eau SWDE", "facture", "swde", false, "divers/eau", null, null, null);

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().type()).isEqualTo("Facture");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isEqualTo("eau-swde");
  }

  @Test
  void createRuleRejectsAnUnknownType() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    assertThatThrownBy(() -> reviewService.createRule("sha-1", "Eau SWDE", "inconnu", "swde", false, "divers/eau", null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void updateRuleCanChangeTheTypeAndTheDocumentFollows() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));
    reviewService.createRule("sha-1", "Eau SWDE", "facture", "swde", false, "divers/eau", null, null, null);

    reviewService.updateRule("sha-1", "eau-swde", "Eau SWDE", "paie", "swde", false, "divers/eau", null, null, null);

    Rule updated = definitionsStore.current().ruleById("eau-swde").orElseThrow();
    assertThat(updated.typeId()).isEqualTo("paie");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().type()).isEqualTo("Fiche de paie");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isEqualTo("eau-swde");
  }

  @Test
  void updateRuleRejectsAnUnknownType() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));
    reviewService.createRule("sha-1", "Eau SWDE", "facture", "swde", false, "divers/eau", null, null, null);

    assertThatThrownBy(
            () -> reviewService.updateRule("sha-1", "eau-swde", "Eau SWDE", "inconnu", "swde", false, "divers/eau", null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void createRuleParsesACommaSeparatedContainsAsOneAndGroup() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture engie borne de recharge"), Instant.now()));

    reviewService.createRule(
        "sha-1", "Recharge Kia Engie", "facture", "engie, borne de recharge", false, "vehicules/entretien", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.contains().alternatives()).containsExactly(List.of("engie", "borne de recharge"));
  }

  @Test
  void createRuleParsesACommaSeparatedContainsAsSeparateAlternativesInAnyMode() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture electrabel du mois"), Instant.now()));

    reviewService.createRule("sha-1", "Electricite", "facture", "engie, electrabel", true, "divers/energie", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.contains().alternatives()).containsExactly(List.of("engie"), List.of("electrabel"));
  }

  @Test
  void createRuleSavesThePreferredDateLabelWhenGiven() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.createRule("sha-1", "Eau SWDE", "facture", "swde", false, "divers/eau", null, "Periode du", null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.preferredDateLabel()).isEqualTo("Periode du");
  }

  @Test
  void choosingATagByNameSavesItsIdAndKeepsOtherChoices() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Genre("habitation", "habitation", "#22c55e", true)),
            List.of(
                new Tag(
                    "rue-de-la-paix",
                    "Rue de la Paix",
                    "habitation",
                    new ContainsExpression(List.of(List.of("rue de la paix"))),
                    true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now())
            .withUserChoices(new UserChoices("Facture")));

    Proposition proposition = reviewService.chooseTag("sha-1", "habitation", "Rue de la Paix");

    assertThat(proposition.selectedType()).isEqualTo("Facture");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().tagChoices())
        .containsEntry("habitation", "rue-de-la-paix");
  }

  @Test
  void choosingATagWithAnUnknownNameKeepsItAsFreeText() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Genre("habitation", "habitation", "#22c55e", true)), List.of()));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now()));

    reviewService.chooseTag("sha-1", "habitation", "Une maison inconnue");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().tagChoices())
        .containsEntry("habitation", "Une maison inconnue");
  }

  @Test
  void clearingATagRemovesItFromTheChoices() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now())
            .withUserChoices(new UserChoices(null, null, null, Map.of("habitation", "rue-de-la-paix"))));

    reviewService.chooseTag("sha-1", "habitation", " ");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().tagChoices()).isEmpty();
  }

  @Test
  void createTagPersistsItAndSelectsItForTheCurrentDocument() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Genre("habitation", "habitation", "#22c55e", true)), List.of()));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now()));

    reviewService.createTag("sha-1", "habitation", "Rue de la Paix", "rue de la paix, bruxelles", false);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.id()).isEqualTo("rue-de-la-paix");
    assertThat(created.genreId()).isEqualTo("habitation");
    assertThat(created.searchValues().alternatives()).containsExactly(List.of("rue de la paix", "bruxelles"));
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().tagChoices())
        .containsEntry("habitation", "rue-de-la-paix");
    assertThat(usageStore.find("rue-de-la-paix").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTagParsesACommaSeparatedSearchValuesAsSeparateAlternativesInAnyMode() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Genre("personne", "personne", "#22c55e", true)), List.of()));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now()));

    reviewService.createTag("sha-1", "personne", "Eric", "eric, e. lafargue", true);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.searchValues().alternatives()).containsExactly(List.of("eric"), List.of("e. lafargue"));
  }

  @Test
  void createTagOfAnUnknownGenreFails() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now()));

    assertThatThrownBy(() -> reviewService.createTag("sha-1", "inconnu", "Rue de la Paix", "rue de la paix", false))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void createRuleSavesRequestedGenres() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.createRule("sha-1", "Eau SWDE", "facture", "swde", false, "divers/eau", null, null, List.of("personne", "habitation"));

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.requestedGenres()).containsExactly("personne", "habitation");
  }

  @Test
  void createRuleAllowsAnEmptyContains() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.createRule("sha-1", "Facture generique", "facture", "", false, "divers/a-classer", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.contains()).isNull();
  }

  @Test
  void creatingATypeOrARuleNeverErasesExistingGenresAndTags() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Genre("habitation", "habitation", "#22c55e", true)),
            List.of(
                new Tag(
                    "rue-de-la-paix",
                    "Rue de la Paix",
                    "habitation",
                    new ContainsExpression(List.of(List.of("rue de la paix"))),
                    true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.chooseType("sha-1", "Facture");
    reviewService.createRule("sha-1", "Eau SWDE", "facture", "swde", false, "divers/eau", null, null, null);

    assertThat(definitionsStore.current().genres()).hasSize(1);
    assertThat(definitionsStore.current().tags()).hasSize(1);
  }

  @Test
  void highlightsForCoversTheMatchedTypeKeywordTagValueAndDate() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Genre("emetteur", "emetteur", "#22c55e", true)),
            List.of(new Tag("swde", "SWDE", "emetteur", new ContainsExpression(List.of(List.of("swde"))), true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("Facture swde le 15 octobre 2026"), Instant.now()));

    List<Highlight> highlights = reviewService.highlightsFor("sha-1");

    assertThat(highlights).filteredOn(h -> h.kind().equals("type")).hasSize(1);
    assertThat(highlights)
        .filteredOn(h -> h.kind().equals("tag"))
        .hasSize(1)
        .allSatisfy(h -> {
          assertThat(h.genreId()).isEqualTo("emetteur");
          assertThat(h.color()).isEqualTo("#22c55e");
        });
    assertThat(highlights)
        .filteredOn(h -> h.kind().equals("date"))
        .extracting(Highlight::dateValue)
        .containsOnly(LocalDate.of(2026, 10, 15));
  }

  @Test
  void highlightsForIsEmptyBeforeExtraction() {
    analysisStore.save(Analysis.waiting("sha-1", "facture.pdf", Instant.now()));

    assertThat(reviewService.highlightsFor("sha-1")).isEmpty();
  }

  private static ExtractedText textOf(String sentence) {
    List<Word> words =
        List.of(sentence.split(" ")).stream().map(word -> new Word(word, new Rectangle(0, 0, 1, 1))).toList();
    return ExtractedText.from(List.of(new Page(1, words)));
  }
}
