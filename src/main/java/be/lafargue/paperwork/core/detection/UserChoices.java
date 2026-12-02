package be.lafargue.paperwork.core.detection;

import java.time.LocalDate;

/**
 * Choices made in the review, kept with the document's analysis and never overwritten by a
 * recalculation (analyse-fonctionnelle.md 5.4). Grows a field per tranche (tags...).
 */
public record UserChoices(String type, String ruleId, LocalDate date) {

  public static final UserChoices NONE = new UserChoices(null, null, null);

  public UserChoices(String type) {
    this(type, null, null);
  }

  public UserChoices(String type, String ruleId) {
    this(type, ruleId, null);
  }
}
