package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;

/**
 * The review's quick create/edit-rule dialog's required fields, bound for server-side validation
 * as the user types. The rest (contains, fileName, preferredDateLabel, requestedGenreIds) stays
 * optional and unbound, read directly as request parameters.
 */
public record RuleForm(
    @NotBlank(message = "{inbox_rule_name_required}") String name,
    @NotBlank(message = "{inbox_rule_type_required}") String typeId,
    @NotBlank(message = "{inbox_rule_path_required}") String path) {}
