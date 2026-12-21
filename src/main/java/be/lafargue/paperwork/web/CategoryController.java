package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Category;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Management page for categories, independently of the review (analyse-fonctionnelle.md 6.3; backlog.md tranche 10). */
@Slf4j
@Controller
public class CategoryController {

  private final DefinitionManagementService definitions;

  public CategoryController(DefinitionManagementService definitions) {
    this.definitions = definitions;
  }

  @GetMapping("/categories")
  public String list(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, view);
    return "web/categories/list";
  }

  /** Filter refresh, fetched by htmx so changing a filter swaps the list in place instead of reloading the page. */
  @GetMapping("/categories/list")
  public String refresh(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, view);
    return "web/categories/list :: list";
  }

  @GetMapping("/categories/new")
  public String createForm(@RequestParam(required = false) String returnUrl, Model model) {
    model.addAttribute("categoryForm", new CategoryForm("", "#3b82f6"));
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/categories"));
    return "web/categories/form";
  }

  @GetMapping("/categories/{id}/edit")
  public String editForm(@PathVariable String id, @RequestParam(required = false) String returnUrl, Model model) {
    Category current = categoryOf(id);
    model.addAttribute("categoryForm", new CategoryForm(current.name(), current.color()));
    addFormContext(model, id, current.name(), ReturnUrl.resolve(returnUrl, "/categories"));
    return "web/categories/form";
  }

  @PostMapping("/categories")
  public String create(
      @Valid @ModelAttribute("categoryForm") CategoryForm categoryForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/categories");
    if (bindingResult.hasErrors()) {
      addFormContext(model, null, null, resolvedReturnUrl);
      return "web/categories/form";
    }
    try {
      definitions.createCategory(categoryForm.name(), categoryForm.color());
    } catch (IOException e) {
      log.warn("Could not save the new category", e);
      model.addAttribute("formError", "Could not save the category, please try again.");
      addFormContext(model, null, null, resolvedReturnUrl);
      return "web/categories/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/categories/validate")
  public String validateCreate(
      @Valid @ModelAttribute("categoryForm") CategoryForm categoryForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/categories"));
    return "web/categories/form :: categoryFormFragment";
  }

  @PostMapping("/categories/{id}/update")
  public String update(
      @PathVariable String id,
      @Valid @ModelAttribute("categoryForm") CategoryForm categoryForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/categories");
    if (bindingResult.hasErrors()) {
      addFormContext(model, id, categoryOf(id).name(), resolvedReturnUrl);
      return "web/categories/form";
    }
    try {
      definitions.updateCategory(id, categoryForm.name(), categoryForm.color());
    } catch (IOException e) {
      log.warn("Could not update the category {}", id, e);
      model.addAttribute("formError", "Could not save the category, please try again.");
      addFormContext(model, id, categoryOf(id).name(), resolvedReturnUrl);
      return "web/categories/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/categories/{id}/validate")
  public String validateUpdate(
      @PathVariable String id,
      @Valid @ModelAttribute("categoryForm") CategoryForm categoryForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    addFormContext(model, id, categoryOf(id).name(), ReturnUrl.resolve(returnUrl, "/categories"));
    return "web/categories/form :: categoryFormFragment";
  }

  @PostMapping("/categories/{id}/active")
  public String setActive(
      @PathVariable String id,
      @RequestParam boolean active,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.setCategoryActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of category {}", id, e);
    }
    addRows(model, status, neverUsed, view);
    return "web/categories/list";
  }

  @PostMapping("/categories/{id}/delete")
  public String delete(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.deleteCategory(id);
    } catch (IOException e) {
      log.warn("Could not delete the category {}", id, e);
    }
    addRows(model, status, neverUsed, view);
    return "web/categories/list";
  }

  @PostMapping("/categories/{id}/reset-usage")
  public String resetUsage(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "table") String view,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    definitions.resetCategoryUsage(id);
    if (returnUrl != null) {
      return "redirect:" + returnUrl;
    }
    addRows(model, status, neverUsed, view);
    return "web/categories/list";
  }

  @PostMapping("/categories/reset-usage")
  public String resetAllUsage(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    definitions.resetAllCategoryUsage();
    addRows(model, status, neverUsed, view);
    return "web/categories/list";
  }

  private Category categoryOf(String id) {
    return definitions.listCategories().stream()
        .map(DefinitionRow::definition)
        .filter(category -> category.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  /** Common model attributes for the dedicated create/edit screen and its live-validation fragment. */
  private void addFormContext(Model model, String categoryId, String categoryName, String returnUrl) {
    model.addAttribute("categoryId", categoryId);
    model.addAttribute("categoryName", categoryName);
    model.addAttribute("returnUrl", returnUrl);
    model.addAttribute("formAction", categoryId == null ? "/categories" : "/categories/" + categoryId + "/update");
    model.addAttribute("validateUrl", categoryId == null ? "/categories/validate" : "/categories/" + categoryId + "/validate");
    model.addAttribute("citingRules", categoryId == null ? List.of() : definitions.rulesCitingCategoryDetails(categoryId));
  }

  private void addRows(Model model, String status, boolean neverUsed, String view) {
    List<CategoryAdminRow> rows =
        definitions.listCategories().stream()
            .map(
                row ->
                    new CategoryAdminRow(
                        row,
                        definitions.tagNamesOfCategory(row.definition().id()),
                        definitions.rulesCitingCategory(row.definition().id())))
            .filter(item -> matchesStatus(item, status))
            .filter(item -> !neverUsed || item.row().neverUsed())
            .toList();
    model.addAttribute("rows", rows);
    model.addAttribute("status", status);
    model.addAttribute("neverUsed", neverUsed);
    model.addAttribute("view", "cards".equals(view) ? "cards" : "table");
  }

  private static boolean matchesStatus(CategoryAdminRow item, String status) {
    return switch (status) {
      case "active" -> item.row().definition().active();
      case "inactive" -> !item.row().definition().active();
      default -> true;
    };
  }
}
