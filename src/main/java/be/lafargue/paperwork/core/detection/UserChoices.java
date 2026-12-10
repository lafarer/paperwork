package be.lafargue.paperwork.core.detection;

import java.time.LocalDate;
import java.util.Map;

/**
 * Choices made in the review, kept with the document's analysis and never overwritten by a
 * recalculation (analyse-fonctionnelle.md 5.4). {@code typeId} and {@code ruleId} are ids, not
 * names, so renaming a type or a rule never loses a saved choice. {@code tagChoices} maps a
 * category id to either the id of a retained tag or free text typed for that category.
 */
public record UserChoices(String typeId, String ruleId, LocalDate date, Map<String, String> tagChoices) {

  public static final UserChoices NONE = new UserChoices(null, null, null, Map.of());

  public UserChoices {
    tagChoices = Map.copyOf(tagChoices);
  }

  public UserChoices(String typeId) {
    this(typeId, null, null, Map.of());
  }

  public UserChoices(String typeId, String ruleId) {
    this(typeId, ruleId, null, Map.of());
  }

  public UserChoices(String typeId, String ruleId, LocalDate date) {
    this(typeId, ruleId, date, Map.of());
  }
}
