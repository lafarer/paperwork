package be.lafargue.paperwork.core.detection;

import be.lafargue.paperwork.core.text.TextPosition;
import java.util.List;

/**
 * A type found in a document's text, with which of its keywords matched (analyse-fonctionnelle.md
 * 5.3) and where each matched keyword occurs, for highlighting (analyse-fonctionnelle.md 6.2).
 */
public record TypeCandidate(String name, List<KeywordMatch> keywordMatches) {

  public TypeCandidate {
    keywordMatches = List.copyOf(keywordMatches);
  }

  public int matchCount() {
    return keywordMatches.size();
  }

  public List<TextPosition> positions() {
    return keywordMatches.stream().flatMap(match -> match.positions().stream()).toList();
  }
}
