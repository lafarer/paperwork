package be.lafargue.paperwork.core.dates;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Recognizes the date formats of analyse-fonctionnelle.md §7 in a line of raw text: numeric
 * day-month-year (same separator among {@code /}, {@code .}, {@code -} on both sides, 1 or 2
 * digit day/month, 2 or 4 digit year), ISO, day + month name (fr/nl/en, abbreviated or not) +
 * year, English order "Month Day, Year", and month + year (day defaults to the 1st). The day is
 * always read before the month, so the American month/day order is never tried and naturally
 * rejected when the first number is not a valid day for the second as a month. A match whose
 * value is not a real calendar date, or falls outside 1950..today+2 years, is silently dropped.
 */
final class DateFormats {

  record Match(int start, int end, LocalDate date) {}

  private static final String[] MONTHS = {
    "janvier|janv\\.?|jan\\.?|januari|january",
    "f[ée]vrier|f[ée]vr\\.?|f[ée]v\\.?|februari|february|feb\\.?",
    "mars|mar\\.?|maart|mrt\\.?|march",
    "avril|avr\\.?|april|apr\\.?",
    "mai|mei|may",
    "juin|juni|jun\\.?|june",
    "juillet|juil\\.?|juli|jul\\.?|july",
    "ao[uû]t|augustus|aug\\.?|august",
    "septembre|sept\\.?|sep\\.?|september",
    "octobre|oct\\.?|oktober|okt\\.?|october",
    "novembre|nov\\.?|november",
    "d[ée]cembre|d[ée]c\\.?|december|dec\\.?"
  };

  private static final Pattern[] MONTH_PATTERNS =
      Arrays.stream(MONTHS).map(alt -> Pattern.compile(alt, Pattern.CASE_INSENSITIVE)).toArray(Pattern[]::new);

  private static final String MONTH_GROUP = "(" + String.join("|", MONTHS) + ")";

  private static final Pattern ISO = Pattern.compile("\\b(\\d{4})-(\\d{1,2})-(\\d{1,2})\\b");
  private static final Pattern NUMERIC_DMY =
      Pattern.compile("\\b(\\d{1,2})([/.\\-])(\\d{1,2})\\2(\\d{4}|\\d{2})\\b");
  private static final Pattern DAY_MONTHNAME_YEAR =
      Pattern.compile("\\b(\\d{1,2})(?:er)?\\s+" + MONTH_GROUP + "\\.?\\s+(\\d{4})\\b", Pattern.CASE_INSENSITIVE);
  private static final Pattern MONTHNAME_DAY_YEAR =
      Pattern.compile("\\b" + MONTH_GROUP + "\\.?\\s+(\\d{1,2}),?\\s+(\\d{4})\\b", Pattern.CASE_INSENSITIVE);
  private static final Pattern NUMERIC_MONTH_YEAR = Pattern.compile("\\b(\\d{1,2})/(\\d{4})\\b");
  private static final Pattern MONTHNAME_YEAR =
      Pattern.compile("\\b" + MONTH_GROUP + "\\.?\\s+(\\d{4})\\b", Pattern.CASE_INSENSITIVE);

  /** Tried in this order at each position: the most specific (longest) format wins a tie on where it starts. */
  private static final Pattern[] PRIORITY = {
    ISO, NUMERIC_DMY, DAY_MONTHNAME_YEAR, MONTHNAME_DAY_YEAR, NUMERIC_MONTH_YEAR, MONTHNAME_YEAR
  };

  private DateFormats() {}

  static List<Match> scan(String text, LocalDate today) {
    List<Match> matches = new ArrayList<>();
    int cursor = 0;
    while (cursor <= text.length()) {
      Matcher best = null;
      for (Pattern pattern : PRIORITY) {
        Matcher candidate = pattern.matcher(text);
        if (candidate.find(cursor) && (best == null || candidate.start() < best.start())) {
          best = candidate;
        }
      }
      if (best == null) {
        break;
      }
      LocalDate date = parse(best);
      if (date != null && isInRange(date, today)) {
        matches.add(new Match(best.start(), best.end(), date));
      }
      cursor = best.end();
    }
    return matches;
  }

  private static LocalDate parse(Matcher matcher) {
    try {
      Pattern pattern = matcher.pattern();
      if (pattern == ISO) {
        return LocalDate.of(
            Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)));
      }
      if (pattern == NUMERIC_DMY) {
        int day = Integer.parseInt(matcher.group(1));
        int month = Integer.parseInt(matcher.group(3));
        int year = yearOf(matcher.group(4));
        return LocalDate.of(year, month, day);
      }
      if (pattern == DAY_MONTHNAME_YEAR) {
        int day = Integer.parseInt(matcher.group(1));
        int month = monthOf(matcher.group(2));
        int year = Integer.parseInt(matcher.group(3));
        return month < 0 ? null : LocalDate.of(year, month, day);
      }
      if (pattern == MONTHNAME_DAY_YEAR) {
        int month = monthOf(matcher.group(1));
        int day = Integer.parseInt(matcher.group(2));
        int year = Integer.parseInt(matcher.group(3));
        return month < 0 ? null : LocalDate.of(year, month, day);
      }
      if (pattern == NUMERIC_MONTH_YEAR) {
        int month = Integer.parseInt(matcher.group(1));
        int year = Integer.parseInt(matcher.group(2));
        return LocalDate.of(year, month, 1);
      }
      if (pattern == MONTHNAME_YEAR) {
        int month = monthOf(matcher.group(1));
        int year = Integer.parseInt(matcher.group(2));
        return month < 0 ? null : LocalDate.of(year, month, 1);
      }
      return null;
    } catch (DateTimeException | NumberFormatException e) {
      return null;
    }
  }

  private static int yearOf(String raw) {
    if (raw.length() == 4) {
      return Integer.parseInt(raw);
    }
    int yy = Integer.parseInt(raw);
    return yy <= 49 ? 2000 + yy : 1900 + yy;
  }

  private static int monthOf(String text) {
    String trimmed = text.trim();
    for (int i = 0; i < MONTH_PATTERNS.length; i++) {
      if (MONTH_PATTERNS[i].matcher(trimmed).matches()) {
        return i + 1;
      }
    }
    return -1;
  }

  private static boolean isInRange(LocalDate date, LocalDate today) {
    return !date.isBefore(LocalDate.of(1950, 1, 1)) && !date.isAfter(today.plusYears(2));
  }
}
