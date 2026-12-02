package be.lafargue.paperwork.core.definitions;

/**
 * Says, for one case, what path and name to give (analyse-fonctionnelle.md 3.4). {@code fileName}
 * is {@code null} when absent, in which case the default template applies under {@code path}.
 */
public record Rule(
    String id, String name, String typeId, ContainsExpression contains, String path, String fileName, boolean active) {}
