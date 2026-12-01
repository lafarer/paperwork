package be.lafargue.paperwork.core.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TextNormalizerTest {

  @ParameterizedTest
  @CsvSource({
    "ÉLECTRICITÉ, electricite",
    "electricite, electricite",
    "n'est-ce, nestce",
    "Café, cafe",
    "'', ''",
    "---, ''",
    "SWDE2026, swde2026"
  })
  void normalizesAWord(String raw, String expected) {
    assertThat(TextNormalizer.normalizeWord(raw)).isEqualTo(expected);
  }
}
