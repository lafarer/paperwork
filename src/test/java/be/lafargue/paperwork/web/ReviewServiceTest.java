package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.KeywordMatch;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.RuleCandidate;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.TextPosition;
import be.lafargue.paperwork.core.text.Word;
import be.lafargue.paperwork.extraction.TesseractAvailabilityCheck;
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
import java.util.Set;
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
            "fra+nld+eng",
            Duration.ofMinutes(5));
    reviewService =
        new ReviewService(
            analysisStore, definitionsStore, usageStore, clock, properties, new TesseractAvailabilityCheck(properties));
  }

  @Test
  void propositionForAnUnknownDocumentIsEmpty() {
    assertThat(reviewService.propositionFor("missing")).isEqualTo(Proposition.NONE);
  }

  @Test
  void propositionForADocumentNotYetExtractedHasNoCandidatesButKeepsASavedChoice() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    Analysis waiting =
        Analysis.waiting("sha-1", "facture.pdf", Instant.now()).withUserChoices(new UserChoices("facture"));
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
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices()).isEqualTo(new UserChoices("facture"));
    assertThat(definitionsStore.current().types()).hasSize(1);
  }

  @Test
  void choosingAnUnknownNameCreatesANewTypeWithNoKeywords() throws IOException {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    reviewService.chooseType("sha-1", "Nouveau Type");

    Type created = definitionsStore.current().types().get(0);
    assertThat(created.name()).isEqualTo("Nouveau Type");
    assertThat(created.keywords()).isEmpty();
    assertThat(created.active()).isTrue();
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTypeSavesItsKeywordsAndSelectsItForTheCurrentDocument() throws IOException {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    Proposition proposition = reviewService.createType("sha-1", "Avis d'echeance", "echeance, avis");

    Type created = definitionsStore.current().types().get(0);
    assertThat(created.name()).isEqualTo("Avis d'echeance");
    assertThat(created.keywords()).containsExactly("echeance", "avis");
    assertThat(proposition.selectedType()).isEqualTo("Avis d'echeance");
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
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
            .withUserChoices(new UserChoices("facture")));

    Proposition proposition = reviewService.chooseType("sha-1", "  ");

    assertThat(proposition.selectedType()).isNull();
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().typeId()).isNull();
  }

  @Test
  void choosingARuleSavesItAndKeepsTheTypeChoice() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture")));

    Proposition proposition = reviewService.chooseRule("sha-1", "eau-swde");

    assertThat(proposition.selectedRuleId()).isEqualTo("eau-swde");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices())
        .isEqualTo(new UserChoices("facture", "eau-swde"));
  }

  @Test
  void clearingTheRuleSavesANullChoiceAndRemembersItAsAnExplicitRefusal() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", "eau-swde")));

    Proposition proposition = reviewService.chooseRule("sha-1", " ");

    UserChoices saved = analysisStore.find("sha-1").orElseThrow().userChoices();
    assertThat(saved.ruleId()).isNull();
    assertThat(saved.ruleExplicitlyCleared()).isTrue();
    // The sole candidate ("eau-swde") is not silently reselected despite the explicit "Aucune".
    assertThat(proposition.ruleCandidates()).hasSize(1);
    assertThat(proposition.selectedRuleId()).isNull();
  }

  @Test
  void choosingARealCandidateRuleClearsAnEarlierExplicitRefusal() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", null, null, Map.of(), null, true)));

    reviewService.chooseRule("sha-1", "eau-swde");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleExplicitlyCleared()).isFalse();
  }

  @Test
  void choosingAManualRuleClearsAnEarlierExplicitRefusal() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", null, null, Map.of(), null, true)));

    reviewService.chooseManualRule("sha-1", "autre");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleExplicitlyCleared()).isFalse();
  }

  /**
   * The review has no "Aucune" item of its own among the candidates - the combobox's own
   * "show-clear" is the only way left to explicitly land on "no rule", so clearing a manual
   * choice (blank {@code manualRuleId}) must count as that same explicit refusal, exactly like
   * "Aucune" used to for {@link ReviewService#chooseRule}.
   */
  @Test
  void clearingAManualRuleCountsAsAnExplicitRefusalAndBlocksSoleCandidatePreselection() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", null, null, Map.of(), "autre")));

    Proposition proposition = reviewService.chooseManualRule("sha-1", " ");

    UserChoices saved = analysisStore.find("sha-1").orElseThrow().userChoices();
    assertThat(saved.manualRuleId()).isNull();
    assertThat(saved.ruleExplicitlyCleared()).isTrue();
    assertThat(proposition.ruleCandidates()).hasSize(1);
    assertThat(proposition.selectedRuleId()).isNull();
  }

  @Test
  void choosingAManualRuleWinsEvenWithoutMatchingAndClearsTheCandidateChoice() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true)),
            // Wrong type for this document ("paie") - never a candidate, matchRules excludes it outright.
            List.of(new Rule("autre", "Autre règle", List.of("paie"), null, "divers/autre", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", "eau-swde")));

    Proposition proposition = reviewService.chooseManualRule("sha-1", "autre");

    assertThat(proposition.ruleCandidates()).isEmpty();
    assertThat(proposition.selectedRuleId()).isEqualTo("autre");
    UserChoices saved = analysisStore.find("sha-1").orElseThrow().userChoices();
    assertThat(saved.ruleId()).isNull();
    assertThat(saved.manualRuleId()).isEqualTo("autre");
  }

  @Test
  void clearingTheManualRuleSavesANullChoice() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", null, null, Map.of(), "autre")));

    reviewService.chooseManualRule("sha-1", " ");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().manualRuleId()).isNull();
  }

  @Test
  void choosingACandidateRuleClearsAPreviousManualChoice() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", null, null, Map.of(), "autre")));

    reviewService.chooseRule("sha-1", "eau-swde");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().manualRuleId()).isNull();
  }

  @Test
  void manualRuleCandidateIsEmptyWhenTheSelectedRuleIsAlreadyACandidate() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", "eau-swde")));

    Proposition proposition = reviewService.propositionFor("sha-1");

    assertThat(reviewService.manualRuleCandidate(proposition)).isEmpty();
  }

  @Test
  void manualRuleCandidateComputesItsOwnPreviewOutsideMatchingConditions() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("autre", "Autre règle", List.of("paie"), null, "divers/autre/{annee}", null, true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", null, LocalDate.of(2026, 10, 15), Map.of(), "autre")));

    Proposition proposition = reviewService.propositionFor("sha-1");

    assertThat(reviewService.manualRuleCandidate(proposition))
        .map(candidate -> candidate.pathPreview() + "/" + candidate.fileNamePreview())
        .contains("divers/autre/2026/2026-10-15_facture");
  }

  @Test
  void searchRulesExcludesCandidatesNormalizesAndOrdersByUsage() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true),
                new Rule(
                    "eau-vmw",
                    "Eau VMW",
                    List.of("facture"),
                    new ContainsExpression(List.of(List.of("vmw"))),
                    "divers/eau-vmw",
                    null,
                    true),
                new Rule(
                    "electricite",
                    "Electricite",
                    List.of("facture"),
                    new ContainsExpression(List.of(List.of("electricite"))),
                    "divers/elec",
                    null,
                    true))));
    usageStore.recordUsage(Set.of("eau-vmw"), Instant.now());
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture")));
    Proposition proposition = reviewService.propositionFor("sha-1");
    assertThat(proposition.ruleCandidates()).extracting("id").containsExactly("eau-swde");

    List<String> results = reviewService.searchRules(proposition, "eau").stream().map(RuleCandidate::id).toList();

    // "eau-swde" is already a candidate (excluded here) ; "eau-vmw" has a use, so it ranks first.
    assertThat(results).containsExactly("eau-vmw");
    assertThat(reviewService.searchRules(proposition, "ÉLECTRICITÉ").stream().map(RuleCandidate::id).toList())
        .containsExactly("electricite");
  }

  @Test
  void choosingADateSavesItAndKeepsTheTypeAndRuleChoices() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", "eau-swde")));

    Proposition proposition = reviewService.chooseDate("sha-1", "2026-10-15");

    assertThat(proposition.selectedDate()).isEqualTo(LocalDate.of(2026, 10, 15));
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices())
        .isEqualTo(new UserChoices("facture", "eau-swde", LocalDate.of(2026, 10, 15)));
  }

  @Test
  void clearingTheDateSavesANullChoice() {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now())
            .withUserChoices(new UserChoices("facture", "eau-swde", LocalDate.of(2026, 10, 15))));

    reviewService.chooseDate("sha-1", " ");

    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().date()).isNull();
  }

  @Test
  void createRulePersistsItAndSelectsItForTheCurrentDocument() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    Proposition proposition =
        reviewService.createRule("sha-1", "Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.typeIds()).containsExactly("facture");
    assertThat(created.path()).isEqualTo("divers/eau");
    assertThat(created.fileName()).isNull();
    assertThat(created.preferredDateLabel()).isNull();
    assertThat(proposition.selectedRuleId()).isEqualTo(created.id());
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isEqualTo(created.id());
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().typeId()).isEqualTo("facture");
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createRuleWorksWithoutAPreviouslySelectedTypeAndSelectsItForTheDocument() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("un document sans mot-cle"), Instant.now()));

    reviewService.createRule("sha-1", "Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().typeId()).isEqualTo("facture");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isEqualTo(created.id());
  }

  @Test
  void createRuleRejectsAnUnknownType() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    assertThatThrownBy(
            () -> reviewService.createRule("sha-1", "Eau SWDE", List.of("inconnu"), "swde", false, "divers/eau", null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void updateRuleCanChangeTheTypeAndTheDocumentFollows() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));
    reviewService.createRule("sha-1", "Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();

    reviewService.updateRule(
        "sha-1", ruleId, "Eau SWDE", List.of("paie"), "swde", false, "divers/eau", null, null, null);

    Rule updated = definitionsStore.current().ruleById(ruleId).orElseThrow();
    assertThat(updated.typeIds()).containsExactly("paie");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().typeId()).isEqualTo("paie");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().ruleId()).isEqualTo(ruleId);
  }

  @Test
  void updateRuleRejectsAnUnknownType() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));
    reviewService.createRule("sha-1", "Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();

    assertThatThrownBy(
            () ->
                reviewService.updateRule(
                    "sha-1", ruleId, "Eau SWDE", List.of("inconnu"), "swde", false, "divers/eau", null, null, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void createRuleParsesACommaSeparatedContainsAsOneAndGroup() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture engie borne de recharge"), Instant.now()));

    reviewService.createRule(
        "sha-1", "Recharge Kia Engie", List.of("facture"), "engie, borne de recharge", false, "vehicules/entretien", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.contains().alternatives()).containsExactly(List.of("engie", "borne de recharge"));
  }

  @Test
  void createRuleParsesACommaSeparatedContainsAsSeparateAlternativesInAnyMode() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture electrabel du mois"), Instant.now()));

    reviewService.createRule(
        "sha-1", "Electricite", List.of("facture"), "engie, electrabel", true, "divers/energie", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.contains().alternatives()).containsExactly(List.of("engie"), List.of("electrabel"));
  }

  @Test
  void createRuleSavesThePreferredDateLabelWhenGiven() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.createRule(
        "sha-1", "Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, "Periode du", null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.preferredDateLabel()).isEqualTo("Periode du");
  }

  @Test
  void choosingATagByNameSavesItsIdAndKeepsOtherChoices() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of(
                new Tag(
                    "rue-de-la-paix",
                    "Rue de la Paix",
                    "habitation",
                    new ContainsExpression(List.of(List.of("rue de la paix"))),
                    true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now())
            .withUserChoices(new UserChoices("facture")));

    Proposition proposition = reviewService.chooseTag("sha-1", "habitation", "Rue de la Paix");

    assertThat(proposition.selectedType()).isEqualTo("Facture");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().tagChoices())
        .containsEntry("habitation", "rue-de-la-paix");
  }

  @Test
  void choosingATagWithAnUnknownNameKeepsItAsFreeText() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Category("habitation", "habitation", "#22c55e", true)), List.of()));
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
            Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Category("habitation", "habitation", "#22c55e", true)), List.of()));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now()));

    reviewService.createTag("sha-1", "habitation", "Rue de la Paix", "rue de la paix, bruxelles", false);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.categoryId()).isEqualTo("habitation");
    assertThat(created.searchValues().alternatives()).containsExactly(List.of("rue de la paix", "bruxelles"));
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().tagChoices())
        .containsEntry("habitation", created.id());
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTagParsesACommaSeparatedSearchValuesAsSeparateAlternativesInAnyMode() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Category("personne", "personne", "#22c55e", true)), List.of()));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now()));

    reviewService.createTag("sha-1", "personne", "Eric", "eric, e. lafargue", true);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.searchValues().alternatives()).containsExactly(List.of("eric"), List.of("e. lafargue"));
  }

  @Test
  void createTagOfAnUnknownCategoryFails() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture sans rapport"), Instant.now()));

    assertThatThrownBy(() -> reviewService.createTag("sha-1", "inconnu", "Rue de la Paix", "rue de la paix", false))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void createRuleSavesRequestedCategories() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.createRule(
        "sha-1", "Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, List.of("personne", "habitation"));

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.requestedCategories()).containsExactly("personne", "habitation");
  }

  @Test
  void createRuleAllowsAnEmptyContains() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.createRule(
        "sha-1", "Facture generique", List.of("facture"), "", false, "divers/a-classer", null, null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.contains()).isNull();
  }

  @Test
  void creatingATypeOrARuleNeverErasesExistingCategoriesAndTags() throws IOException {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of(
                new Tag(
                    "rue-de-la-paix",
                    "Rue de la Paix",
                    "habitation",
                    new ContainsExpression(List.of(List.of("rue de la paix"))),
                    true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("facture swde du mois"), Instant.now()));

    reviewService.chooseType("sha-1", "Facture");
    reviewService.createRule(
        "sha-1", "Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);

    assertThat(definitionsStore.current().categories()).hasSize(1);
    assertThat(definitionsStore.current().tags()).hasSize(1);
  }

  @Test
  void highlightsForCoversTheMatchedTypeKeywordTagValueAndDate() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Category("emetteur", "emetteur", "#22c55e", true)),
            List.of(new Tag("swde", "SWDE", "emetteur", new ContainsExpression(List.of(List.of("swde"))), true))));
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("Facture swde le 15 octobre 2026"), Instant.now()));

    List<Highlight> highlights = reviewService.highlightsFor("sha-1");

    assertThat(highlights).filteredOn(h -> h.kind().equals("type")).hasSize(1);
    assertThat(highlights)
        .filteredOn(h -> h.kind().equals("tag"))
        .hasSize(1)
        .allSatisfy(h -> {
          assertThat(h.categoryId()).isEqualTo("emetteur");
          assertThat(h.color()).isEqualTo("#22c55e");
        });
    assertThat(highlights)
        .filteredOn(h -> h.kind().equals("date"))
        .extracting(Highlight::dateValue)
        .containsOnly(LocalDate.of(2026, 10, 15));
  }

  @Test
  void highlightsForGivesOneTypeCandidateKeyPerTypeRegardlessOfWhichKeywordMatched() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture", "invoice"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Facture et invoice du mois"), Instant.now()));

    List<Highlight> highlights = reviewService.highlightsFor("sha-1");

    assertThat(highlights).filteredOn(h -> h.kind().equals("type")).extracting(Highlight::candidateKey).containsOnly("Facture");
  }

  @Test
  void detectedTextOfJoinsDistinctOriginalOccurrencesAndDropsDuplicates() {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Facture FACTURE Dupont"), Instant.now()));

    String detected =
        reviewService.detectedTextOf(
            "sha-1",
            List.of(new TextPosition(1, 0, 0), new TextPosition(1, 0, 0), new TextPosition(1, 1, 1), new TextPosition(1, 2, 2)));

    assertThat(detected).isEqualTo("Facture, FACTURE, Dupont");
  }

  @Test
  void detectedTextOfIsEmptyForAnUnknownDocument() {
    assertThat(reviewService.detectedTextOf("missing", List.of(new TextPosition(1, 0, 0)))).isEmpty();
  }

  @Test
  void highlightsForIsEmptyBeforeExtraction() {
    analysisStore.save(Analysis.waiting("sha-1", "facture.pdf", Instant.now()));

    assertThat(reviewService.highlightsFor("sha-1")).isEmpty();
  }

  @Test
  void textHighlightsForMarksTypeAndTagWordsAndGroupsThePlainOnesTogether() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Category("personne", "Personne", "#3b82f6", true)),
            List.of(new Tag("dupont", "Dupont", "personne", new ContainsExpression(List.of(List.of("dupont"))), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Facture Dupont habite ici"), Instant.now()));

    List<HighlightedPageText> pages = reviewService.textHighlightsFor("sha-1");

    assertThat(pages).hasSize(1);
    assertThat(pages.get(0).segments())
        .extracting(TextSegment::text, TextSegment::kind)
        .containsExactly(tuple("Facture", "type"), tuple(" Dupont", "tag"), tuple(" habite ici", null));
  }

  /**
   * Unlike {@code highlightsFor} (the image overlay, only the selected candidate's own highlight
   * wins the "active" badge, the rest start hidden), the extracted text always shows every
   * detected occurrence regardless of selection - there is only one highlight-toggle eye per
   * field (the selected value's), so a non-selected candidate would otherwise never show here.
   */
  @Test
  void textHighlightsForShowsEveryOccurrenceRegardlessOfWhichOneIsSelected() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture", "invoice"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Facture et invoice du mois"), Instant.now()));

    List<TextSegment> segments = reviewService.textHighlightsFor("sha-1").get(0).segments();

    assertThat(segments).filteredOn(segment -> "type".equals(segment.kind())).extracting(TextSegment::text).containsExactly(
        "Facture", " invoice");
  }

  @Test
  void textHighlightsForIsEmptyBeforeExtraction() {
    analysisStore.save(Analysis.waiting("sha-1", "facture.pdf", Instant.now()));

    assertThat(reviewService.textHighlightsFor("sha-1")).isEmpty();
  }

  private static ExtractedText textOf(String sentence) {
    List<Word> words =
        List.of(sentence.split(" ")).stream().map(word -> new Word(word, new Rectangle(0, 0, 1, 1))).toList();
    return ExtractedText.from(List.of(new Page(1, words)));
  }
}
