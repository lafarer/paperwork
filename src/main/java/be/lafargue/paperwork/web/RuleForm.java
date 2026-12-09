package be.lafargue.paperwork.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * The /rules create/edit screen's required fields, bound for server-side validation as the user
 * types. The rest (contains, fileName, preferredDateLabel, requestedCategoryIds) stays optional and
 * unbound, read directly as request parameters.
 */
public record RuleForm(
    @NotBlank(message = "{inbox_rule_name_required}") String name,
    @NotEmpty(message = "{inbox_rule_type_required}") List<String> typeIds,
    @NotBlank(message = "{inbox_rule_path_required}") String path) {}
