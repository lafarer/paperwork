package be.lafargue.paperwork.web;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * The documents currently checked for group validation (analyse-fonctionnelle.md §6.1, backlog.md
 * tranche 9). Kept in memory, not persisted: the application is single-instance and
 * mono-utilisateur, so the selection does not need to survive a restart. Living in its own bean
 * (rather than request state) lets it survive the inbox's periodic htmx refresh and a filter
 * change, since neither recreates this component.
 */
@Component
public class SelectionService {

  private final Set<String> selected = Collections.synchronizedSet(new LinkedHashSet<>());

  public boolean isSelected(String relativePath) {
    return selected.contains(relativePath);
  }

  public void toggle(String relativePath, boolean checked) {
    if (checked) {
      selected.add(relativePath);
    } else {
      selected.remove(relativePath);
    }
  }

  public void selectAll(List<String> relativePaths) {
    selected.addAll(relativePaths);
  }

  public void deselectAll(List<String> relativePaths) {
    selected.removeAll(relativePaths);
  }

  public void clear() {
    selected.clear();
  }

  /** Drops entries for documents no longer in the inbox, so a file archived or deleted outside the selection screen does not linger. */
  public void retainOnly(List<String> existingRelativePaths) {
    selected.retainAll(existingRelativePaths);
  }

  public List<String> selected() {
    synchronized (selected) {
      return List.copyOf(selected);
    }
  }

  public int size() {
    return selected.size();
  }
}
