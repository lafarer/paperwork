package be.lafargue.paperwork.web;

/**
 * One run of a page's extracted text (analyse-fonctionnelle.md 6.2): either plain ({@code kind}
 * {@code null}) or belonging to a detected type/tag/date, toggled the same way as its image
 * counterpart ({@link Highlight}) - same {@code kind}/{@code candidateKey}, read by the same
 * inline script in {@code preview.html}.
 */
public record TextSegment(String text, String kind, String candidateKey, boolean visibleByDefault) {

  public boolean highlighted() {
    return kind != null;
  }
}
