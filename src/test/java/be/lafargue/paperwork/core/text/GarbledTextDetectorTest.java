package be.lafargue.paperwork.core.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class GarbledTextDetectorTest {

  @Test
  void detectsWordsWithManyLetterDigitAlternationsAsGarbled() {
    List<Word> words =
        wordsOf(
            "HR.PEE3VMA1AUUT9LN", "RR.E1/C2RE", "COHEQTUES-AREPALS", "97111", "DE", "2C1.80P00.0");

    assertThat(GarbledTextDetector.isGarbled(words)).isTrue();
  }

  @Test
  void doesNotFlagANormalFrenchSentence() {
    List<Word> words = wordsOf("Voici", "votre", "facture", "du", "mois", "de", "decembre");

    assertThat(GarbledTextDetector.isGarbled(words)).isFalse();
  }

  @Test
  void doesNotFlagALongPurelyNumericReference() {
    List<Word> words = wordsOf("Reference", "contrat", "123456789012345", "IBAN", "BE68539007547034");

    assertThat(GarbledTextDetector.isGarbled(words)).isFalse();
  }

  @Test
  void doesNotFlagOneOddWordInAnOtherwiseNormalText() {
    List<Word> words =
        wordsOf(
            "Voici", "votre", "facture", "HR.PEE3VMA1AUUT9LN", "du", "mois", "de", "decembre", "merci",
            "bonne", "journee", "cordialement", "signature", "fin", "page");

    assertThat(GarbledTextDetector.isGarbled(words)).isFalse();
  }

  @Test
  void emptyWordListIsNotGarbled() {
    assertThat(GarbledTextDetector.isGarbled(List.of())).isFalse();
  }

  private static List<Word> wordsOf(String... texts) {
    return List.of(texts).stream().map(text -> new Word(text, new Rectangle(0, 0, 0, 0))).collect(Collectors.toList());
  }
}
