package be.lafargue.paperwork.core.definitions;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Immutable snapshot of every definition, replaced as a whole after each change (architecture.md
 * 6.3).
 */
public record Definitions(int version, List<Type> types, List<Rule> rules, List<Category> categories, List<Tag> tags) {

  public static final int CURRENT_VERSION = 1;

  public Definitions {
    types = List.copyOf(types);
    rules = List.copyOf(rules);
    categories = List.copyOf(categories);
    tags = List.copyOf(tags);
  }

  public Definitions(int version, List<Type> types) {
    this(version, types, List.of(), List.of(), List.of());
  }

  public Definitions(int version, List<Type> types, List<Rule> rules) {
    this(version, types, rules, List.of(), List.of());
  }

  public static Definitions empty() {
    return new Definitions(CURRENT_VERSION, List.of(), List.of(), List.of(), List.of());
  }

  public List<Type> activeTypes() {
    return types.stream().filter(Type::active).toList();
  }

  public List<Rule> activeRules() {
    return rules.stream().filter(Rule::active).toList();
  }

  public List<Category> activeCategories() {
    return categories.stream().filter(Category::active).toList();
  }

  /** A tag counts only if both it and its category are active; an inactive category hides all its tags. */
  public List<Tag> activeTags() {
    Map<String, Boolean> categoryActiveById = categories.stream().collect(Collectors.toMap(Category::id, Category::active));
    return tags.stream().filter(Tag::active).filter(tag -> Boolean.TRUE.equals(categoryActiveById.get(tag.categoryId()))).toList();
  }

  public Optional<Type> typeById(String id) {
    return types.stream().filter(type -> type.id().equals(id)).findFirst();
  }

  public Optional<Type> typeByName(String name) {
    return types.stream().filter(type -> type.name().equals(name)).findFirst();
  }

  public Optional<Rule> ruleById(String id) {
    return rules.stream().filter(rule -> rule.id().equals(id)).findFirst();
  }

  public Optional<Category> categoryById(String id) {
    return categories.stream().filter(category -> category.id().equals(id)).findFirst();
  }

  public Optional<Tag> tagById(String id) {
    return tags.stream().filter(tag -> tag.id().equals(id)).findFirst();
  }
}
