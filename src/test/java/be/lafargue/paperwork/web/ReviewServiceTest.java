package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.InMemoryAnalysisStore;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReviewServiceTest {

  private InMemoryAnalysisStore analysisStore;
  private InMemoryDefinitionsStore definitionsStore;
  private ReviewService reviewService;

  @BeforeEach
  void setUp() {
    analysisStore = new InMemoryAnalysisStore();
    definitionsStore = new InMemoryDefinitionsStore();
    Clock clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
    reviewService = new ReviewService(analysisStore, definitionsStore, clock);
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

    assertThat(proposition.typeCandidates()).containsExactly(new TypeCandidate("Facture", 1));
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

    RuleTestResult result = reviewService.testRule("sha-1", "swde");

    assertThat(result.matchesCurrentDocument()).isTrue();
    assertThat(result.otherMatchCount()).isEqualTo(1);
  }

  @Test
  void testRuleWithoutASelectedTypeMatchesNothing() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    RuleTestResult result = reviewService.testRule("sha-1", "swde");

    assertThat(result.matchesCurrentDocument()).isFalse();
    assertThat(result.otherMatchCount()).isZero();
  }

  @Test
  void createRulePersistsItAndSelectsItForTheCurrentDocument() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    Proposition proposition = reviewService.createRule("sha-1", "Eau SWDE", "swde", "divers/eau", null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.id()).isEqualTo("eau-swde");
    assertThat(created.typeId()).isEqualTo("facture");
    assertThat(created.path()).isEqualTo("divers/eau");
    assertThat(created.fileName()).isNull();
    assertThat(created.preferredDateLabel()).isNull();
    assertThat(proposition.selectedRuleId()).isEqualTo("eau-swde");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isEqualTo("eau-swde");
  }

  @Test
  void createRuleParsesACommaSeparatedContainsAsOneAndGroup() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture engie borne de recharge"), Instant.now()));

    reviewService.createRule("sha-1", "Recharge Kia Engie", "engie, borne de recharge", "vehicules/entretien", null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.contains().alternatives()).containsExactly(List.of("engie", "borne de recharge"));
  }

  @Test
  void createRuleSavesThePreferredDateLabelWhenGiven() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.createRule("sha-1", "Eau SWDE", "swde", "divers/eau", null, "Periode du");

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.preferredDateLabel()).isEqualTo("Periode du");
  }

  private static ExtractedText textOf(String sentence) {
    List<Word> words =
        List.of(sentence.split(" ")).stream().map(word -> new Word(word, new Rectangle(0, 0, 1, 1))).toList();
    return ExtractedText.from(List.of(new Page(1, words)));
  }
}
