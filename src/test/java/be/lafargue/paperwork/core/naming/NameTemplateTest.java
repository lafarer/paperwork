package be.lafargue.paperwork.core.naming;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class NameTemplateTest {

  @ParameterizedTest
  @MethodSource("cases")
  void joinsNonBlankPartsWithAnUnderscore(List<String> parts, String expected) {
    assertThat(NameTemplate.join(parts)).isEqualTo(expected);
  }

  static Stream<Arguments> cases() {
    return Stream.of(
        Arguments.of(List.of("2026-10-15", "facture"), "2026-10-15_facture"),
        Arguments.of(Arrays.asList("2026-10-15", null), "2026-10-15"),
        Arguments.of(List.of("2026-10-15", ""), "2026-10-15"),
        Arguments.of(List.of("2026-10-15", " "), "2026-10-15"),
        Arguments.of(List.of("2026-10-15"), "2026-10-15"));
  }

  @Test
  void defaultNameSlugifiesAndJoinsTheDateAndTheType() {
    assertThat(NameTemplate.defaultName(LocalDate.of(2026, 10, 15), "Facture")).isEqualTo("2026-10-15_facture");
  }

  @Test
  void defaultNameDropsTheDateWhenNoneIsKnownYet() {
    assertThat(NameTemplate.defaultName(null, "Facture")).isEqualTo("facture");
  }

  @Test
  void defaultNameDropsTheTypeWhenNoneIsSelected() {
    assertThat(NameTemplate.defaultName(LocalDate.of(2026, 10, 15), null)).isEqualTo("2026-10-15");
  }
}
