package be.lafargue.paperwork.core.naming;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Turns any part of a name or path into its slug form (analyse-fonctionnelle.md 4.1). */
public final class Slugifier {

  private static final Pattern DIACRITICS = Pattern.compile("\\p{M}");
  private static final Pattern NOT_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");
  private static final Pattern LEADING_OR_TRAILING_DASHES = Pattern.compile("^-+|-+$");

  private Slugifier() {}

  public static String slugify(String value) {
    String withoutDiacritics =
        DIACRITICS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD)).replaceAll("");
    String dashed = NOT_ALPHANUMERIC.matcher(withoutDiacritics.toLowerCase(Locale.ROOT)).replaceAll("-");
    return LEADING_OR_TRAILING_DASHES.matcher(dashed).replaceAll("");
  }
}
