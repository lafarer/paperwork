package be.lafargue.paperwork.core.detection;

import java.time.LocalDate;
import java.util.Map;

/**
 * Choices made in the review, kept with the document's analysis and never overwritten by a
 * recalculation (analyse-fonctionnelle.md 5.4). {@code typeId} and {@code ruleId} are ids, not
 * names, so renaming a type or a rule never loses a saved choice. {@code tagChoices} maps a
 * category id to either the id of a retained tag or free text typed for that category.
 * {@code manualRuleId} is a rule picked by hand (the review's rule search, for when no candidate
 * applies or none of them is right) - unlike {@code ruleId}, it always wins as long as the rule
 * still exists and is active, never dropped just because it stops matching the current type or
 * tags (Detector.resolveSelectedRule). {@code ruleExplicitlyCleared} is set by the candidates'
 * own "Aucune" - without it, that choice would be indistinguishable from "never chosen" and a
 * single remaining candidate would be silently reselected (Detector.resolveSelectedRule).
 */
public record UserChoices(
    String typeId, String ruleId, LocalDate date, Map<String, String> tagChoices, String manualRuleId, boolean ruleExplicitlyCleared) {

  public static final UserChoices NONE = new UserChoices(null, null, null, Map.of(), null, false);

  public UserChoices {
    tagChoices = Map.copyOf(tagChoices);
  }

  public UserChoices(String typeId) {
    this(typeId, null, null, Map.of(), null, false);
  }

  public UserChoices(String typeId, String ruleId) {
    this(typeId, ruleId, null, Map.of(), null, false);
  }

  public UserChoices(String typeId, String ruleId, LocalDate date) {
    this(typeId, ruleId, date, Map.of(), null, false);
  }

  public UserChoices(String typeId, String ruleId, LocalDate date, Map<String, String> tagChoices) {
    this(typeId, ruleId, date, tagChoices, null, false);
  }

  public UserChoices(String typeId, String ruleId, LocalDate date, Map<String, String> tagChoices, String manualRuleId) {
    this(typeId, ruleId, date, tagChoices, manualRuleId, false);
  }
}
