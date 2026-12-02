package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Type;
import java.util.List;

/** A type row for its management page, with the rule names that would be left dangling by a deletion (backlog.md tranche 10). */
public record TypeAdminRow(DefinitionRow<Type> row, List<String> citingRuleNames) {

  public boolean cited() {
    return !citingRuleNames.isEmpty();
  }
}
