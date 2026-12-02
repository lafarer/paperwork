package be.lafargue.paperwork.core.detection;

/**
 * A rule valid for this document, with a preview of what it would give (analyse-fonctionnelle.md
 * 5.3, 6.2). {@code pathPreview}/{@code fileNamePreview} have {@code {type}} resolved but leave
 * other tokens (like {@code {date}}) as-is until the date is known, at validation.
 */
public record RuleCandidate(String id, String name, String pathPreview, String fileNamePreview) {}
