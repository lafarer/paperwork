package be.lafargue.paperwork.web;

/**
 * One run of a page's extracted text (analyse-fonctionnelle.md 6.2): either plain ({@code kind}
 * {@code null}) or belonging to a detected type/tag/date. Always shown - unlike its image
 * counterpart ({@link Highlight}), not tied to the candidates' own current selection (there is
 * only one highlight-toggle eye per field, for the selected value; a non-selected candidate would
 * otherwise have no way to ever be shown here).
 */
public record TextSegment(String text, String kind) {

  public boolean highlighted() {
    return kind != null;
  }
}
