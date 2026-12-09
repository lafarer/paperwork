package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.text.Rectangle;
import java.time.LocalDate;

/**
 * One highlighted rectangle in the preview (analyse-fonctionnelle.md 6.2): {@code kind} is
 * {@code "type"}, {@code "tag"} or {@code "date"}, matching a CSS class. {@code categoryId}/{@code
 * color} are set only for a {@code "tag"} highlight (its category's own color); {@code dateValue}
 * only for a {@code "date"} highlight, read back when it is clicked. {@code candidateKey}
 * identifies which candidate badge toggles this highlight (the type's own name, the tag's id, or
 * the date occurrence's own position); {@code visibleByDefault} is true for the one the review
 * already has selected.
 */
public record Highlight(
    int page, Rectangle rectangle, String kind, String categoryId, String color, String candidateKey, boolean visibleByDefault, LocalDate dateValue) {

  public static Highlight type(int page, Rectangle rectangle, String typeName, boolean visibleByDefault) {
    return new Highlight(page, rectangle, "type", null, null, typeName, visibleByDefault, null);
  }

  public static Highlight tag(int page, Rectangle rectangle, String categoryId, String color, String tagId, boolean visibleByDefault) {
    return new Highlight(page, rectangle, "tag", categoryId, color, tagId, visibleByDefault, null);
  }

  public static Highlight date(int page, Rectangle rectangle, LocalDate dateValue, String candidateKey, boolean visibleByDefault) {
    return new Highlight(page, rectangle, "date", null, null, candidateKey, visibleByDefault, dateValue);
  }
}
