package be.lafargue.paperwork.web;

/** One entry of the "par règle"/"par type"/"par tag" inbox filter controls (backlog.md tranche 9). */
public record FilterOption(String value, String label, long count) {}
