package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.text.TextPosition;
import java.util.List;

/**
 * A type found in a document's text, with how many of its keywords matched (analyse-fonctionnelle.md
 * 5.3) and where each matched keyword occurs, for highlighting (analyse-fonctionnelle.md 6.2).
 */
public record TypeCandidate(String name, int matchCount, List<TextPosition> positions) {

  public TypeCandidate {
    positions = List.copyOf(positions);
  }

  public TypeCandidate(String name, int matchCount) {
    this(name, matchCount, List.of());
  }
}
