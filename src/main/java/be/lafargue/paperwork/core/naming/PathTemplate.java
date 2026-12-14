package be.lafargue.paperwork.core.naming;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Replaces {@code {token}} placeholders in a rule's path or file name template with known values
 * (analyse-fonctionnelle.md 4.3), then slugifies each part that no longer has an unresolved token
 * - the fixed text of a rule is slugified exactly like a tag value (analyse-fonctionnelle.md 4.1).
 * A part with a token that has no known value yet is left as-is, braces included: a path can be
 * previewed in the review before the date is known, and resolved fully only at validation.
 *
 * <p>{@link #resolve} splits a path template on {@code /}, its only structural separator -
 * elsewhere in a part (say a literal {@code _}), it's just text to slugify. {@link
 * #resolveFileName} splits a file name template on {@code _} instead, the separator {@link
 * NameTemplate#join} itself uses between a name's parts - so {@code {date}_fiche-de-paie_acme}
 * keeps its underscores and only slugifies each part on either side of them.
 */
public final class PathTemplate {

  private static final Pattern TOKEN = Pattern.compile("\\{([^{}]+)\\}");

  private PathTemplate() {}

  public static String resolve(String template, Map<String, String> values) {
    return resolveParts(template, "/", values);
  }

  public static String resolveFileName(String template, Map<String, String> values) {
    return resolveParts(template, "_", values);
  }

  private static String resolveParts(String template, String separator, Map<String, String> values) {
    return Arrays.stream(template.split(Pattern.quote(separator), -1))
        .map(part -> resolvePart(part, values))
        .collect(Collectors.joining(separator));
  }

  private static String resolvePart(String part, Map<String, String> values) {
    Matcher matcher = TOKEN.matcher(part);
    StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      String value = values.get(matcher.group(1));
      matcher.appendReplacement(result, Matcher.quoteReplacement(value != null ? value : matcher.group()));
    }
    matcher.appendTail(result);
    String resolved = result.toString();
    return TOKEN.matcher(resolved).find() ? resolved : Slugifier.slugify(resolved);
  }

  /** Names of every {@code {token}} found in the template, in order of appearance (braces stripped). */
  public static List<String> tokensIn(String template) {
    List<String> tokens = new ArrayList<>();
    Matcher matcher = TOKEN.matcher(template);
    while (matcher.find()) {
      tokens.add(matcher.group(1));
    }
    return tokens;
  }
}
