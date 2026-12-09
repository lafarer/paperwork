package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.text.TextPosition;
import java.util.List;

/**
 * A tag whose search values were found in a document's text (analyse-fonctionnelle.md 5.3), with
 * where each matched value occurs, for highlighting in its category's color (analyse-fonctionnelle.md
 * 6.2).
 */
public record TagCandidate(String id, String name, List<TextPosition> positions) {

  public TagCandidate {
    positions = List.copyOf(positions);
  }

  public TagCandidate(String id, String name) {
    this(id, name, List.of());
  }
}
