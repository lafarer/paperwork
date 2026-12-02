package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Genre;
import java.util.List;

/** A genre row for its management page, with the tags and rules that would be left dangling by a deletion (backlog.md tranche 10). */
public record GenreAdminRow(DefinitionRow<Genre> row, List<String> citingTagNames, List<String> citingRuleNames) {

  public boolean cited() {
    return !citingTagNames.isEmpty() || !citingRuleNames.isEmpty();
  }
}
