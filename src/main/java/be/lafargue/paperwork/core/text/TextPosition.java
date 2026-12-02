package be.lafargue.paperwork.core.text;

/**
 * A range of contiguous words on one page (indices into that page's {@link Page#words()}), used
 * to locate a match in the original document for highlighting (architecture.md §4.2, §4.3).
 */
public record TextPosition(int page, int wordStart, int wordEnd) {}
