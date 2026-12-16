package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.RuleCandidate;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.inbox.InboxEntry;
import be.lafargue.paperwork.storage.Analysis;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * View model for an {@link InboxEntry}: carries a URL-safe form of the path (each segment
 * percent-encoded, slashes kept literal) so templates never have to reason about encoding.
 * {@code selectedType}/{@code selectedRuleId}/{@code selectedTagIds}/{@code ready}/
 * {@code canValidate} are null/empty/false unless built with a {@link Proposition} (backlog.md
 * tranche 9, 10 : filtres de l'inbox).
 */
public record InboxRow(
    String relativePath,
    String sha256,
    String encodedPath,
    long size,
    DocumentFormat format,
    String unsupportedExtension,
    boolean duplicate,
    Analysis.Status extractionStatus,
    String extractionErrorMessage,
    String selectedType,
    String selectedRuleId,
    List<String> selectedTagIds,
    boolean ready,
    boolean canValidate,
    List<RuleCandidate> ruleCandidates,
    List<RuleCandidate> inactiveRuleCandidates,
    String fallbackPreview,
    List<String> missingCategoryNames,
    boolean dateMissing) {

  public InboxRow {
    selectedTagIds = List.copyOf(selectedTagIds);
    ruleCandidates = List.copyOf(ruleCandidates);
    inactiveRuleCandidates = List.copyOf(inactiveRuleCandidates);
    missingCategoryNames = List.copyOf(missingCategoryNames);
  }

  public boolean supported() {
    return format != null;
  }

  /** Names of the inactive rules that would otherwise match, shown as a warning when {@code ruleCandidates} is empty. */
  public List<String> inactiveRuleNames() {
    return inactiveRuleCandidates.stream().map(RuleCandidate::name).toList();
  }

  public boolean canReanalyze() {
    return extractionStatus == Analysis.Status.EXTRACTED || extractionStatus == Analysis.Status.ERROR;
  }

  /** Human-readable size (e.g. 470.1 ko instead of 470 167 o), decimal (1000-based) units. */
  public FormattedSize formattedSize() {
    return formattedSize(size);
  }

  static FormattedSize formattedSize(long bytes) {
    if (bytes < 1000) {
      return new FormattedSize(bytes, 0, "inbox_unit_bytes");
    }
    double kilo = bytes / 1000.0;
    if (kilo < 1000) {
      return new FormattedSize(kilo, 1, "inbox_unit_kilobytes");
    }
    double mega = kilo / 1000.0;
    if (mega < 1000) {
      return new FormattedSize(mega, 1, "inbox_unit_megabytes");
    }
    return new FormattedSize(mega / 1000.0, 1, "inbox_unit_gigabytes");
  }

  /** {@code unitMessageKey} names a messages.properties entry so templates resolve it per locale. */
  public record FormattedSize(double value, int decimals, String unitMessageKey) {}

  public static InboxRow of(InboxEntry entry, Optional<Analysis> analysis) {
    return of(entry, analysis, Proposition.NONE, Set.of(), null);
  }

  public static InboxRow of(
      InboxEntry entry, Optional<Analysis> analysis, Proposition proposition, Set<String> retainedTagIds, String fallbackPreview) {
    return new InboxRow(
        entry.relativePath(),
        entry.sha256(),
        encode(entry.relativePath()),
        entry.size(),
        entry.format(),
        entry.unsupportedExtension(),
        entry.duplicate(),
        analysis.map(Analysis::status).orElse(null),
        analysis.map(Analysis::errorMessage).orElse(null),
        proposition.selectedType(),
        proposition.selectedRuleId(),
        List.copyOf(retainedTagIds),
        proposition.ready(),
        proposition.canValidate(),
        proposition.ruleCandidates(),
        proposition.inactiveRuleCandidates(),
        fallbackPreview,
        proposition.missingRequestedCategoryNames(),
        proposition.selectedDate() == null);
  }

  private static String encode(String relativePath) {
    return Arrays.stream(relativePath.split("/"))
        .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20"))
        .collect(Collectors.joining("/"));
  }
}
