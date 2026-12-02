package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Tag;
import java.util.List;

/** A tag row for its management page, with the rule names that would be left dangling by a deletion (backlog.md tranche 10). */
public record TagAdminRow(DefinitionRow<Tag> row, List<String> citingRuleNames) {

  public boolean cited() {
    return !citingRuleNames.isEmpty();
  }
}
