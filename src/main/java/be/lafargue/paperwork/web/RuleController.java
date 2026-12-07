package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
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
  public String list(Model model) {
    addRows(model);
    return "web/rules/list";
  }

  @PostMapping("/rules")
  public String create(
      @Valid @ModelAttribute("createRuleForm") RuleForm createRuleForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedGenreIds,
      Model model) {
    if (bindingResult.hasErrors()) {
      model.addAttribute("createRuleDialogOpen", true);
    } else {
      try {
        definitions.createRule(
            createRuleForm.name(),
            createRuleForm.typeId(),
            contains,
            "any".equals(containsMode),
            createRuleForm.path(),
            fileName,
            preferredDateLabel,
            requestedGenreIds);
      } catch (IllegalArgumentException e) {
        model.addAttribute("createError", e.getMessage());
        model.addAttribute("createRuleDialogOpen", true);
      } catch (IOException e) {
        log.warn("Could not save the new rule", e);
        model.addAttribute("createError", "Could not save the rule, please try again.");
        model.addAttribute("createRuleDialogOpen", true);
      }
    }
    addRows(model);
    return "web/rules/list";
  }

  @PostMapping("/rules/validate")
  public String validateCreate(@Valid @ModelAttribute("createRuleForm") RuleForm createRuleForm, BindingResult bindingResult, Model model) {
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("genres", definitions.allGenres());
    return "web/rules/list :: createRuleFormFields";
  }

  /** Cancel's reset for the create dialog, fetched when it closes: see TypeController's freshCreate for why. */
  @GetMapping("/rules/new")
  public String freshCreate(Model model) {
    model.addAttribute("createRuleForm", new RuleForm("", "", ""));
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("genres", definitions.allGenres());
    return "web/rules/list :: createRuleFormFields";
  }

  @PostMapping("/rules/{id}/update")
  public String update(
      @PathVariable String id,
      @Valid @ModelAttribute("editRuleForm") RuleForm editRuleForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedGenreIds,
      Model model) {
    if (bindingResult.hasErrors()) {
      putForm(model, editFormAttrName(id), editRuleForm, bindingResult);
      model.addAttribute(editDialogOpenAttrName(id), true);
    } else {
      try {
        definitions.updateRule(
            id,
            editRuleForm.name(),
            editRuleForm.typeId(),
            contains,
            "any".equals(containsMode),
            editRuleForm.path(),
            fileName,
            preferredDateLabel,
            requestedGenreIds);
      } catch (IllegalArgumentException e) {
        model.addAttribute("updateError", e.getMessage());
        putForm(model, editFormAttrName(id), editRuleForm, null);
        model.addAttribute(editDialogOpenAttrName(id), true);
      } catch (IOException e) {
        log.warn("Could not update the rule {}", id, e);
        model.addAttribute("updateError", "Could not save the rule, please try again.");
        putForm(model, editFormAttrName(id), editRuleForm, null);
        model.addAttribute(editDialogOpenAttrName(id), true);
      }
    }
    addRows(model);
    return "web/rules/list";
  }

  @PostMapping("/rules/{id}/validate")
  public String validateUpdate(
      @PathVariable String id, @Valid @ModelAttribute("editRuleForm") RuleForm editRuleForm, BindingResult bindingResult, Model model) {
    putForm(model, editFormAttrName(id), editRuleForm, bindingResult);
    addEditFormUrls(model, id);
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("genres", definitions.allGenres());
    return "web/rules/list :: editRuleFormFields";
  }

  /** Cancel's reset for a row's edit dialog, fetched when it closes: back to the rule's current (persisted) values. */
  @GetMapping("/rules/{id}/new")
  public String freshUpdate(@PathVariable String id, Model model) {
    Rule current = ruleOf(id);
    model.addAttribute(editFormAttrName(id), new RuleForm(current.name(), current.typeId(), current.path()));
    model.addAttribute("editFormSelectedRule", current);
    addEditFormUrls(model, id);
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("genres", definitions.allGenres());
    return "web/rules/list :: editRuleFormFields";
  }

  @PostMapping("/rules/{id}/active")
  public String setActive(@PathVariable String id, @RequestParam boolean active, Model model) {
    try {
      definitions.setRuleActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of rule {}", id, e);
    }
    addRows(model);
    return "web/rules/list";
  }

  @PostMapping("/rules/{id}/delete")
  public String delete(@PathVariable String id, Model model) {
    try {
      definitions.deleteRule(id);
    } catch (IOException e) {
      log.warn("Could not delete the rule {}", id, e);
    }
    addRows(model);
    return "web/rules/list";
  }

  private Rule ruleOf(String id) {
    return definitions.listRules().stream().map(DefinitionRow::definition).filter(rule -> rule.id().equals(id)).findFirst().orElseThrow();
  }

  private void addEditFormUrls(Model model, String id) {
    model.addAttribute("editFormAttrName", editFormAttrName(id));
    model.addAttribute("editFormElementId", "edit-rule-form-" + id);
    model.addAttribute("editFormIdPrefix", "edit-rule-" + id);
    model.addAttribute("editFormActionUrl", "/rules/" + id + "/update");
    model.addAttribute("editFormValidateUrl", "/rules/" + id + "/validate");
  }

  /** A per-row model attribute name - see TypeController's editFormAttrName/DefinitionIds for why it must be sanitized. */
  private static String editFormAttrName(String id) {
    return "editRuleForm_" + DefinitionIds.asAttributeSuffix(id);
  }

  private static String editDialogOpenAttrName(String id) {
    return "editRuleDialogOpen_" + DefinitionIds.asAttributeSuffix(id);
  }

  /** See TypeController's putForm: registers form and its BindingResult under the same dynamic attribute name. */
  private void putForm(Model model, String attrName, RuleForm form, BindingResult bindingResult) {
    model.addAttribute(attrName, form);
    if (bindingResult != null) {
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + attrName, bindingResult);
    }
  }

  private void addRows(Model model) {
    List<DefinitionRow<Rule>> rows = definitions.listRules();
    model.addAttribute("rows", rows);
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("genres", definitions.allGenres());
    model.addAttribute("typeNameById", definitions.allTypes().stream().collect(Collectors.toMap(Type::id, Type::name)));
    model.addAttribute("ruleCountsInInbox", reviewService.ruleCountsInInbox());
    if (!model.containsAttribute("createRuleForm")) {
      model.addAttribute("createRuleForm", new RuleForm("", "", ""));
    }
    if (!model.containsAttribute("createRuleDialogOpen")) {
      model.addAttribute("createRuleDialogOpen", false);
    }
    for (DefinitionRow<Rule> row : rows) {
      String id = row.definition().id();
      if (!model.containsAttribute(editFormAttrName(id))) {
        model.addAttribute(editFormAttrName(id), new RuleForm(row.definition().name(), row.definition().typeId(), row.definition().path()));
      }
      if (!model.containsAttribute(editDialogOpenAttrName(id))) {
        model.addAttribute(editDialogOpenAttrName(id), false);
      }
    }
  }
}
