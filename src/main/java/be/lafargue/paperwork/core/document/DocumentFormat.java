package be.lafargue.paperwork.core.document;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Formats archived as-is, without OCR or preview support beyond a raw render (analyse 9.4). */
public enum DocumentFormat {
  PDF("application/pdf", "pdf"),
  JPEG("image/jpeg", "jpg", "jpeg"),
  PNG("image/png", "png");

  private final String contentType;
  private final List<String> extensions;

  DocumentFormat(String contentType, String... extensions) {
    this.contentType = contentType;
    this.extensions = List.of(extensions);
  }

  public String contentType() {
    return contentType;
  }

  public static Optional<DocumentFormat> fromFileName(String fileName) {
    String extension = extensionOf(fileName);
    return Arrays.stream(values()).filter(format -> format.extensions.contains(extension)).findFirst();
  }

  public static String extensionOf(String fileName) {
    int dot = fileName.lastIndexOf('.');
    return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
  }
}
