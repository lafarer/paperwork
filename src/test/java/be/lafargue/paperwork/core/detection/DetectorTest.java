package be.lafargue.paperwork.core.detection;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import java.util.List;
import org.junit.jupiter.api.Test;

class DetectorTest {

  private static final UserChoices NO_CHOICE = UserChoices.NONE;

  @Test
  void noCandidateWhenNoKeywordIsFound() {
    ExtractedText text = textOf("Courrier sans rapport");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture", "invoice"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.typeCandidates()).isEmpty();
    assertThat(proposition.selectedType()).isNull();
  }

  @Test
  void preselectsTheOnlyTypeFound() {
    ExtractedText text = textOf("Voici votre facture du mois");
    Definitions definitions =
        definitionsOf(type("facture", "Facture", "facture", "invoice"), type("paie", "Fiche de paie", "fiche de paie"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.typeCandidates()).containsExactly(new TypeCandidate("Facture", 1));
    assertThat(proposition.selectedType()).isEqualTo("Facture");
  }

  @Test
  void countsDistinctKeywordsNotOccurrences() {
    ExtractedText text = textOf("Facture facture facture, voir aussi invoice");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture", "invoice"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.typeCandidates()).containsExactly(new TypeCandidate("Facture", 2));
  }

  @Test
  void matchesAMultiWordKeywordAtWordBoundaries() {
    ExtractedText text = textOf("Ceci est une fiche de paie du mois");
    Definitions definitions = definitionsOf(type("paie", "Fiche de paie", "fiche de paie"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.selectedType()).isEqualTo("Fiche de paie");
  }

  @Test
  void doesNotMatchAKeywordInsideALongerWord() {
    ExtractedText text = textOf("Facturation mensuelle du service");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.typeCandidates()).isEmpty();
  }

  @Test
  void matchingIsAccentAndCaseInsensitive() {
    ExtractedText text = textOf("ÉLECTRICITÉ - avis de paiement");
    Definitions definitions = definitionsOf(type("electricite", "Électricité", "électricité"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.selectedType()).isEqualTo("Électricité");
  }

  @Test
  void aTieBetweenTwoTypesPreselectsNone() {
    ExtractedText text = textOf("facture avis echeance");
    Definitions definitions =
        definitionsOf(type("facture", "Facture", "facture"), type("echeance", "Avis d'echeance", "avis echeance"));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.typeCandidates()).hasSize(2);
    assertThat(proposition.selectedType()).isNull();
  }

  @Test
  void anInactiveTypeIsNeverProposed() {
    ExtractedText text = textOf("Voici votre facture du mois");
    Definitions definitions = definitionsOf(new Type("facture", "Facture", List.of("facture"), false));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.typeCandidates()).isEmpty();
  }

  @Test
  void theUsersChoiceWinsOverTheFreshDetection() {
    ExtractedText text = textOf("Voici votre facture du mois");
    Definitions definitions = definitionsOf(type("facture", "Facture", "facture"));

    Proposition proposition = Detector.detect(text, definitions, new UserChoices("Autre chose"));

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

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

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

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.selectedType()).isEqualTo("Facture");
    assertThat(proposition.ruleCandidates())
        .containsExactly(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", "{date}_facture_swde"));
    assertThat(proposition.selectedRuleId()).isEqualTo("eau-swde");
  }

  @Test
  void aRuleWhoseConditionDoesNotMatchIsNotACandidate() {
    ExtractedText text = textOf("facture engie du mois");
    Definitions definitions =
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(type("facture", "Facture", "facture")),
            List.of(rule("eau-swde", "Eau SWDE", "facture", "divers/eau", null, "swde")));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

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

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.ruleCandidates()).isEmpty();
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

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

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
                    "eau-swde", "Eau SWDE", "facture", new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, false)));

    Proposition proposition = Detector.detect(text, definitions, NO_CHOICE);

    assertThat(proposition.ruleCandidates()).isEmpty();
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

    Proposition keepsChoice = Detector.detect(text, definitions, new UserChoices("Facture", "recharge"));
    assertThat(keepsChoice.selectedRuleId()).isEqualTo("recharge");

    Proposition dropsStaleChoice = Detector.detect(text, definitions, new UserChoices("Fiche de paie", "recharge"));
    assertThat(dropsStaleChoice.ruleCandidates()).isEmpty();
    assertThat(dropsStaleChoice.selectedRuleId()).isNull();
  }

  private static Type type(String id, String name, String... keywords) {
    return new Type(id, name, List.of(keywords), true);
  }

  private static Rule rule(String id, String name, String typeId, String path, String fileName, String... containsTexts) {
    return new Rule(id, name, typeId, new ContainsExpression(List.of(List.of(containsTexts))), path, fileName, true);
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
}
