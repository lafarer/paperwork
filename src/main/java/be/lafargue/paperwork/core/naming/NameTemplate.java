package be.lafargue.paperwork.core.naming;

import java.util.List;
import java.util.stream.Collectors;

/** Joins a name's parts with {@code _}, dropping the ones that are absent (analyse-fonctionnelle.md 4.2). */
public final class NameTemplate {

  private NameTemplate() {}

  public static String join(List<String> parts) {
    return parts.stream()
        .filter(part -> part != null && !part.isBlank())
        .collect(Collectors.joining("_"));
  }
}
