package be.lafargue.paperwork.web;

import be.lafargue.paperwork.inbox.DocumentFormat;
import be.lafargue.paperwork.inbox.InboxEntry;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * View model for an {@link InboxEntry}: carries a URL-safe form of the path (each segment
 * percent-encoded, slashes kept literal) so templates never have to reason about encoding.
 */
public record InboxRow(
    String relativePath,
    String encodedPath,
    long size,
    DocumentFormat format,
    String unsupportedExtension,
    boolean duplicate) {

  public boolean supported() {
    return format != null;
  }

  public static InboxRow of(InboxEntry entry) {
    return new InboxRow(
        entry.relativePath(),
        encode(entry.relativePath()),
        entry.size(),
        entry.format(),
        entry.unsupportedExtension(),
        entry.duplicate());
  }

  private static String encode(String relativePath) {
    return Arrays.stream(relativePath.split("/"))
        .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20"))
        .collect(Collectors.joining("/"));
  }
}
