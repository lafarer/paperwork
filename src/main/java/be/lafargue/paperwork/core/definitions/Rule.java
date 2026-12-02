package be.lafargue.paperwork.core.definitions;

/**
 * Says, for one case, what path and name to give (analyse-fonctionnelle.md 3.4). {@code fileName}
 * is {@code null} when absent, in which case the default template applies under {@code path}.
 * {@code preferredDateLabel} is {@code null} when absent; when set, it orients the preselection of
 * the date among those found in the document (analyse-fonctionnelle.md 7).
 */
public record Rule(
    String id,
    String name,
    String typeId,
    ContainsExpression contains,
    String path,
    String fileName,
    String preferredDateLabel,
    boolean active) {

  public Rule(String id, String name, String typeId, ContainsExpression contains, String path, String fileName, boolean active) {
    this(id, name, typeId, contains, path, fileName, null, active);
  }
}
