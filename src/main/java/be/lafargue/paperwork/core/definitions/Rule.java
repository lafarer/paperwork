package be.lafargue.paperwork.core.definitions;

import java.util.List;

/**
 * Says, for one case, what path and name to give (analyse-fonctionnelle.md 3.4). {@code fileName}
 * is {@code null} when absent, in which case the default template applies under {@code path}.
 * {@code preferredDateLabel} is {@code null} when absent; when set, it orients the preselection of
 * the date among those found in the document (analyse-fonctionnelle.md 7). {@code preciseTags}
 * (tag ids) must all be retained for the rule to apply; {@code requestedGenres} (genre ids) are
 * the genres used in the path or name, whose value the review must ask for when missing
 * (analyse-fonctionnelle.md 3.4, 7).
 */
public record Rule(
    String id,
    String name,
    String typeId,
    ContainsExpression contains,
    String path,
    String fileName,
    String preferredDateLabel,
    List<String> preciseTags,
    List<String> requestedGenres,
    boolean active) {

  public Rule {
    preciseTags = List.copyOf(preciseTags);
    requestedGenres = List.copyOf(requestedGenres);
  }

  public Rule(String id, String name, String typeId, ContainsExpression contains, String path, String fileName, boolean active) {
    this(id, name, typeId, contains, path, fileName, null, List.of(), List.of(), active);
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
    this(id, name, typeId, contains, path, fileName, preferredDateLabel, List.of(), List.of(), active);
  }
}
