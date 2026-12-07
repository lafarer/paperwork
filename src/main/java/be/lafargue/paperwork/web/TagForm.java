package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;

/**
 * The review's quick create/edit-tag dialog, bound for server-side validation as the user types.
 * One genre's card may have both its own create and edit dialog open at a time, and several
 * genre cards render at once, each keyed by genre id - see InboxController's
 * createTagFormByGenreId/editTagFormByGenreId.
 */
public record TagForm(
    @NotBlank(message = "{tags_name_required}") String name,
    @NotBlank(message = "{tags_column_search_values_required}") String searchValues) {}
