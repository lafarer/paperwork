package be.lafargue.paperwork.core.definitions;

/**
 * A concrete subject (a person, a home, a vehicle...) or issuer, recognized by its search values
 * and belonging to one {@link Genre} (analyse-fonctionnelle.md 3.3). {@code id} is stable: a rule
 * designates a tag by it, so renaming the tag never breaks a rule.
 */
public record Tag(String id, String name, String genreId, ContainsExpression searchValues, boolean active) {}
