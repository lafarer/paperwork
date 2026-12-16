package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.Map;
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

/** Management page for tags, independently of the review (analyse-fonctionnelle.md 6.3; backlog.md tranche 10). */
@Slf4j
@Controller
public class TagController {

  private final DefinitionManagementService definitions;
  private final ReviewService reviewService;

  public TagController(DefinitionManagementService definitions, ReviewService reviewService) {
    this.definitions = definitions;
    this.reviewService = reviewService;
  }

  @GetMapping("/tags")
  public String list(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(required = false) List<String> categoryIds,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, inInbox, categoryIds, view);
    return "web/tags/list";
  }

  /** Filter refresh, fetched by htmx so changing a filter swaps the list in place instead of reloading the page. */
  @GetMapping("/tags/list")
  public String refresh(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(required = false) List<String> categoryIds,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, inInbox, categoryIds, view);
    return "web/tags/list :: list";
  }

  @GetMapping("/tags/new")
  public String createForm(
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      @RequestParam(required = false) String categoryId,
      Model model) {
    String resolvedCategoryId = categoryId == null ? "" : categoryId;
    model.addAttribute("tagForm", new TagForm("", resolvedCategoryId, ""));
    model.addAttribute("searchValuesMatchAny", false);
    addCategories(model, resolvedCategoryId);
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/tags"), forSha256);
    return "web/tags/form";
  }

  @GetMapping("/tags/{id}/edit")
  public String editForm(
      @PathVariable String id,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    Tag current = tagOf(id);
    model.addAttribute("tagForm", new TagForm(current.name(), current.categoryId(), String.join(", ", current.searchValues().flattenedTexts())));
    model.addAttribute("searchValuesMatchAny", current.searchValues().isAnyOfSingleTexts());
    addCategories(model, current.categoryId());
    addFormContext(model, id, current.name(), ReturnUrl.resolve(returnUrl, "/tags"), forSha256);
    return "web/tags/form";
  }

  @PostMapping("/tags")
  public String create(
      @Valid @ModelAttribute("tagForm") TagForm tagForm,
      BindingResult bindingResult,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/tags");
    boolean searchValuesMatchAny = "any".equals(searchValuesMode);
    if (bindingResult.hasErrors()) {
      model.addAttribute("searchValuesMatchAny", searchValuesMatchAny);
      addCategories(model, tagForm.categoryId());
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/tags/form";
    }
    try {
      definitions.createTag(tagForm.name(), tagForm.categoryId(), tagForm.searchValues(), searchValuesMatchAny);
      if (forSha256 != null) {
        reviewService.chooseTag(forSha256, tagForm.categoryId(), tagForm.name());
      }
    } catch (IllegalArgumentException e) {
      model.addAttribute("formError", e.getMessage());
      model.addAttribute("searchValuesMatchAny", searchValuesMatchAny);
      addCategories(model, tagForm.categoryId());
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/tags/form";
    } catch (IOException e) {
      log.warn("Could not save the new tag", e);
      model.addAttribute("formError", "Could not save the tag, please try again.");
      model.addAttribute("searchValuesMatchAny", searchValuesMatchAny);
      addCategories(model, tagForm.categoryId());
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/tags/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/tags/validate")
  public String validateCreate(
      @Valid @ModelAttribute("tagForm") TagForm tagForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    model.addAttribute("searchValuesMatchAny", false);
    addCategories(model, tagForm.categoryId());
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/tags"), forSha256);
    return "web/tags/form :: tagFormFragment";
  }

  @PostMapping("/tags/{id}/update")
  public String update(
      @PathVariable String id,
      @Valid @ModelAttribute("tagForm") TagForm tagForm,
      BindingResult bindingResult,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/tags");
    boolean searchValuesMatchAny = "any".equals(searchValuesMode);
    if (bindingResult.hasErrors()) {
      model.addAttribute("searchValuesMatchAny", searchValuesMatchAny);
      addCategories(model, tagForm.categoryId());
      addFormContext(model, id, tagOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/tags/form";
    }
    try {
      definitions.updateTag(id, tagForm.name(), tagForm.categoryId(), tagForm.searchValues(), searchValuesMatchAny);
      if (forSha256 != null) {
        reviewService.chooseTag(forSha256, tagForm.categoryId(), tagForm.name());
      }
    } catch (IllegalArgumentException e) {
      model.addAttribute("formError", e.getMessage());
      model.addAttribute("searchValuesMatchAny", searchValuesMatchAny);
      addCategories(model, tagForm.categoryId());
      addFormContext(model, id, tagOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/tags/form";
    } catch (IOException e) {
      log.warn("Could not update the tag {}", id, e);
      model.addAttribute("formError", "Could not save the tag, please try again.");
      model.addAttribute("searchValuesMatchAny", searchValuesMatchAny);
      addCategories(model, tagForm.categoryId());
      addFormContext(model, id, tagOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/tags/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/tags/{id}/validate")
  public String validateUpdate(
      @PathVariable String id,
      @Valid @ModelAttribute("tagForm") TagForm tagForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    model.addAttribute("searchValuesMatchAny", false);
    addCategories(model, tagForm.categoryId());
    addFormContext(model, id, tagOf(id).name(), ReturnUrl.resolve(returnUrl, "/tags"), forSha256);
    return "web/tags/form :: tagFormFragment";
  }

  @PostMapping("/tags/{id}/active")
  public String setActive(
      @PathVariable String id,
      @RequestParam boolean active,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(required = false) List<String> categoryIds,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.setTagActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of tag {}", id, e);
    }
    addRows(model, status, neverUsed, inInbox, categoryIds, view);
    return "web/tags/list";
  }

  @PostMapping("/tags/{id}/delete")
  public String delete(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(required = false) List<String> categoryIds,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.deleteTag(id);
    } catch (IOException e) {
      log.warn("Could not delete the tag {}", id, e);
    }
    addRows(model, status, neverUsed, inInbox, categoryIds, view);
    return "web/tags/list";
  }

  @PostMapping("/tags/{id}/reset-usage")
  public String resetUsage(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(required = false) List<String> categoryIds,
      @RequestParam(defaultValue = "table") String view,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    definitions.resetTagUsage(id);
    if (returnUrl != null) {
      return "redirect:" + returnUrl;
    }
    addRows(model, status, neverUsed, inInbox, categoryIds, view);
    return "web/tags/list";
  }

  @PostMapping("/tags/reset-usage")
  public String resetAllUsage(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(required = false) List<String> categoryIds,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    definitions.resetAllTagUsage();
    addRows(model, status, neverUsed, inInbox, categoryIds, view);
    return "web/tags/list";
  }

  private Tag tagOf(String id) {
    return definitions.listTags().stream().map(DefinitionRow::definition).filter(tag -> tag.id().equals(id)).findFirst().orElseThrow();
  }

  /** The category list for the form's select, plus the currently chosen one's rule variable (analyse-fonctionnelle.md 4.3). */
  private void addCategories(Model model, String categoryId) {
    List<Category> categories = definitions.allCategories();
    model.addAttribute("categories", categories);
    Category selected =
        categories.stream()
            .filter(category -> category.id().equals(categoryId))
            .findFirst()
            .orElse(categories.isEmpty() ? null : categories.get(0));
    model.addAttribute("selectedCategoryVariable", selected == null ? null : selected.variable());
  }

  /** Common model attributes for the dedicated create/edit screen and its live-validation fragment. */
  private void addFormContext(Model model, String tagId, String tagName, String returnUrl, String forSha256) {
    model.addAttribute("tagId", tagId);
    model.addAttribute("tagName", tagName);
    model.addAttribute("returnUrl", returnUrl);
    model.addAttribute("forSha256", forSha256);
    model.addAttribute("formAction", tagId == null ? "/tags" : "/tags/" + tagId + "/update");
    model.addAttribute("validateUrl", tagId == null ? "/tags/validate" : "/tags/" + tagId + "/validate");
  }

  private void addRows(
      Model model, String status, boolean neverUsed, boolean inInbox, List<String> categoryIds, String view) {
    List<String> selectedCategoryIds = categoryIds == null ? List.of() : categoryIds;
    Map<String, Long> tagCountsInInbox = reviewService.tagCountsInInbox();
    List<DefinitionRow<Tag>> rows =
        definitions.listTags().stream()
            .filter(item -> matchesStatus(item, status))
            .filter(item -> !neverUsed || item.neverUsed())
            .filter(item -> !inInbox || tagCountsInInbox.getOrDefault(item.definition().id(), 0L) > 0)
            .filter(item -> selectedCategoryIds.isEmpty() || selectedCategoryIds.contains(item.definition().categoryId()))
            .toList();
    model.addAttribute("rows", rows);
    model.addAttribute("categories", definitions.allCategories());
    model.addAttribute("categoryNameById", definitions.allCategories().stream().collect(Collectors.toMap(Category::id, Category::name)));
    model.addAttribute("tagCountsInInbox", tagCountsInInbox);
    model.addAttribute("status", status);
    model.addAttribute("neverUsed", neverUsed);
    model.addAttribute("inInbox", inInbox);
    model.addAttribute("categoryIds", selectedCategoryIds);
    model.addAttribute("view", "cards".equals(view) ? "cards" : "table");
  }

  private static boolean matchesStatus(DefinitionRow<Tag> item, String status) {
    return switch (status) {
      case "active" -> item.definition().active();
      case "inactive" -> !item.definition().active();
      default -> true;
    };
  }
}
