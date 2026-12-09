package be.lafargue.paperwork.core.detection;

import java.util.List;

/**
 * The tags found for one category, and the value retained for it: either the id of one of the
 * {@code candidates} (a real tag) or free text typed in the review, or {@code null} when nothing
 * is retained yet (analyse-fonctionnelle.md 5.3 étape 2, 6.2).
 */
public record CategorySelection(String categoryId, String categoryName, List<TagCandidate> candidates, String selectedValue) {

  public CategorySelection {
    candidates = List.copyOf(candidates);
  }
}
