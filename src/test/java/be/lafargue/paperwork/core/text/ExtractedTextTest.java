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
}
