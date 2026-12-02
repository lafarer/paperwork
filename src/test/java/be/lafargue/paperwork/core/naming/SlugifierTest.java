package be.lafargue.paperwork.core.naming;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SlugifierTest {

  @ParameterizedTest
  @CsvSource({
    "RC Familiale, rc-familiale",
    "Garage Dupont & Fils, garage-dupont-fils",
    "'Électricité – Été', electricite-ete",
    "2026-10-15, 2026-10-15",
    "'  Kia  EV6  ', kia-ev6",
    "already-slug, already-slug"
  })
  void slugifiesAccordingToTheAnalysisRules(String value, String expected) {
    assertThat(Slugifier.slugify(value)).isEqualTo(expected);
  }
}
