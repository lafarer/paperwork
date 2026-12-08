package be.lafargue.paperwork.web;

/**
 * Where to send the user back to after a dedicated create/edit screen (save or cancel), passed
 * through as a query param on GET and a hidden field on POST. Only an internal path is accepted,
 * never an absolute or protocol-relative URL, to avoid turning this into an open redirect.
 */
final class ReturnUrl {

  private ReturnUrl() {}

  static String resolve(String candidate, String fallback) {
    if (candidate != null && candidate.startsWith("/") && !candidate.startsWith("//")) {
      return candidate;
    }
    return fallback;
  }
}
