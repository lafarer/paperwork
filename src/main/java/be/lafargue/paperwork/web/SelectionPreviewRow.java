package be.lafargue.paperwork.web;

import java.util.List;

/**
 * One document checked for group validation, with the archive path it would get, or why it
 * cannot be computed yet (backlog.md tranche 9 : aperçu avant la validation groupée). A row with
 * neither an {@code archivePath} nor {@code dateMissing}/{@code missingCategoryNames} means the file
 * is no longer in the inbox (archived or deleted outside this screen).
 */
public record SelectionPreviewRow(String relativePath, String archivePath, boolean dateMissing, List<String> missingCategoryNames) {

  public SelectionPreviewRow {
    missingCategoryNames = List.copyOf(missingCategoryNames);
  }

  public boolean complete() {
    return archivePath != null;
  }
}
