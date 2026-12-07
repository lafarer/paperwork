package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Type;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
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
      @RequestParam String name,
      @RequestParam String typeId,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam String path,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedGenreIds,
      Model model) {
    try {
      definitions.createRule(name, typeId, contains, "any".equals(containsMode), path, fileName, preferredDateLabel, requestedGenreIds);
    } catch (IllegalArgumentException e) {
      model.addAttribute("createError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not save the new rule", e);
      model.addAttribute("createError", "Could not save the rule, please try again.");
    }
    addRows(model);
    return "web/rules/list";
  }

  @PostMapping("/rules/{id}/update")
  public String update(
      @PathVariable String id,
      @RequestParam String name,
      @RequestParam String typeId,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam String path,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedGenreIds,
      Model model) {
    try {
      definitions.updateRule(
          id, name, typeId, contains, "any".equals(containsMode), path, fileName, preferredDateLabel, requestedGenreIds);
    } catch (IllegalArgumentException e) {
      model.addAttribute("updateError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not update the rule {}", id, e);
      model.addAttribute("updateError", "Could not save the rule, please try again.");
    }
    addRows(model);
    return "web/rules/list";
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

  private void addRows(Model model) {
    model.addAttribute("rows", definitions.listRules());
    model.addAttribute("types", definitions.allTypes());
    model.addAttribute("genres", definitions.allGenres());
    model.addAttribute(
        "typeNameById", definitions.allTypes().stream().collect(Collectors.toMap(Type::id, Type::name)));
    model.addAttribute("ruleCountsInInbox", reviewService.ruleCountsInInbox());
  }
}
