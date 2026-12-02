package be.lafargue.paperwork.core.dates;

import java.time.LocalDate;

/**
 * A date found in a document, with the label that identifies it (analyse-fonctionnelle.md §7) and
 * its position (page, range of words on that page), kept for the highlighting of a later tranche
 * (architecture.md §4.2). {@code label} is empty when none could be determined.
 */
public record DetectedDate(LocalDate date, String label, int page, int wordStart, int wordEnd) {}
