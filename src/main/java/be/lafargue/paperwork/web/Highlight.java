package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.text.Rectangle;
import java.time.LocalDate;

/**
 * One highlighted rectangle in the preview (analyse-fonctionnelle.md 6.2): {@code kind} is
 * {@code "type"}, {@code "tag"} or {@code "date"}, matching a CSS class and a legend entry.
 * {@code genreId}/{@code color} are set only for a {@code "tag"} highlight (its genre's own
 * color); {@code dateValue} only for a {@code "date"} highlight, read back when it is clicked.
 */
public record Highlight(int page, Rectangle rectangle, String kind, String genreId, String color, LocalDate dateValue) {

  public static Highlight type(int page, Rectangle rectangle) {
    return new Highlight(page, rectangle, "type", null, null, null);
  }

  public static Highlight tag(int page, Rectangle rectangle, String genreId, String color) {
    return new Highlight(page, rectangle, "tag", genreId, color, null);
  }

  public static Highlight date(int page, Rectangle rectangle, LocalDate dateValue) {
    return new Highlight(page, rectangle, "date", null, null, dateValue);
  }
}
