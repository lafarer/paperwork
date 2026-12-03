package be.lafargue.paperwork.core.dates;

import be.lafargue.paperwork.core.text.TextPosition;
import java.time.LocalDate;

/**
 * A date found in a document, with the label that identifies it (analyse-fonctionnelle.md §7), the
 * raw text matched (for the candidate badge, analyse-fonctionnelle.md §6.2) and its position, for
 * the highlighting in the review (architecture.md §4.2). {@code label} is empty when none could be
 * determined.
 */
public record DetectedDate(LocalDate date, String label, String matchedText, TextPosition position) {}
