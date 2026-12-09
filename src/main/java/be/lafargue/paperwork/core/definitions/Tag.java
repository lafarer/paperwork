package be.lafargue.paperwork.core.definitions;

/**
 * A concrete subject (a person, a home, a vehicle...) or issuer, recognized by its search values
 * and belonging to one {@link Category} (analyse-fonctionnelle.md 3.3). {@code id} is stable: a rule
 * designates a tag by it, so renaming the tag never breaks a rule.
 */
public record Tag(String id, String name, String categoryId, ContainsExpression searchValues, boolean active) {

  public Tag {
    id = Require.nonBlank(id, "id");
    name = Require.nonBlank(name, "name");
    categoryId = Require.nonBlank(categoryId, "categoryId");
    if (searchValues == null) {
      throw new IllegalArgumentException("searchValues is required");
    }
  }
}
