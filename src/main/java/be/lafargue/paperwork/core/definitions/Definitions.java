package be.lafargue.paperwork.core.definitions;

import java.util.List;

/**
 * Immutable snapshot of every definition, replaced as a whole after each change (architecture.md
 * 6.3). Grows a list per kind as tranches introduce genres, tags and rules.
 */
public record Definitions(int version, List<Type> types) {

  public static final int CURRENT_VERSION = 1;

  public Definitions {
    types = List.copyOf(types);
  }

  public static Definitions empty() {
    return new Definitions(CURRENT_VERSION, List.of());
  }

  public List<Type> activeTypes() {
    return types.stream().filter(Type::active).toList();
  }
}
