package be.lafargue.paperwork.core.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhraseMatcherTest {

  @Test
  void findAllReturnsEveryOccurrenceAtWordBoundaries() {
    String text = PhraseMatcher.pad("facture facture du mois, voir aussi la facture suivante");

    assertThat(PhraseMatcher.findAll(text, "facture"))
        .containsExactly(new PhraseMatcher.Span(0, 7), new PhraseMatcher.Span(8, 15), new PhraseMatcher.Span(39, 46));
  }

  @Test
  void findAllDoesNotMatchAKeywordInsideALongerWord() {
    String text = PhraseMatcher.pad("facturation mensuelle");

    assertThat(PhraseMatcher.findAll(text, "facture")).isEmpty();
  }

  @Test
  void findAllMatchesAMultiWordPhraseAsOneSpan() {
    String text = PhraseMatcher.pad("rue de la paix bruxelles");

    assertThat(PhraseMatcher.findAll(text, "rue de la paix")).containsExactly(new PhraseMatcher.Span(0, 14));
  }

  @Test
  void findAllIsEmptyForABlankPhrase() {
    String text = PhraseMatcher.pad("facture du mois");

    assertThat(PhraseMatcher.findAll(text, "  ")).isEmpty();
  }
}
