package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.naming.PathTemplate;
import be.lafargue.paperwork.core.naming.Slugifier;
import be.lafargue.paperwork.core.naming.TemplateVariables;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Management page for rules, independently of the review (analyse-fonctionnelle.md 6.3; backlog.md tranche 10). */
@Slf4j
@Controller
public class RuleController {

  private final DefinitionManagementService definitions;
  private final ReviewService reviewService;

  public RuleController(DefinitionManagementService definitions, ReviewService reviewService) {
    this.definitions = definitions;
    this.reviewService = reviewService;
  }

  @GetMapping("/rules")
  public String list(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, inInbox, view);
    return "web/rules/list";
  }

  /** Filter refresh, fetched by htmx so changing a filter swaps the list in place instead of reloading the page. */
  @GetMapping("/rules/list")
  public String refresh(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, inInbox, view);
    return "web/rules/list :: list";
  }

  @GetMapping("/rules/new")
  public String createForm(
      @RequestParam(required = false) String returnUrl, @RequestParam(required = false) String forSha256, Model model) {
    model.addAttribute("ruleForm", new RuleForm("", List.of(), ""));
    addContainsFields(model, "", "", false, "", "", null);
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/rules"), forSha256);
    return "web/rules/form";
  }

  @GetMapping("/rules/{id}/edit")
  public String editForm(
      @PathVariable String id,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    Rule current = ruleOf(id);
    model.addAttribute("ruleForm", new RuleForm(current.name(), current.typeIds(), current.path()));
    addContainsFields(
        model,
        current.path(),
        current.contains() != null ? String.join(", ", current.contains().flattenedTexts()) : "",
        current.contains() != null && current.contains().isAnyOfSingleTexts(),
        current.fileName(),
        current.preferredDateLabel(),
        current.requestedCategories());
    addFormContext(model, id, current.name(), ReturnUrl.resolve(returnUrl, "/rules"), forSha256);
    return "web/rules/form";
  }

  @PostMapping("/rules")
  public String create(
      @Valid @ModelAttribute("ruleForm") RuleForm ruleForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedCategoryIds,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/rules");
    if (bindingResult.hasErrors()) {
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/rules/form";
    }
    List<String> unknownTokens = unknownTemplateTokens(ruleForm.path(), fileName, requestedCategoryIds);
    if (!unknownTokens.isEmpty()) {
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      addUnknownTokenErrors(model, ruleForm.path(), fileName, unknownTokens);
      return "web/rules/form";
    }
    try {
      String createdId =
          definitions.createRule(
              ruleForm.name(), ruleForm.typeIds(), contains, "any".equals(containsMode), ruleForm.path(), fileName, preferredDateLabel, requestedCategoryIds);
      if (forSha256 != null) {
        reviewService.chooseRule(forSha256, createdId);
      }
    } catch (IllegalArgumentException e) {
      model.addAttribute("formError", e.getMessage());
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/rules/form";
    } catch (IOException e) {
      log.warn("Could not save the new rule", e);
      model.addAttribute("formError", "Could not save the rule, please try again.");
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/rules/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/rules/validate")
  public String validateCreate(
      @Valid @ModelAttribute("ruleForm") RuleForm ruleForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    addContainsFields(model, ruleForm.path(), "", false, "", "", null);
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/rules"), forSha256);
    return "web/rules/form :: ruleFormFragment";
  }

  @PostMapping("/rules/{id}/update")
  public String update(
      @PathVariable String id,
      @Valid @ModelAttribute("ruleForm") RuleForm ruleForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedCategoryIds,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/rules");
    if (bindingResult.hasErrors()) {
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, id, ruleOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/rules/form";
    }
    List<String> unknownTokens = unknownTemplateTokens(ruleForm.path(), fileName, requestedCategoryIds);
    if (!unknownTokens.isEmpty()) {
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, id, ruleOf(id).name(), resolvedReturnUrl, forSha256);
      addUnknownTokenErrors(model, ruleForm.path(), fileName, unknownTokens);
      return "web/rules/form";
    }
    try {
      definitions.updateRule(
          id, ruleForm.name(), ruleForm.typeIds(), contains, "any".equals(containsMode), ruleForm.path(), fileName, preferredDateLabel, requestedCategoryIds);
      if (forSha256 != null) {
        reviewService.chooseRule(forSha256, id);
      }
    } catch (IllegalArgumentException e) {
      model.addAttribute("formError", e.getMessage());
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, id, ruleOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/rules/form";
    } catch (IOException e) {
      log.warn("Could not update the rule {}", id, e);
      model.addAttribute("formError", "Could not save the rule, please try again.");
      addContainsFields(model, ruleForm.path(), contains, "any".equals(containsMode), fileName, preferredDateLabel, requestedCategoryIds);
      addFormContext(model, id, ruleOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/rules/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/rules/{id}/validate")
  public String validateUpdate(
      @PathVariable String id,
      @Valid @ModelAttribute("ruleForm") RuleForm ruleForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    addContainsFields(model, ruleForm.path(), "", false, "", "", null);
    addFormContext(model, id, ruleOf(id).name(), ReturnUrl.resolve(returnUrl, "/rules"), forSha256);
    return "web/rules/form :: ruleFormFragment";
  }

  /** Live preview of the {@code {category}} tokens for the path/filename description (hx-get from the requested-categories combobox). */
  @GetMapping("/rules/category-tokens")
  public String categoryTokensFragment(@RequestParam(required = false) List<String> requestedCategoryIds, Model model) {
    model.addAttribute("categoryTokens", categoryTokens(requestedCategoryIds));
    return "web/rules/fields :: categoryTokensFragment";
  }

  /** Live preview of the slugified path/filename (hx-get from the path/fileName inputs, mirrors categoryTokensFragment above). */
  @GetMapping("/rules/path-filename-preview")
  public String pathFilenamePreviewFragment(
      @RequestParam(required = false) String path, @RequestParam(required = false) String fileName, Model model) {
    model.addAttribute("pathFilenamePreview", pathFilenamePreview(path, fileName));
    return "web/rules/fields :: pathFilenamePreviewFragment";
  }

  @PostMapping("/rules/{id}/active")
  public String setActive(
      @PathVariable String id,
      @RequestParam boolean active,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.setRuleActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of rule {}", id, e);
    }
    addRows(model, status, neverUsed, inInbox, view);
    return "web/rules/list";
  }

  @PostMapping("/rules/{id}/delete")
  public String delete(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.deleteRule(id);
    } catch (IOException e) {
      log.warn("Could not delete the rule {}", id, e);
    }
    addRows(model, status, neverUsed, inInbox, view);
    return "web/rules/list";
  }

  private Rule ruleOf(String id) {
    return definitions.listRules().stream().map(DefinitionRow::definition).filter(rule -> rule.id().equals(id)).findFirst().orElseThrow();
  }

  /** Common model attributes for the dedicated create/edit screen and its live-validation fragment. */
  private void addFormContext(Model model, String ruleId, String ruleName, String returnUrl, String forSha256) {
    model.addAttribute("ruleId", ruleId);
    model.addAttribute("ruleName", ruleName);
    model.addAttribute("returnUrl", returnUrl);
    model.addAttribute("forSha256", forSha256);
    model.addAttribute("formAction", ruleId == null ? "/rules" : "/rules/" + ruleId + "/update");
    model.addAttribute("validateUrl", ruleId == null ? "/rules/validate" : "/rules/" + ruleId + "/validate");
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("categories", definitions.allCategories());
  }

  /** The rule fields not covered by RuleForm (name/typeIds/path), rendered by web/rules/fields.html's ruleFormFields. */
  private void addContainsFields(
      Model model,
      String path,
      String containsText,
      boolean containsMatchAny,
      String fileName,
      String preferredDateLabel,
      List<String> requestedCategoryIds) {
    model.addAttribute("containsText", containsText);
    model.addAttribute("containsMatchAny", containsMatchAny);
    model.addAttribute("fileName", fileName);
    model.addAttribute("preferredDateLabel", preferredDateLabel);
    model.addAttribute("requestedCategoryIds", requestedCategoryIds);
    model.addAttribute("categoryTokens", categoryTokens(requestedCategoryIds));
    model.addAttribute("unknownTokens", List.of());
    model.addAttribute("pathTokenError", false);
    model.addAttribute("fileNameTokenError", false);
    model.addAttribute("pathFilenamePreview", pathFilenamePreview(path, fileName));
  }

  /**
   * What a rule's path/filename becomes once slugified, with no document's tag values known yet
   * - every {@code {token}} is left bracketed, only the rule's own fixed text is normalized
   * (analyse-fonctionnelle.md 4.1), shown next to the raw template on the rule's own screens.
   */
  private static String pathFilenamePreview(String path, String fileName) {
    String pathPart = path == null || path.isBlank() ? "" : PathTemplate.resolve(path, Map.of());
    String fileNamePart =
        fileName == null || fileName.isBlank() ? "{date}_{type}" : PathTemplate.resolveFileName(fileName, Map.of());
    return pathPart.isBlank() ? fileNamePart : pathPart + "/" + fileNamePart;
  }

  /** Overrides the defaults set by {@link #addContainsFields} once an unknown-token error was found at save time. */
  private void addUnknownTokenErrors(Model model, String path, String fileName, List<String> unknownTokens) {
    model.addAttribute("unknownTokens", unknownTokens.stream().map(token -> "{" + token + "}").toList());
    model.addAttribute("pathTokenError", containsAnyToken(path, unknownTokens));
    model.addAttribute("fileNameTokenError", fileName != null && containsAnyToken(fileName, unknownTokens));
  }

  /** {@code {slug}} for each requested category, in the order chosen, for the path/filename description. */
  private List<String> categoryTokens(List<String> requestedCategoryIds) {
    return categorySlugs(requestedCategoryIds).stream().map(slug -> "{" + slug + "}").toList();
  }

  /** Bare (unbraced) slug for each requested category - the same names {@code Detector.templateValues} resolves them to. */
  private List<String> categorySlugs(List<String> requestedCategoryIds) {
    if (requestedCategoryIds == null || requestedCategoryIds.isEmpty()) {
      return List.of();
    }
    Map<String, String> nameById =
        definitions.allCategories().stream().collect(Collectors.toMap(Category::id, Category::name));
    return requestedCategoryIds.stream().map(nameById::get).filter(Objects::nonNull).map(Slugifier::slugify).toList();
  }

  /** Tokens in {@code path}/{@code fileName} that are neither a base token ({@link TemplateVariables}) nor a requested category's slug. */
  private List<String> unknownTemplateTokens(String path, String fileName, List<String> requestedCategoryIds) {
    List<String> knownCategorySlugs = categorySlugs(requestedCategoryIds);
    List<String> unknown = new ArrayList<>();
    collectUnknownTokens(unknown, path, knownCategorySlugs);
    if (fileName != null) {
      collectUnknownTokens(unknown, fileName, knownCategorySlugs);
    }
    return unknown;
  }

  private static void collectUnknownTokens(List<String> unknown, String template, List<String> knownCategorySlugs) {
    for (String token : PathTemplate.tokensIn(template)) {
      if (!TemplateVariables.BASE_TOKENS.contains(token) && !knownCategorySlugs.contains(token) && !unknown.contains(token)) {
        unknown.add(token);
      }
    }
  }

  private static boolean containsAnyToken(String template, List<String> tokens) {
    if (template == null) {
      return false;
    }
    return PathTemplate.tokensIn(template).stream().anyMatch(tokens::contains);
  }

  private void addRows(Model model, String status, boolean neverUsed, boolean inInbox, String view) {
    Map<String, Long> ruleCountsInInbox = reviewService.ruleCountsInInbox();
    List<DefinitionRow<Rule>> rows =
        definitions.listRules().stream()
            .filter(item -> matchesStatus(item, status))
            .filter(item -> !neverUsed || item.neverUsed())
            .filter(item -> !inInbox || ruleCountsInInbox.getOrDefault(item.definition().id(), 0L) > 0)
            .toList();
    model.addAttribute("rows", rows);
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("categories", definitions.allCategories());
    model.addAttribute("typeNameById", definitions.allTypes().stream().collect(Collectors.toMap(Type::id, Type::name)));
    model.addAttribute("ruleCountsInInbox", ruleCountsInInbox);
    model.addAttribute(
        "pathFilenamePreviewById",
        rows.stream()
            .collect(
                Collectors.toMap(
                    item -> item.definition().id(),
                    item -> pathFilenamePreview(item.definition().path(), item.definition().fileName()))));
    model.addAttribute("status", status);
    model.addAttribute("neverUsed", neverUsed);
    model.addAttribute("inInbox", inInbox);
    model.addAttribute("view", "cards".equals(view) ? "cards" : "table");
  }

  private static boolean matchesStatus(DefinitionRow<Rule> item, String status) {
    return switch (status) {
      case "active" -> item.definition().active();
      case "inactive" -> !item.definition().active();
      default -> true;
    };
  }
}
