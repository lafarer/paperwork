package be.lafargue.paperwork.core.definitions;

import java.util.List;

/**
 * Says, for one case, what path and name to give (analyse-fonctionnelle.md 3.4). {@code typeIds}
 * lets several types lead to the same rule (e.g. "invoice" and "payment notice" both archived under
 * the same path), without having the rule's own name or path depend on which one was matched:
 * {@code {type}} in the path or name template always resolves to the document's selected type, not
 * to one of the rule's typeIds. {@code contains} is {@code null} when absent: most rules need only a
 * type and requested categories to tell cases apart (e.g. a car invoice from a home invoice from the
 * same issuer); {@code contains} is for the rarer case where it is the document's own nature, not
 * its subject, that distinguishes it (e.g. a regular bill from a charging-station one from the same
 * issuer). {@code fileName} is {@code null} when absent, in which case the default template applies
 * under {@code path}. {@code preferredDateLabel} is {@code null} when absent; when set, it orients
 * the preselection of the date among those found in the document (analyse-fonctionnelle.md 7).
 * {@code requestedCategories} (category ids) are the categories used in the path or name, whose value the
 * review must ask for when missing, and which break a tie between otherwise equally matching rules
 * (analyse-fonctionnelle.md 3.4, 7) — see {@code Detector.matchRules}.
 */
public record Rule(
    String id,
    String name,
    List<String> typeIds,
    ContainsExpression contains,
    String path,
    String fileName,
    String preferredDateLabel,
    List<String> requestedCategories,
    boolean active) {

  public Rule {
    id = Require.nonBlank(id, "id");
    name = Require.nonBlank(name, "name");
    if (typeIds == null || typeIds.isEmpty()) {
      throw new IllegalArgumentException("A rule needs at least one type");
    }
    typeIds = List.copyOf(typeIds);
    path = stripTrailingSlash(stripLeadingSlash(Require.nonBlank(path, "path")));
    fileName = fileName == null ? null : stripLeadingSlash(fileName);
    requestedCategories = requestedCategories == null ? List.of() : List.copyOf(requestedCategories);
  }

  /**
   * {@code path} is always relative to the archive root - a leading slash would make
   * {@code java.nio.file.Path.resolve} treat it as absolute and ignore that root entirely
   * (ArchiveFiles' own "escapes the archive root" check would then reject it at archiving time).
   * {@code path + "/" + fileName} (ArchivingService's own join) must also never get a double or a
   * missing slash.
   */
  private static String stripTrailingSlash(String value) {
    return value.length() > 1 && value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
  }

  private static String stripLeadingSlash(String value) {
    return value.length() > 1 && value.startsWith("/") ? value.substring(1) : value;
  }

  public Rule(
      String id, String name, List<String> typeIds, ContainsExpression contains, String path, String fileName, boolean active) {
    this(id, name, typeIds, contains, path, fileName, null, List.of(), active);
  }

  public Rule(
      String id,
      String name,
      List<String> typeIds,
      ContainsExpression contains,
      String path,
      String fileName,
      String preferredDateLabel,
      boolean active) {
    this(id, name, typeIds, contains, path, fileName, preferredDateLabel, List.of(), active);
  }
}
