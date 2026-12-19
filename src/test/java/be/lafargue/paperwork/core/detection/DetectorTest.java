package be.lafargue.paperwork.core.detection;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import java.util.Map;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.TextPosition;
import be.lafargue.paperwork.core.text.Word;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DetectorTest {

  private static final UserChoices NO_CHOICE = UserChoices.NONE;
  private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

  @Test
  void noCandidateWhenNoKeywordIsFound() {
    ExtractedText text = textOf("Courrier sans rapport");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture", "invoice"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.typeCandidates()).isEmpty();
    assertThat(proposition.selectedType()).isNull();
  }

  @Test
  void preselectsTheOnlyTypeFound() {
    ExtractedText text = textOf("Voici votre facture du mois");
    Definitions definitions =
        definitionsOf(type("facture", "Facture", "facture", "invoice"), type("paie", "Fiche de paie", "fiche de paie"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.typeCandidates())
        .containsExactly(
            new TypeCandidate("Facture", List.of(new KeywordMatch("facture", List.of(new TextPosition(1, 2, 2))))));
    assertThat(proposition.selectedType()).isEqualTo("Facture");
  }

  @Test
  void countsDistinctKeywordsNotOccurrences() {
    ExtractedText text = textOf("Facture facture facture, voir aussi invoice");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture", "invoice"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.typeCandidates())
        .containsExactly(
            new TypeCandidate(
                "Facture",
                List.of(
                    new KeywordMatch(
                        "facture",
                        List.of(new TextPosition(1, 0, 0), new TextPosition(1, 1, 1), new TextPosition(1, 2, 2))),
                    new KeywordMatch("invoice", List.of(new TextPosition(1, 5, 5))))));
  }

  @Test
  void matchesAMultiWordKeywordAtWordBoundaries() {
    ExtractedText text = textOf("Ceci est une fiche de paie du mois");
    Definitions definitions = definitionsOf(type("paie", "Fiche de paie", "fiche de paie"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.selectedType()).isEqualTo("Fiche de paie");
  }

  @Test
  void doesNotMatchAKeywordInsideALongerWord() {
    ExtractedText text = textOf("Facturation mensuelle du service");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.typeCandidates()).isEmpty();
  }

  @Test
  void matchingIsAccentAndCaseInsensitive() {
    ExtractedText text = textOf("ÉLECTRICITÉ - avis de paiement");
    Definitions definitions = definitionsOf(type("electricite", "Électricité", "électricité"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.selectedType()).isEqualTo("Électricité");
  }

  @Test
  void aTieBetweenTwoTypesPreselectsNone() {
    ExtractedText text = textOf("facture avis echeance");
    Definitions definitions =
        definitionsOf(type("facture", "Facture", "facture"), type("echeance", "Avis d'echeance", "avis echeance"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.typeCandidates()).hasSize(2);
    assertThat(proposition.selectedType()).isNull();
  }

  @Test
  void anInactiveTypeIsNeverProposed() {
    ExtractedText text = textOf("Voici votre facture du mois");
    Definitions definitions = definitionsOf(new Type("facture", "Facture", List.of("facture"), false));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.typeCandidates()).isEmpty();
  }

  @Test
  void theUsersChoiceWinsOverTheFreshDetection() {
    ExtractedText text = textOf("Voici votre facture du mois");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture"), type("autre", "Autre chose"));

    Proposition proposition = Detector.detect(text, definitions, new UserChoices("autre"), TODAY);

    assertThat(proposition.selectedType()).isEqualTo("Autre chose");
  }

  @Test
  void noRuleCandidateWithoutASelectedType() {
    ExtractedText text = textOf("facture swde du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(rule("eau-swde", "Eau SWDE", "facture", "divers/eau", null, "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).isEmpty();
  }

  @Test
  void preselectsTheOnlyValidRuleAndPreviewsItsPathWithTheTypeResolved() {
    ExtractedText text = textOf("facture swde du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule("eau-swde", "Eau SWDE", "facture", "divers/eau", "{date}_{type}_swde", "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.selectedType()).isEqualTo("Facture");
    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", "{date}_facture_swde"));
    assertThat(proposition.selectedRuleId()).isEqualTo("eau-swde");
  }

  @Test
  void previewsTheRulesDateTokensWithTheDateFoundInTheDocument() {
    ExtractedText text = textOfLines(new LineSpec("Facture SWDE du 15 octobre 2026", 0));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule("eau-swde", "Eau SWDE", "facture", "divers/eau/{annee}/{mois}", "{date}_{type}_swde", "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau/2026/10", "2026-10-15_facture_swde"));
  }

  @Test
  void previewsThePreviousAndNextYearOfTheRulesDate() {
    ExtractedText text = textOfLines(new LineSpec("Facture SWDE du 15 octobre 2026", 0));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(
                rule("eau-swde", "Eau SWDE", "facture", "divers/eau/{annee-1}/{annee+1}", "{date}_{type}_swde", "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau/2025/2027", "2026-10-15_facture_swde"));
  }

  @Test
  void previewsTheDefaultDateAndTypeNameWhenTheRuleHasNoFileNameOfItsOwn() {
    ExtractedText text = textOfLines(new LineSpec("Facture SWDE du 15 octobre 2026", 0));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule("eau-swde", "Eau SWDE", "facture", "divers/eau", null, "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", "2026-10-15_facture"));
  }

  @Test
  void previewsTheFileNameByTypeOverrideForItsOwnType() {
    ExtractedText text = textOfLines(new LineSpec("Facture Acme SWDE du 15 octobre 2026", 0));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture"), type("contrat", "Contrat", "contrat")),
            List.of(
                ruleWithFileNameByType(
                    "acme",
                    "Acme",
                    List.of("facture", "contrat"),
                    "divers/acme",
                    "{date}_{type}",
                    Map.of("facture", "{emetteur}"),
                    "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("acme", "Acme", "divers/acme", "{emetteur}"));
  }

  @Test
  void fallsBackToFileNameWhenNoOverrideMatchesTheSelectedType() {
    ExtractedText text = textOfLines(new LineSpec("Contrat Acme SWDE du 15 octobre 2026", 0));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture"), type("contrat", "Contrat", "contrat")),
            List.of(
                ruleWithFileNameByType(
                    "acme",
                    "Acme",
                    List.of("facture", "contrat"),
                    "divers/acme",
                    "{date}_{type}",
                    Map.of("facture", "{emetteur}"),
                    "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("acme", "Acme", "divers/acme", "2026-10-15_contrat"));
  }

  @Test
  void aRuleWhoseConditionDoesNotMatchIsNotACandidate() {
    ExtractedText text = textOf("facture engie du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule("eau-swde", "Eau SWDE", "facture", "divers/eau", null, "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).isEmpty();
    assertThat(proposition.selectedRuleId()).isNull();
  }

  @Test
  void aRuleForADifferentTypeIsNotACandidateEvenIfItsConditionMatches() {
    ExtractedText text = textOf("fiche de paie swde du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("paie", "Fiche de paie", "fiche de paie")),
            List.of(rule("eau-swde", "Eau SWDE", "facture", "divers/eau", null, "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).isEmpty();
  }

  @Test
  void aRuleWithSeveralTypesIsACandidateForEachOfItsTypes() {
    Rule rule = ruleWithTypes("eau-swde", "Eau SWDE", List.of("facture", "paie"), "divers/eau", null, "swde");
    Definitions definitionsForFacture =
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(type("facture", "Facture", "facture")), List.of(rule));
    Definitions definitionsForPaie =
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(type("paie", "Fiche de paie", "fiche de paie")), List.of(rule));

    assertThat(Detector.detect(textOf("facture swde du mois"), definitionsForFacture, NO_CHOICE, TODAY).ruleCandidates())
        .hasSize(1);
    assertThat(
            Detector.detect(textOf("fiche de paie swde du mois"), definitionsForPaie, NO_CHOICE, TODAY).ruleCandidates())
        .hasSize(1);
  }

  @Test
  void twoValidRulesPreselectsNone() {
    ExtractedText text = textOf("facture engie borne de recharge du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(
                rule("engie", "Electricite Engie", "facture", "habitations/energie/engie", null, "engie"),
                rule("recharge", "Recharge borne", "facture", "vehicules/entretien", null, "borne de recharge")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).hasSize(2);
    assertThat(proposition.selectedRuleId()).isNull();
  }

  @Test
  void anInactiveRuleIsNeverProposed() {
    ExtractedText text = textOf("facture swde du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                    List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau",
                    null,
                    false)));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).isEmpty();
    assertThat(proposition.inactiveRuleCandidates()).extracting(RuleCandidate::name).containsExactly("Eau SWDE");
  }

  @Test
  void anInactiveRuleThatWouldAlsoMatchIsNotReportedOnceAnActiveOneAlreadyDoes() {
    ExtractedText text = textOf("facture swde du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(
                rule("eau-swde", "Eau SWDE", "facture", "divers/eau", null, "swde"),
                new Rule(
                    "eau-swde-2",
                    "Eau SWDE (ancienne)",
                    List.of("facture"),
                    new ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau-ancien",
                    null,
                    false)));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).hasSize(1);
    assertThat(proposition.inactiveRuleCandidates()).isEmpty();
  }

  @Test
  void theSavedRuleChoiceWinsWhileStillValidButIsDroppedIfTheTypeChangeMakesItInvalid() {
    ExtractedText text = textOf("facture engie borne de recharge du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture"), type("paie", "Fiche de paie", "fiche de paie")),
            List.of(
                rule("engie", "Electricite Engie", "facture", "habitations/energie/engie", null, "engie"),
                rule("recharge", "Recharge borne", "facture", "vehicules/entretien", null, "borne de recharge")));

    Proposition keepsChoice = Detector.detect(text, definitions, new UserChoices("facture", "recharge"), TODAY);
    assertThat(keepsChoice.selectedRuleId()).isEqualTo("recharge");

    Proposition dropsStaleChoice = Detector.detect(text, definitions, new UserChoices("paie", "recharge"), TODAY);
    assertThat(dropsStaleChoice.ruleCandidates()).isEmpty();
    assertThat(dropsStaleChoice.selectedRuleId()).isNull();
  }

  @Test
  void aManuallyPickedRuleAlwaysWinsEvenWithoutMatchingAnyCondition() {
    ExtractedText text = textOf("facture engie du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            // Wrong type ("paie", never detected here) and a "contains" text absent from the
            // document: matchRules excludes it from ruleCandidates outright.
            List.of(rule("other", "Autre règle", "paie", "divers/autre", null, "jamais-present")));

    Proposition proposition = Detector.detect(text, definitions, new UserChoices("facture", null, null, Map.of(), "other"), TODAY);

    assertThat(proposition.ruleCandidates()).isEmpty();
    assertThat(proposition.selectedRuleId()).isEqualTo("other");
  }

  @Test
  void aManuallyPickedRuleIsIgnoredOnceInactiveOrUnknown() {
    ExtractedText text = textOf("facture engie du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(new Rule("inactive", "Désactivée", List.of("facture"), null, "divers/x", null, false)));

    Proposition withInactiveRule =
        Detector.detect(text, definitions, new UserChoices("facture", null, null, Map.of(), "inactive"), TODAY);
    assertThat(withInactiveRule.selectedRuleId()).isNull();

    Proposition withUnknownRule =
        Detector.detect(text, definitions, new UserChoices("facture", null, null, Map.of(), "does-not-exist"), TODAY);
    assertThat(withUnknownRule.selectedRuleId()).isNull();
  }

  @Test
  void explicitlyChoosingNoRuleIsNeverOverriddenBySoleCandidatePreselection() {
    ExtractedText text = textOf("facture engie du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule("engie", "Electricite Engie", "facture", "habitations/energie/engie", null, "engie")));

    Proposition withoutChoice = Detector.detect(text, definitions, new UserChoices("facture"), TODAY);
    assertThat(withoutChoice.selectedRuleId()).isEqualTo("engie");

    Proposition explicitlyNone =
        Detector.detect(text, definitions, new UserChoices("facture", null, null, Map.of(), null, true), TODAY);
    assertThat(explicitlyNone.ruleCandidates()).hasSize(1);
    assertThat(explicitlyNone.selectedRuleId()).isNull();
  }

  @Test
  void aManuallyPickedRuleWinsEvenOverAnEarlierExplicitNoneChoice() {
    ExtractedText text = textOf("facture engie du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(
                rule("engie", "Electricite Engie", "facture", "habitations/energie/engie", null, "engie"),
                new Rule("other", "Autre règle", List.of("facture"), null, "divers/autre", null, true)));

    Proposition proposition =
        Detector.detect(text, definitions, new UserChoices("facture", null, null, Map.of(), "other", true), TODAY);

    assertThat(proposition.selectedRuleId()).isEqualTo("other");
  }

  @Test
  void preselectsTheOnlyDateFound() {
    ExtractedText text = textOfLines(new LineSpec("Facture du 15 octobre 2026", 0));
    Definitions definitions = Definitions.empty();

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.dateCandidates()).extracting(d -> d.date()).containsExactly(LocalDate.of(2026, 10, 15));
    assertThat(proposition.selectedDate()).isEqualTo(LocalDate.of(2026, 10, 15));
  }

  @Test
  void preselectsAnIssuanceLikeLabelOverTheFirstDateWhenNoRuleApplies() {
    ExtractedText text =
        textOfLines(
            new LineSpec("Compte 15 octobre 2026", 0),
            new LineSpec("Fait a Liege, le 20 novembre 2026", 0));
    Definitions definitions = Definitions.empty();

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.selectedDate()).isEqualTo(LocalDate.of(2026, 11, 20));
  }

  @Test
  void fallsBackToTheFirstDateWhenNothingElseMatches() {
    ExtractedText text =
        textOfLines(new LineSpec("Compte 15 octobre 2026", 0), new LineSpec("Reference 20 novembre 2026", 0));
    Definitions definitions = Definitions.empty();

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.selectedDate()).isEqualTo(LocalDate.of(2026, 10, 15));
  }

  @Test
  void theRulesPreferredDateLabelWinsOverAnIssuanceLikeOne() {
    ExtractedText text =
        textOfLines(
            new LineSpec("Facture SWDE", 0),
            new LineSpec("Date 15 octobre 2026", 0),
            new LineSpec("Periode du 20 novembre 2026", 0));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(ruleWithPreferredDateLabel("eau-swde", "Eau SWDE", "facture", "divers/eau", "Periode du", "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.selectedRuleId()).isEqualTo("eau-swde");
    assertThat(proposition.selectedDate()).isEqualTo(LocalDate.of(2026, 11, 20));
  }

  @Test
  void theUsersChosenDateWinsOverTheDetectedOne() {
    ExtractedText text = textOfLines(new LineSpec("Facture du 15 octobre 2026", 0));
    Definitions definitions = Definitions.empty();

    Proposition proposition =
        Detector.detect(text, definitions, new UserChoices(null, null, LocalDate.of(2020, 1, 1)), TODAY);

    assertThat(proposition.selectedDate()).isEqualTo(LocalDate.of(2020, 1, 1));
  }

  @Test
  void aSingleMatchingTagIsRetainedAutomaticallyForItsCategory() {
    ExtractedText text = textOf("facture de rue de la paix bruxelles");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(category("habitation", "habitation")),
            List.of(tag("rue-de-la-paix", "Rue de la Paix", "habitation", "rue de la paix", "bruxelles")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.tagSelections()).hasSize(1);
    CategorySelection selection = proposition.tagSelections().get(0);
    assertThat(selection.candidates())
        .containsExactly(
            new TagCandidate(
                "rue-de-la-paix",
                "Rue de la Paix",
                List.of(new TextPosition(1, 2, 5), new TextPosition(1, 6, 6))));
    assertThat(selection.selectedValue()).isEqualTo("rue-de-la-paix");
  }

  @Test
  void severalMatchingTagsForTheSameCategoryLeavesNoneRetained() {
    ExtractedText text = textOf("rue de la paix bruxelles avenue louise bruxelles");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(category("habitation", "habitation")),
            List.of(
                tag("rue-de-la-paix", "Rue de la Paix", "habitation", "rue de la paix", "bruxelles"),
                tag("avenue-louise", "Avenue Louise", "habitation", "avenue louise")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    CategorySelection selection = proposition.tagSelections().get(0);
    assertThat(selection.candidates()).hasSize(2);
    assertThat(selection.selectedValue()).isNull();
  }

  @Test
  void theUsersChosenTagWinsOverAutoDetection() {
    ExtractedText text = textOf("rue de la paix bruxelles avenue louise bruxelles");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(category("habitation", "habitation")),
            List.of(
                tag("rue-de-la-paix", "Rue de la Paix", "habitation", "rue de la paix", "bruxelles"),
                tag("avenue-louise", "Avenue Louise", "habitation", "avenue louise")));
    UserChoices choice = new UserChoices(null, null, null, Map.of("habitation", "avenue-louise"));

    Proposition proposition = Detector.detect(text, definitions, choice, TODAY);

    assertThat(proposition.tagSelections().get(0).selectedValue()).isEqualTo("avenue-louise");
  }

  @Test
  void freeTextIsAcceptedAsACategoryValueWithoutBecomingATag() {
    ExtractedText text = textOf("facture sans rapport");
    Definitions definitions =
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(category("habitation", "habitation")), List.of());
    UserChoices choice = new UserChoices(null, null, null, Map.of("habitation", "une maison"));

    Proposition proposition = Detector.detect(text, definitions, choice, TODAY);

    assertThat(proposition.tagSelections().get(0).selectedValue()).isEqualTo("une maison");
  }

  @Test
  void aRuleWhoseRequestedCategoryIsResolvedWinsOverAConcurrentOneThatIsNot() {
    ExtractedText text = textOf("facture rue de la paix bruxelles");
    Rule ruleForVehicule =
        ruleWithRequestedCategories("r1", "Facture generique", "facture", "vehicules/{vehicule}", List.of("vehicule"));
    Rule ruleForHabitation =
        ruleWithRequestedCategories("r2", "Facture generique", "facture", "habitations/{habitation}", List.of("habitation"));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(ruleForVehicule, ruleForHabitation),
            List.of(category("habitation", "habitation"), category("vehicule", "vehicule")),
            List.of(tag("rue-de-la-paix", "Rue de la Paix", "habitation", "rue de la paix", "bruxelles")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).hasSize(1);
    assertThat(proposition.selectedRuleId()).isEqualTo("r2");
  }

  @Test
  void bothConcurrentRulesStayCandidatesWhenNeitherRequestedCategoryIsResolved() {
    ExtractedText text = textOf("facture sans tag");
    Rule ruleForVehicule =
        ruleWithRequestedCategories("r1", "Facture generique", "facture", "vehicules/{vehicule}", List.of("vehicule"));
    Rule ruleForHabitation =
        ruleWithRequestedCategories("r2", "Facture generique", "facture", "habitations/{habitation}", List.of("habitation"));
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(ruleForVehicule, ruleForHabitation),
            List.of(category("habitation", "habitation"), category("vehicule", "vehicule")),
            List.of());

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates()).hasSize(2);
    assertThat(proposition.selectedRuleId()).isNull();
  }

  @Test
  void aRuleWithoutContainsMatchesOnTypeAlone() {
    ExtractedText text = textOf("un document quelconque");
    Rule rule = new Rule("r1", "Facture generique", List.of("facture"), null, "divers/a-classer", null, true);
    Definitions definitions =
        new Definitions(Definitions.CURRENT_VERSION, List.of(type("facture", "Facture", "facture")), List.of(rule));
    UserChoices choice = new UserChoices("facture", null, null, Map.of());

    Proposition proposition = Detector.detect(text, definitions, choice, TODAY);

    assertThat(proposition.ruleCandidates()).hasSize(1);
    assertThat(proposition.selectedRuleId()).isEqualTo("r1");
  }

  @Test
  void aRequestedCategoryWithNoValueIsReportedAsMissing() {
    ExtractedText text = textOf("facture sans tag");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(ruleWithRequestedCategories("r1", "Facture generique", "facture", "personnes/{personne}", List.of("personne"))),
            List.of(category("personne", "personne")),
            List.of());

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.missingRequestedCategoryNames()).containsExactly("personne");
  }

  @Test
  void aRequestedCategoryIsNotMissingOnceATagOrFreeValueIsRetained() {
    ExtractedText text = textOf("facture jean dupont");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(ruleWithRequestedCategories("r1", "Facture generique", "facture", "personnes/{personne}", List.of("personne"))),
            List.of(category("personne", "personne")),
            List.of(tag("jean-dupont", "Jean Dupont", "personne", "jean dupont")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.missingRequestedCategoryNames()).isEmpty();
  }

  @Test
  void aRequestedCategoryNeverUsedInThePathOrFileNameIsNeverReportedAsMissing() {
    ExtractedText text = textOf("facture acme");
    Rule rule =
        new Rule(
            "r1",
            "Facture Acme",
            List.of("facture"),
            null,
            "divers/acme",
            "{date}_{emetteur}",
            Map.of(),
            null,
            List.of("emetteur", "employeur"),
            true);
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule),
            List.of(category("emetteur", "emetteur"), category("employeur", "employeur")),
            List.of(tag("acme", "Acme", "emetteur", "acme")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.missingRequestedCategoryNames()).isEmpty();
  }

  @Test
  void aRequestedCategoryUsedOnlyInAnotherTypesFileNameOverrideIsNotMissingForTheSelectedType() {
    ExtractedText text = textOf("fiche de paie umons");
    Rule rule =
        new Rule(
            "r1",
            "Salaire",
            List.of("facture", "paie"),
            null,
            "divers/acme",
            "{date}_{emetteur}",
            Map.of("paie", "{date}_{employeur}"),
            null,
            List.of("emetteur", "employeur"),
            true);
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture"), type("paie", "Fiche de paie", "paie")),
            List.of(rule),
            List.of(category("emetteur", "emetteur"), category("employeur", "employeur")),
            List.of(tag("umons", "Umons", "employeur", "umons")));
    UserChoices choice = new UserChoices("paie", null, null, Map.of());

    Proposition proposition = Detector.detect(text, definitions, choice, TODAY);

    assertThat(proposition.selectedRuleId()).isEqualTo("r1");
    assertThat(proposition.missingRequestedCategoryNames()).isEmpty();
  }

  @Test
  void resolvesACategoryTokenInTheRulesPathAndFileNamePreviewFromTheRetainedTag() {
    ExtractedText text = textOf("facture rue de la paix bruxelles");
    Rule rule =
        new Rule(
            "r1",
            "Rue de la Paix",
            List.of("facture"),
            new ContainsExpression(List.of(List.of("facture"))),
            "habitations/{habitation}",
            "{date}_facture_{habitation}",
            null,
            List.of(),
            true);
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule),
            List.of(category("habitation", "habitation")),
            List.of(tag("rue-de-la-paix", "Rue de la Paix", "habitation", "rue de la paix", "bruxelles")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("r1", "Rue de la Paix", "habitations/rue-de-la-paix", "{date}_facture_rue-de-la-paix"));
  }

  @Test
  void aCategoryTokenIsMatchedBySlugifiedNameRegardlessOfTheCategoriesOwnCaseOrAccents() {
    ExtractedText text = textOf("facture jean dupont");
    Rule rule =
        new Rule(
            "r1",
            "Facture generique",
            List.of("facture"),
            new ContainsExpression(List.of(List.of("facture"))),
            "personnes/{personne}",
            null,
            null,
            List.of(),
            true);
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule),
            List.of(category("personne", "Personne")),
            List.of(tag("jean-dupont", "Jean Dupont", "personne", "jean dupont")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("r1", "Facture generique", "personnes/jean-dupont", "facture"));
  }

  @Test
  void anInactiveCategoryHidesItsTagsEvenIfTheTagItselfIsActive() {
    ExtractedText text = textOf("rue de la paix bruxelles");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Category("habitation", "habitation", "#000000", false)),
            List.of(tag("rue-de-la-paix", "Rue de la Paix", "habitation", "rue de la paix", "bruxelles")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE, TODAY);

    assertThat(proposition.tagSelections()).isEmpty();
  }

  private static Category category(String id, String name) {
    return new Category(id, name, "#000000", true);
  }

  private static Tag tag(String id, String name, String categoryId, String... searchTexts) {
    return new Tag(id, name, categoryId, new ContainsExpression(List.of(List.of(searchTexts))), true);
  }

  private static Rule ruleWithRequestedCategories(String id, String name, String typeId, String path, List<String> requestedCategories) {
    return new Rule(
        id, name, List.of(typeId), new ContainsExpression(List.of(List.of("facture"))), path, null, null, requestedCategories, true);
  }

  private static Type type(String id, String name, String... keywords) {
    return new Type(id, name, List.of(keywords), true);
  }

  private static Rule rule(String id, String name, String typeId, String path, String fileName, String... containsTexts) {
    return new Rule(id, name, List.of(typeId), new ContainsExpression(List.of(List.of(containsTexts))), path, fileName, true);
  }

  private static Rule ruleWithTypes(String id, String name, List<String> typeIds, String path, String fileName, String... containsTexts) {
    return new Rule(id, name, typeIds, new ContainsExpression(List.of(List.of(containsTexts))), path, fileName, true);
  }

  private static Rule ruleWithFileNameByType(
      String id,
      String name,
      List<String> typeIds,
      String path,
      String fileName,
      Map<String, String> fileNameByType,
      String... containsTexts) {
    return new Rule(
        id,
        name,
        typeIds,
        new ContainsExpression(List.of(List.of(containsTexts))),
        path,
        fileName,
        fileNameByType,
        null,
        List.of(),
        true);
  }

  private static Rule ruleWithPreferredDateLabel(
      String id, String name, String typeId, String path, String preferredDateLabel, String... containsTexts) {
    return new Rule(
        id, name, List.of(typeId), new ContainsExpression(List.of(List.of(containsTexts))), path, null, preferredDateLabel, true);
  }

  private static Definitions definitionsOf(Type... types) {
    return new Definitions(Definitions.CURRENT_VERSION, List.of(types));
  }

  private static ExtractedText textOf(String sentence) {
    List<Word> words =
        List.of(sentence.split(" ")).stream()
            .map(word -> new Word(word, new Rectangle(0, 0, 1, 1)))
            .toList();
    return ExtractedText.from(List.of(new Page(1, words)));
  }

  private record LineSpec(String text, double startX) {}

  /** Each line gets its own vertical band, words laid out left to right from {@code startX}, so dates land on distinct lines. */
  private static ExtractedText textOfLines(LineSpec... lines) {
    List<Word> words = new ArrayList<>();
    for (int lineIndex = 0; lineIndex < lines.length; lineIndex++) {
      double y0 = lineIndex * 0.1;
      double y1 = y0 + 0.05;
      double x = lines[lineIndex].startX();
      for (String token : lines[lineIndex].text().split(" ")) {
        double width = Math.min(0.03 * Math.max(token.length(), 1), 1 - x);
        words.add(new Word(token, new Rectangle(x, y0, x + width, y1)));
        x = Math.min(x + width + 0.01, 1.0);
      }
    }
    return ExtractedText.from(List.of(new Page(1, words)));
  }
}
