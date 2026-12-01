package be.lafargue.paperwork.core.text;

import java.util.List;

/** One page of a document, with its words in reading order. {@code number} is 1-based. */
public record Page(int number, List<Word> words) {

  public Page {
    if (number < 1) {
      throw new IllegalArgumentException("A page number is 1-based, got " + number);
    }
    words = List.copyOf(words);
  }
}
