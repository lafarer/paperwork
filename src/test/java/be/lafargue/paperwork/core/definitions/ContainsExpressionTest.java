package be.lafargue.paperwork.core.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.text.PhraseMatcher;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContainsExpressionTest {

  @Test
  void matchesWhenOneAlternativeHasAllItsTextsPresent() {
    ContainsExpression expression = new ContainsExpression(List.of(List.of("engie"), List.of("electrabel")));

    assertThat(expression.matches(pad("facture engie du mois"))).isTrue();
    assertThat(expression.matches(pad("facture electrabel du mois"))).isTrue();
    assertThat(expression.matches(pad("facture totalenergies du mois"))).isFalse();
  }

  @Test
  void anAlternativeNeedsAllItsTextsPresentNotJustOne() {
    ContainsExpression expression = new ContainsExpression(List.of(List.of("engie", "borne de recharge")));

    assertThat(expression.matches(pad("facture engie du mois"))).isFalse();
    assertThat(expression.matches(pad("recharge borne de recharge chez engie"))).isTrue();
  }

  @Test
  void matchingIsAccentAndCaseInsensitiveAtWordBoundaries() {
    ContainsExpression expression = new ContainsExpression(List.of(List.of("SWDE")));

    assertThat(expression.matches(pad("facture swde 2026"))).isTrue();
    assertThat(expression.matches(pad("facture swde2026 compagnie"))).isFalse();
  }

  private static String pad(String normalizedText) {
    return PhraseMatcher.pad(normalizedText);
  }
}
