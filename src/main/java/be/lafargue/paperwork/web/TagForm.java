package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;

/**
 * The review's quick create/edit-tag dialog, and the /tags admin page's, bound for server-side
 * validation as the user types. genreId is fixed (a hidden input, not rendered as a th:field
 * select) in the review, where the genre is implied by which card opened the dialog, and a real
 * bound sl:select in the admin page, where the user picks it - see web/tags/fields.html's
 * tagFormFields. One genre's card may have both its own create and edit dialog open at a time in
 * the review, and several genre cards render at once, each keyed by genre id, same as the admin
 * page's rows are keyed by tag id - see InboxController's putTagForm/TypeController's putForm.
 */
public record TagForm(
    @NotBlank(message = "{tags_name_required}") String name,
    @NotBlank(message = "{tags_column_genre_required}") String genreId,
    @NotBlank(message = "{tags_column_search_values_required}") String searchValues) {}
