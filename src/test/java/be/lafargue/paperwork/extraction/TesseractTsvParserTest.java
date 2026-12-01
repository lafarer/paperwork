package be.lafargue.paperwork.extraction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import be.lafargue.paperwork.core.text.Word;
import java.util.List;
import org.junit.jupiter.api.Test;

class TesseractTsvParserTest {

  private static final String TSV =
      """
      level\tpage_num\tblock_num\tpar_num\tline_num\tword_num\tleft\ttop\twidth\theight\tconf\ttext
      1\t1\t0\t0\t0\t0\t0\t0\t600\t800\t-1\t
      2\t1\t1\t0\t0\t0\t50\t40\t500\t30\t-1\t
      3\t1\t1\t1\t0\t0\t50\t40\t500\t30\t-1\t
      4\t1\t1\t1\t1\t0\t50\t40\t200\t30\t-1\t
      5\t1\t1\t1\t1\t1\t50\t40\t90\t30\t96.5\tFacture
      5\t1\t1\t1\t1\t2\t150\t40\t100\t30\t91.2\tSWDE
      5\t1\t1\t1\t1\t3\t260\t40\t0\t0\t0\t
      """;

  @Test
  void keepsOnlyWordLevelRowsWithNonBlankText() {
    List<Word> words = TesseractTsvParser.parse(TSV, 600, 800);

    assertThat(words)
        .extracting(Word::text)
        .containsExactly("Facture", "SWDE");
  }

  @Test
  void normalizesPositionsByImageDimensions() {
    List<Word> words = TesseractTsvParser.parse(TSV, 600, 800);

    assertThat(words)
        .extracting(w -> tuple(w.rectangle().x0(), w.rectangle().y0(), w.rectangle().x1(), w.rectangle().y1()))
        .containsExactly(
            tuple(50.0 / 600, 40.0 / 800, 140.0 / 600, 70.0 / 800),
            tuple(150.0 / 600, 40.0 / 800, 250.0 / 600, 70.0 / 800));
  }

  @Test
  void anEmptyOutputYieldsNoWords() {
    assertThat(TesseractTsvParser.parse("", 600, 800)).isEmpty();
  }

  @Test
  void aHeaderOnlyOutputYieldsNoWords() {
    assertThat(TesseractTsvParser.parse("level\tleft\ttop\twidth\theight\ttext\n", 600, 800)).isEmpty();
  }
}
