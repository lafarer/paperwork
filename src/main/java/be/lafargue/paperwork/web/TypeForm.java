package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;

/** The review's quick create/edit-type dialog, bound for server-side validation as the user types. */
public record TypeForm(@NotBlank(message = "{types_name_required}") String name, String keywords) {}
