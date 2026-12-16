package be.lafargue.paperwork.core.naming;

import java.util.Set;

/**
 * The flat namespace of template variable names resolved without a live detection: {@code {type}}
 * and the date tokens in their French/English/Dutch spelling - kept in sync by hand with {@code
 * Detector.templateValues}, the canonical place that actually resolves them. Category tokens
 * aren't here - they depend on which categories a given rule requests.
 */
public final class TemplateVariables {

  public static final Set<String> BASE_TOKENS =
      Set.of(
          "type", "date", "datum", "annee", "year", "jaar", "annee-1", "year-1", "jaar-1", "annee+1", "year+1",
          "jaar+1", "mois", "month", "maand", "jour", "day", "dag");

  private TemplateVariables() {}
}
