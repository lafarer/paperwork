package be.lafargue.paperwork.core.definitions;

import java.util.List;

/** What a document is, recognized from its form, not its sender (analyse-fonctionnelle.md 3.1). */
public record Type(String id, String name, List<String> keywords, boolean active) {

  public Type {
    keywords = List.copyOf(keywords);
  }
}
