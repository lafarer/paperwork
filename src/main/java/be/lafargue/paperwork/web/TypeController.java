package be.lafargue.paperwork.web;

import java.io.IOException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Management page for types, independently of the review (analyse-fonctionnelle.md 6.3; backlog.md tranche 10). */
@Slf4j
@Controller
public class TypeController {

  private final DefinitionManagementService definitions;
  private final ReviewService reviewService;

  public TypeController(DefinitionManagementService definitions, ReviewService reviewService) {
    this.definitions = definitions;
    this.reviewService = reviewService;
  }

  @GetMapping("/types")
  public String list(Model model) {
    addRows(model);
    return "web/types/list";
  }

  @PostMapping("/types")
  public String create(@RequestParam String name, @RequestParam(required = false) String keywords, Model model) {
    try {
      definitions.createType(name, keywords);
    } catch (IOException e) {
      log.warn("Could not save the new type", e);
      model.addAttribute("createError", "Could not save the type, please try again.");
    }
    addRows(model);
    return "web/types/list";
  }

  @PostMapping("/types/{id}/update")
  public String update(
      @PathVariable String id, @RequestParam String name, @RequestParam(required = false) String keywords, Model model) {
    try {
      definitions.updateType(id, name, keywords);
    } catch (IOException e) {
      log.warn("Could not update the type {}", id, e);
      model.addAttribute("updateError", "Could not save the type, please try again.");
    }
    addRows(model);
    return "web/types/list";
  }

  @PostMapping("/types/{id}/active")
  public String setActive(@PathVariable String id, @RequestParam boolean active, Model model) {
    try {
      definitions.setTypeActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of type {}", id, e);
    }
    addRows(model);
    return "web/types/list";
  }

  @PostMapping("/types/{id}/delete")
  public String delete(@PathVariable String id, Model model) {
    try {
      definitions.deleteType(id);
    } catch (IOException e) {
      log.warn("Could not delete the type {}", id, e);
    }
    addRows(model);
    return "web/types/list";
  }

  private void addRows(Model model) {
    List<TypeAdminRow> rows =
        definitions.listTypes().stream()
            .map(row -> new TypeAdminRow(row, definitions.rulesCitingType(row.definition().id())))
            .toList();
    model.addAttribute("rows", rows);
    model.addAttribute("typeCountsInInbox", reviewService.typeCountsInInbox());
  }
}
