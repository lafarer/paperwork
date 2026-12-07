package be.lafargue.paperwork.web;

/**
 * A definition id (a slug, e.g. "demande-de-paiement") used as part of a dynamically-named model
 * attribute, for a form that needs its own per-row or per-genre state (see InboxController's
 * putTagForm, TypeController's editFormAttrName). The attribute name ends up bare in a SpEL
 * variable reference in the template, via Thymeleaf's preprocessing (__${...}__); a hyphen there
 * parses as subtraction, not as part of an identifier, so it must not reach the attribute name.
 */
final class DefinitionIds {

  private DefinitionIds() {}

  static String asAttributeSuffix(String id) {
    return id.replace('-', '_');
  }
}
