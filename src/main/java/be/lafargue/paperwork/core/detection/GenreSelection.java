package be.lafargue.paperwork.core.detection;

import java.util.List;

/**
 * The tags found for one genre, and the value retained for it: either the id of one of the
 * {@code candidates} (a real tag) or free text typed in the review, or {@code null} when nothing
 * is retained yet (analyse-fonctionnelle.md 5.3 étape 2, 6.2).
 */
public record GenreSelection(String genreId, String genreName, List<TagCandidate> candidates, String selectedValue) {

  public GenreSelection {
    candidates = List.copyOf(candidates);
  }
}
