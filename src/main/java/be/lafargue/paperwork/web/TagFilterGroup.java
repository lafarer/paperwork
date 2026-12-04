package be.lafargue.paperwork.web;

import java.util.List;

/** One genre's worth of entries in the "par tag" inbox filter combobox (backlog.md tranche 9). */
public record TagFilterGroup(String genreName, List<FilterOption> options) {}
