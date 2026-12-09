package be.lafargue.paperwork.web;

import java.util.List;

/** One category's worth of entries in the "par tag" inbox filter combobox (backlog.md tranche 9). */
public record TagFilterGroup(String categoryName, List<FilterOption> options) {}
