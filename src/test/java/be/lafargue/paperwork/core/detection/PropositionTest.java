package be.lafargue.paperwork.core.detection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@link Proposition#ready()} (backlog.md tranche 9 : filtre "prêts") and {@link
 * Proposition#canValidate()}, which unlike {@code ready()} does not require a rule.
 */
class PropositionTest {

  private static final LocalDate A_DATE = LocalDate.of(2026, 10, 15);

  @Test
  void readyWhenEverythingIsResolved() {
    Proposition proposition = complete();

    assertThat(proposition.ready()).isTrue();
  }

  @Test
  void notReadyWithoutAType() {
    Proposition proposition = withSelectedType(complete(), null);

    assertThat(proposition.ready()).isFalse();
  }

  @Test
  void notReadyWithoutADate() {
    Proposition proposition =
        new Proposition(List.of(), "Facture", List.of(), "eau-swde", List.of(), null, List.of(), List.of(), List.of());

    assertThat(proposition.ready()).isFalse();
  }

  @Test
  void notReadyWhenFallingBackToTheDefaultClassification() {
    Proposition proposition =
        new Proposition(List.of(), "Facture", List.of(), null, List.of(), A_DATE, List.of(), List.of(), List.of());

    assertThat(proposition.ready()).isFalse();
  }

  @Test
  void notReadyWithAMissingRequestedValue() {
    Proposition proposition =
        new Proposition(
            List.of(), "Facture", List.of(), "r1", List.of(), A_DATE, List.of(), List.of("personne"), List.of());

    assertThat(proposition.ready()).isFalse();
  }

  @Test
  void readyEvenWhenTheRuleWasChosenByHandAmongSeveralValidOnes() {
    Proposition proposition =
        new Proposition(
            List.of(),
            "Facture",
            List.of(
                new RuleCandidate("engie", "Electricite Engie", "habitations/energie/engie", null),
                new RuleCandidate("recharge", "Recharge borne", "vehicules/entretien", null)),
            "recharge",
            List.of(),
            A_DATE,
            List.of(),
            List.of(),
            List.of());

    assertThat(proposition.ready()).isTrue();
  }

  @Test
  void canValidateWhenFallingBackToTheDefaultClassification() {
    Proposition proposition =
        new Proposition(List.of(), "Facture", List.of(), null, List.of(), A_DATE, List.of(), List.of(), List.of());

    assertThat(proposition.canValidate()).isTrue();
  }

  @Test
  void cannotValidateWithoutADate() {
    Proposition proposition =
        new Proposition(List.of(), "Facture", List.of(), "eau-swde", List.of(), null, List.of(), List.of(), List.of());

    assertThat(proposition.canValidate()).isFalse();
  }

  @Test
  void cannotValidateWithAMissingRequestedValue() {
    Proposition proposition =
        new Proposition(
            List.of(), "Facture", List.of(), "r1", List.of(), A_DATE, List.of(), List.of("personne"), List.of());

    assertThat(proposition.canValidate()).isFalse();
  }

  private static Proposition complete() {
    return new Proposition(
        List.of(),
        "Facture",
        List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", null)),
        "eau-swde",
        List.of(),
        A_DATE,
        List.of(),
        List.of(),
        List.of());
  }

  private static Proposition withSelectedType(Proposition proposition, String selectedType) {
    return new Proposition(
        proposition.typeCandidates(),
        selectedType,
        proposition.ruleCandidates(),
        proposition.selectedRuleId(),
        proposition.dateCandidates(),
        proposition.selectedDate(),
        proposition.tagSelections(),
        proposition.missingRequestedCategoryNames(),
        proposition.inactiveRuleCandidates());
  }
}
