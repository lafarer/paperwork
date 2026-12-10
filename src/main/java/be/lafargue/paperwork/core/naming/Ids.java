package be.lafargue.paperwork.core.naming;

import java.util.UUID;

/**
 * A fresh, stable id for a new definition (type/category/tag/rule) - opaque and independent of its
 * name, so renaming never changes it (unlike a name-derived slug, which did).
 */
public final class Ids {

  private Ids() {}

  public static String fresh() {
    return UUID.randomUUID().toString();
  }
}
