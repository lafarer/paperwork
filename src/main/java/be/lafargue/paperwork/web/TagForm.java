package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;

/** The /tags create/edit screen's form, bound for server-side validation as the user types - see web/tags/fields.html's tagFormFields. */
public record TagForm(
    @NotBlank(message = "{tags_name_required}") String name,
    @NotBlank(message = "{tags_column_category_required}") String categoryId,
    @NotBlank(message = "{tags_column_search_values_required}") String searchValues) {}
