package be.lafargue.paperwork.core.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RuleTest {

  @Test
  void stripsATrailingSlashFromThePath() {
    Rule rule = new Rule("eau-swde", "Eau SWDE", List.of("facture"), null, "divers/eau/", null, true);

    assertThat(rule.path()).isEqualTo("divers/eau");
  }

  @Test
  void stripsALeadingSlashFromThePath() {
    Rule rule = new Rule("eau-swde", "Eau SWDE", List.of("facture"), null, "/divers/eau", null, true);

    assertThat(rule.path()).isEqualTo("divers/eau");
  }

  @Test
  void stripsALeadingSlashFromTheFileName() {
    Rule rule = new Rule("eau-swde", "Eau SWDE", List.of("facture"), null, "divers/eau", "/{date}_eau", true);

    assertThat(rule.fileName()).isEqualTo("{date}_eau");
  }

  @Test
  void aPathOrFileNameWithoutASlashIsLeftAsIs() {
    Rule rule = new Rule("eau-swde", "Eau SWDE", List.of("facture"), null, "divers/eau", "{date}_eau", true);

    assertThat(rule.path()).isEqualTo("divers/eau");
    assertThat(rule.fileName()).isEqualTo("{date}_eau");
  }

  @Test
  void aNullFileNameStaysNull() {
    Rule rule = new Rule("eau-swde", "Eau SWDE", List.of("facture"), null, "divers/eau", null, true);

    assertThat(rule.fileName()).isNull();
  }

  @Test
  void aFileNameByTypeOverridesFileNameOnlyForItsOwnType() {
    Rule rule =
        new Rule(
            "factures-acme",
            "Factures Acme",
            List.of("facture", "contrat"),
            null,
            "divers",
            "{date}_{type}",
            Map.of("facture", "{emetteur}"),
            null,
            List.of(),
            true);

    assertThat(rule.fileNamePatternFor("facture")).isEqualTo("{emetteur}");
    assertThat(rule.fileNamePatternFor("contrat")).isEqualTo("{date}_{type}");
  }

  @Test
  void aBlankFileNameByTypeEntryFallsBackToFileName() {
    Rule rule =
        new Rule(
            "factures-acme",
            "Factures Acme",
            List.of("facture"),
            null,
            "divers",
            "{date}_{type}",
            Map.of("facture", ""),
            null,
            List.of(),
            true);

    assertThat(rule.fileNamePatternFor("facture")).isEqualTo("{date}_{type}");
  }

  @Test
  void aNullFileNameByTypeMapBecomesEmpty() {
    Rule rule = new Rule("eau-swde", "Eau SWDE", List.of("facture"), null, "divers/eau", null, true);

    assertThat(rule.fileNameByType()).isEmpty();
    assertThat(rule.fileNamePatternFor("facture")).isNull();
  }
}
