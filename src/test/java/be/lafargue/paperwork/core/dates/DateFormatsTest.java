package be.lafargue.paperwork.core.dates;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class DateFormatsTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

  @ParameterizedTest
  @MethodSource("acceptedFormats")
  void recognizesEachFormatOfSection7(String text, LocalDate expected) {
    List<DateFormats.Match> matches = DateFormats.scan(text, TODAY);

    assertThat(matches).extracting(DateFormats.Match::date).containsExactly(expected);
  }

  static Stream<Arguments> acceptedFormats() {
    return Stream.of(
        Arguments.of("Recu le 17/04/2023 pour accord", LocalDate.of(2023, 4, 17)),
        Arguments.of("Recu le 2.4.2008 pour accord", LocalDate.of(2008, 4, 2)),
        Arguments.of("Recu le 31/01/00 pour accord", LocalDate.of(2000, 1, 31)),
        Arguments.of("Recu le 03.05.22 pour accord", LocalDate.of(2022, 5, 3)),
        Arguments.of("Recu le 2023-04-17 pour accord", LocalDate.of(2023, 4, 17)),
        Arguments.of("Recu le 17 avril 2023 pour accord", LocalDate.of(2023, 4, 17)),
        Arguments.of("Recu le 1er mars 2003 pour accord", LocalDate.of(2003, 3, 1)),
        Arguments.of("Recu le 17 mrt 2023 pour accord", LocalDate.of(2023, 3, 17)),
        Arguments.of("Recu April 17, 2023 pour accord", LocalDate.of(2023, 4, 17)),
        Arguments.of("Recu le 03/2003 pour accord", LocalDate.of(2003, 3, 1)),
        Arguments.of("Recu le mars 2003 pour accord", LocalDate.of(2003, 3, 1)),
        Arguments.of("Recu le maart 2003 pour accord", LocalDate.of(2003, 3, 1)));
  }

  @ParameterizedTest
  @MethodSource("rejectedFormats")
  void rejectsTheExcludedFormats(String text) {
    assertThat(DateFormats.scan(text, TODAY)).isEmpty();
  }

  static Stream<Arguments> rejectedFormats() {
    return Stream.of(
        Arguments.of("Recu le 20230417 pour accord"),
        Arguments.of("Recu le 04/17/2023 pour accord"),
        Arguments.of("Recu le 03 05 22 pour accord"));
  }

  @Test
  void rejectsADateBefore1950() {
    assertThat(DateFormats.scan("Recu le 17/04/1940 pour accord", TODAY)).isEmpty();
  }

  @Test
  void rejectsADateMoreThanTwoYearsAfterToday() {
    assertThat(DateFormats.scan("Recu le 17/04/2029 pour accord", TODAY)).isEmpty();
  }

  @Test
  void acceptsADateExactlyTwoYearsAfterToday() {
    assertThat(DateFormats.scan("Recu le 02/12/2028 pour accord", TODAY)).hasSize(1);
  }

  @Test
  void findsTwoDatesOnTheSameLineWithDuAndAu() {
    List<DateFormats.Match> matches = DateFormats.scan("du 01/05/2008 au 01/08/2008", TODAY);

    assertThat(matches).extracting(DateFormats.Match::date)
        .containsExactly(LocalDate.of(2008, 5, 1), LocalDate.of(2008, 8, 1));
  }
}
