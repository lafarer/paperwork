package be.lafargue.paperwork.core.definitions;

import java.util.List;
import java.util.Optional;

/**
 * Immutable snapshot of every definition, replaced as a whole after each change (architecture.md
 * 6.3). Grows a list per kind as tranches introduce genres and tags.
 */
public record Definitions(int version, List<Type> types, List<Rule> rules) {

  public static final int CURRENT_VERSION = 1;

  public Definitions {
    types = List.copyOf(types);
    rules = List.copyOf(rules);
  }

  public Definitions(int version, List<Type> types) {
    this(version, types, List.of());
  }

  public static Definitions empty() {
    return new Definitions(CURRENT_VERSION, List.of(), List.of());
  }

  public List<Type> activeTypes() {
    return types.stream().filter(Type::active).toList();
  }

  public List<Rule> activeRules() {
    return rules.stream().filter(Rule::active).toList();
  }

  public Optional<Type> typeById(String id) {
    return types.stream().filter(type -> type.id().equals(id)).findFirst();
  }

  public Optional<Rule> ruleById(String id) {
    return rules.stream().filter(rule -> rule.id().equals(id)).findFirst();
  }
}
