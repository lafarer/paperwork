package be.lafargue.paperwork.core.definitions;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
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
}
