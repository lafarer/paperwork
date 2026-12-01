package be.lafargue.paperwork.core.text;

/** A word's bounding box, normalized between 0 and 1 relative to the page (architecture.md D7). */
public record Rectangle(double x0, double y0, double x1, double y1) {

  public Rectangle {
    if (x0 < 0 || y0 < 0 || x1 > 1 || y1 > 1 || x0 > x1 || y0 > y1) {
      throw new IllegalArgumentException(
          "A rectangle must stay within [0,1] with x0<=x1 and y0<=y1: (%s,%s,%s,%s)"
              .formatted(x0, y0, x1, y1));
    }
  }
}
