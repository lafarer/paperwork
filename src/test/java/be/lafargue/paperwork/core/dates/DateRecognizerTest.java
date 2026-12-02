package be.lafargue.paperwork.core.dates;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.TextPosition;
import be.lafargue.paperwork.core.text.Word;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DateRecognizerTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

  @Test
  void labelIsTheTextPrecedingTheDateOnTheSameLine() {
    List<Page> pages = pageOfLines(new LineSpec("Facture Acme le 15 octobre 2026", 0));

    List<DetectedDate> dates = DateRecognizer.findAll(pages, TODAY);

    assertThat(dates).hasSize(1);
    assertThat(dates.get(0).date()).isEqualTo(LocalDate.of(2026, 10, 15));
    assertThat(dates.get(0).label()).isEqualTo("Facture Acme le");
    assertThat(dates.get(0).position()).isEqualTo(new TextPosition(1, 3, 5));
  }

  @Test
  void fallsBackToTheColumnHeaderAboveWhenNothingPrecedesTheDateOnItsLine() {
    List<Page> pages = pageOfLines(new LineSpec("Date emission", 0), new LineSpec("15 octobre 2026", 0));

    List<DetectedDate> dates = DateRecognizer.findAll(pages, TODAY);

    assertThat(dates).hasSize(1);
    assertThat(dates.get(0).label()).isEqualTo("Date emission");
  }

  @Test
  void labelIsEmptyWhenNoLineAboveOverlapsHorizontally() {
    List<Page> pages = pageOfLines(new LineSpec("Reference", 0.5), new LineSpec("15 octobre 2026", 0));

    List<DetectedDate> dates = DateRecognizer.findAll(pages, TODAY);

    assertThat(dates).hasSize(1);
    assertThat(dates.get(0).label()).isEmpty();
  }

  @Test
  void duplicateDatesWithTheSameLabelAreCollapsedIntoOne() {
    List<Page> pages = pageOfLines(new LineSpec("Le 15 octobre 2026", 0), new LineSpec("Le 15 octobre 2026", 0));

    List<DetectedDate> dates = DateRecognizer.findAll(pages, TODAY);

    assertThat(dates).hasSize(1);
  }

  @Test
  void twoDistinctDatesOnDifferentLinesAreBothReturnedInReadingOrder() {
    List<Page> pages =
        pageOfLines(new LineSpec("Date emission 15 octobre 2026", 0), new LineSpec("Echeance 20 novembre 2026", 0));

    List<DetectedDate> dates = DateRecognizer.findAll(pages, TODAY);

    assertThat(dates).extracting(DetectedDate::date)
        .containsExactly(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 11, 20));
  }

  private record LineSpec(String text, double startX) {}

  /** Each line gets its own vertical band, words laid out left to right from {@code startX}. */
  private static List<Page> pageOfLines(LineSpec... lines) {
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
    return List.of(new Page(1, words));
  }
}
