package be.lafargue.paperwork.core.detection;

/**
 * Choices made in the review, kept with the document's analysis and never overwritten by a
 * recalculation (analyse-fonctionnelle.md 5.4). Grows a field per tranche (tags, date...).
 */
public record UserChoices(String type, String ruleId) {

  public static final UserChoices NONE = new UserChoices(null, null);

  public UserChoices(String type) {
    this(type, null);
  }
}
