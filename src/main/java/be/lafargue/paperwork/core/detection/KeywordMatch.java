package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.text.TextPosition;
import java.util.List;

/** One type keyword found in a document's text, and where it occurs (analyse-fonctionnelle.md 6.2). */
public record KeywordMatch(String keyword, List<TextPosition> positions) {

  public KeywordMatch {
    positions = List.copyOf(positions);
  }
}
