package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;

/** The /categories create/edit screen's form, bound for server-side validation as the user types. */
public record CategoryForm(
    @NotBlank(message = "{categories_name_required}") String name,
    @NotBlank(message = "{categories_color_required}") String color) {}
