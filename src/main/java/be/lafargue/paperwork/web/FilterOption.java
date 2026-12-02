package be.lafargue.paperwork.web;

/** One entry of the "par règle"/"par type" inbox filter dropdown (backlog.md tranche 9). */
public record FilterOption(String value, String label, long count) {}
