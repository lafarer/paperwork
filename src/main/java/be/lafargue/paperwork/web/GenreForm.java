package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;

/** The /genres admin page's create/edit dialog, bound for server-side validation as the user types. */
public record GenreForm(
    @NotBlank(message = "{genres_name_required}") String name,
    @NotBlank(message = "{genres_color_required}") String color) {}
