package be.lafargue.paperwork.core.text;

/**
 * Maps a range {@code [start,end)} of {@link ExtractedText#normalizedText()} back to the word it
 * came from: page number and index of the word within that page's {@link Page#words()}.
 */
public record NormalizedWord(int start, int end, int page, int wordIndex) {}
