package be.lafargue.paperwork.web;

import java.util.List;

/** One page's extracted text, broken into plain and highlighted segments (the "Texte extrait" tab). */
public record HighlightedPageText(int number, List<TextSegment> segments) {

  public HighlightedPageText {
    segments = List.copyOf(segments);
  }
}
