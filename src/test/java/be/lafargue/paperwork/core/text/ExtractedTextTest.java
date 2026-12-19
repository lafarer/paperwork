package be.lafargue.paperwork.core.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class ExtractedTextTest {

  private static final Rectangle ANY = new Rectangle(0, 0, 0.1, 0.1);

  @Test
  void joinsNormalizedWordsWithASingleSpaceAndTracksTheirOrigin() {
    Page page1 = new Page(1, List.of(new Word("Facture", ANY), new Word("SWDE", ANY)));
    Page page2 = new Page(2, List.of(new Word("électricité", ANY)));

    ExtractedText text = ExtractedText.from(List.of(page1, page2));

    assertThat(text.normalizedText()).isEqualTo("facture swde electricite");
    assertThat(text.normalizedWords())
        .containsExactly(
            new NormalizedWord(0, 7, 1, 0),
            new NormalizedWord(8, 12, 1, 1),
            new NormalizedWord(13, 24, 2, 0));
  }

  @Test
  void skipsWordsThatNormalizeToNothing() {
    Page page = new Page(1, List.of(new Word("--", ANY), new Word("Eau", ANY)));

    ExtractedText text = ExtractedText.from(List.of(page));

    assertThat(text.normalizedText()).isEqualTo("eau");
    assertThat(text.normalizedWords()).containsExactly(new NormalizedWord(0, 3, 1, 1));
  }

  @Test
  void anEmptyDocumentHasAnEmptyNormalizedText() {
    ExtractedText text = ExtractedText.from(List.of());

    assertThat(text.normalizedText()).isEmpty();
    assertThat(text.normalizedWords()).isEmpty();
  }

  @Test
  void positionsOfFindsEveryOccurrenceOfAPhraseAcrossPages() {
    Rectangle first = new Rectangle(0, 0, 0.1, 0.1);
    Rectangle second = new Rectangle(0.2, 0, 0.3, 0.1);
    Page page1 = new Page(1, List.of(new Word("Facture", first), new Word("SWDE", second)));
    Page page2 = new Page(2, List.of(new Word("Facture", first)));
    ExtractedText text = ExtractedText.from(List.of(page1, page2));

    assertThat(text.positionsOf("facture"))
        .containsExactly(new TextPosition(1, 0, 0), new TextPosition(2, 0, 0));
  }

  @Test
  void positionsOfSpansAllTheWordsOfAMultiWordPhrase() {
    Page page =
        new Page(
            1,
            List.of(
                new Word("Rue", ANY),
                new Word("de", ANY),
                new Word("la", ANY),
                new Word("Paix", ANY),
                new Word("Bruxelles", ANY)));
    ExtractedText text = ExtractedText.from(List.of(page));

    assertThat(text.positionsOf("rue de la paix")).containsExactly(new TextPosition(1, 0, 3));
  }

  @Test
  void rectanglesOfReturnsTheRectanglesOfTheWordsInThePosition() {
    Rectangle first = new Rectangle(0, 0, 0.1, 0.1);
    Rectangle second = new Rectangle(0.2, 0, 0.3, 0.1);
    Page page = new Page(1, List.of(new Word("Rue", first), new Word("Bruxelles", second)));
    ExtractedText text = ExtractedText.from(List.of(page));

    assertThat(text.rectanglesOf(new TextPosition(1, 0, 1))).containsExactly(first, second);
  }

  @Test
  void textOfJoinsTheOriginalNonNormalizedWordsOfAPosition() {
    Page page = new Page(1, List.of(new Word("Rue", ANY), new Word("de", ANY), new Word("LA", ANY), new Word("Paix", ANY)));
    ExtractedText text = ExtractedText.from(List.of(page));

    assertThat(text.textOf(new TextPosition(1, 0, 3))).isEqualTo("Rue de LA Paix");
  }

  @Test
  void textOfIsEmptyForAPositionOnAnUnknownPage() {
    ExtractedText text = ExtractedText.from(List.of(new Page(1, List.of(new Word("Facture", ANY)))));

    assertThat(text.textOf(new TextPosition(2, 0, 0))).isEmpty();
  }
}
