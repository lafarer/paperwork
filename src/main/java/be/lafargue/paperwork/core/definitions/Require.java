package be.lafargue.paperwork.core.definitions;

/** A field is non-blank, or a clear error — so a bad hand-edited definitions file fails loudly. */
final class Require {

  private Require() {}

  static String nonBlank(String value, String fieldName) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(fieldName + " is required");
    }
    return value;
  }
}
