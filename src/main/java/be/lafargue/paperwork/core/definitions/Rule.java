package be.lafargue.paperwork.core.definitions;

import java.util.List;

/**
 * Says, for one case, what path and name to give (analyse-fonctionnelle.md 3.4). {@code contains}
 * is {@code null} when absent: most rules need only a type and requested genres to tell cases
 * apart (e.g. a car invoice from a home invoice from the same issuer); {@code contains} is for the
 * rarer case where it is the document's own nature, not its subject, that distinguishes it (e.g. a
 * regular bill from a charging-station one from the same issuer). {@code fileName} is {@code null}
 * when absent, in which case the default template applies under {@code path}. {@code
 * preferredDateLabel} is {@code null} when absent; when set, it orients the preselection of the
 * date among those found in the document (analyse-fonctionnelle.md 7). {@code requestedGenres}
 * (genre ids) are the genres used in the path or name, whose value the review must ask for when
 * missing, and which break a tie between otherwise equally matching rules (analyse-fonctionnelle.md
 * 3.4, 7) — see {@code Detector.matchRules}.
 */
public record Rule(
    String id,
    String name,
    String typeId,
    ContainsExpression contains,
    String path,
    String fileName,
    String preferredDateLabel,
    List<String> requestedGenres,
    boolean active) {

  public Rule {
    requestedGenres = List.copyOf(requestedGenres);
  }

  public Rule(String id, String name, String typeId, ContainsExpression contains, String path, String fileName, boolean active) {
    this(id, name, typeId, contains, path, fileName, null, List.of(), active);
  }

  public Rule(
      String id,
      String name,
      String typeId,
      ContainsExpression contains,
      String path,
      String fileName,
      String preferredDateLabel,
      boolean active) {
    this(id, name, typeId, contains, path, fileName, preferredDateLabel, List.of(), active);
  }
}
