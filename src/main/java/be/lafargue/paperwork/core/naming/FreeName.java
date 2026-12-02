package be.lafargue.paperwork.core.naming;

import java.util.function.Predicate;

/**
 * Finds a name free of collision by trying {@code _2}, {@code _3}... (architecture.md 4.4).
 * Knows nothing of the disk: the caller decides what "already exists" means.
 */
public final class FreeName {

  private FreeName() {}

  public static String find(String baseName, Predicate<String> nameExists) {
    if (!nameExists.test(baseName)) {
      return baseName;
    }
    int suffix = 2;
    String candidate;
    do {
      candidate = baseName + "_" + suffix;
      suffix++;
    } while (nameExists.test(candidate));
    return candidate;
  }
}
