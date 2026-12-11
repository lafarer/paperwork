package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Category;
import java.util.List;

/** A category row for its management page, with the tags and rules that would be left dangling by a deletion (backlog.md tranche 10). */
public record CategoryAdminRow(DefinitionRow<Category> row, List<String> citingTagNames, List<String> citingRuleNames) {

  public boolean cited() {
    return !citingTagNames.isEmpty() || !citingRuleNames.isEmpty();
  }

  public String variable() {
    return row().definition().variable();
  }
}
