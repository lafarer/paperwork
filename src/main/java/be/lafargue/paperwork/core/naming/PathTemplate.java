package be.lafargue.paperwork.core.naming;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces {@code {token}} placeholders in a rule's path or file name template with known values
 * (analyse-fonctionnelle.md 4.3). A token with no known value is left as-is: a path can be
 * previewed in the review before the date is known, and resolved fully only at validation.
 */
public final class PathTemplate {

  private static final Pattern TOKEN = Pattern.compile("\\{([^{}]+)\\}");

  private PathTemplate() {}

  public static String resolve(String template, Map<String, String> values) {
    Matcher matcher = TOKEN.matcher(template);
    StringBuilder result = new StringBuilder();
    while (matcher.find()) {
      String value = values.get(matcher.group(1));
      matcher.appendReplacement(result, Matcher.quoteReplacement(value != null ? value : matcher.group()));
    }
    matcher.appendTail(result);
    return result.toString();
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
