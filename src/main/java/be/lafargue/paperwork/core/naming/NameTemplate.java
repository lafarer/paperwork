package be.lafargue.paperwork.core.naming;

import java.time.LocalDate;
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

  /**
   * The {@code {date}_{type}} name used when no rule applies, or the selected rule has no file
   * name of its own (architecture.md 6.4). {@code date} may be {@code null} in the review's own
   * preview, before one is chosen.
   */
  public static String defaultName(LocalDate date, String typeName) {
    return join(
        List.of(
            date == null ? "" : Slugifier.slugify(date.toString()),
            typeName == null ? "" : Slugifier.slugify(typeName)));
  }
}
