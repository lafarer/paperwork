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
 * {@code selectedType}/{@code selectedRuleId}/{@code selectedTagIds}/{@code ready} are
 * null/empty/false unless built with a {@link Proposition} (backlog.md tranche 9, 10 : filtres de
 * l'inbox).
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
    List<RuleCandidate> ruleCandidates,
    String fallbackPreview) {

  public InboxRow {
    selectedTagIds = List.copyOf(selectedTagIds);
    ruleCandidates = List.copyOf(ruleCandidates);
  }

  public boolean supported() {
    return format != null;
  }

  public boolean canReanalyze() {
    return extractionStatus == Analysis.Status.EXTRACTED || extractionStatus == Analysis.Status.ERROR;
  }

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
        proposition.ruleCandidates(),
        fallbackPreview);
  }

  private static String encode(String relativePath) {
    return Arrays.stream(relativePath.split("/"))
        .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8).replace("+", "%20"))
        .collect(Collectors.joining("/"));
  }
}
