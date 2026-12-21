package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Type;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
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
  public String list(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, inInbox, view);
    return "web/types/list";
  }

  /** Filter refresh, fetched by htmx so changing a filter swaps the list in place instead of reloading the page. */
  @GetMapping("/types/list")
  public String refresh(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    addRows(model, status, neverUsed, inInbox, view);
    return "web/types/list :: list";
  }

  @GetMapping("/types/new")
  public String createForm(
      @RequestParam(required = false) String returnUrl, @RequestParam(required = false) String forSha256, Model model) {
    model.addAttribute("typeForm", new TypeForm("", ""));
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/types"), forSha256);
    return "web/types/form";
  }

  @GetMapping("/types/{id}/edit")
  public String editForm(
      @PathVariable String id,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    Type current = typeOf(id);
    model.addAttribute("typeForm", new TypeForm(current.name(), String.join(", ", current.keywords())));
    addFormContext(model, id, current.name(), ReturnUrl.resolve(returnUrl, "/types"), forSha256);
    return "web/types/form";
  }

  @PostMapping("/types")
  public String create(
      @Valid @ModelAttribute("typeForm") TypeForm typeForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/types");
    if (bindingResult.hasErrors()) {
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/types/form";
    }
    try {
      definitions.createType(typeForm.name(), typeForm.keywords());
      if (forSha256 != null) {
        reviewService.chooseType(forSha256, typeForm.name());
      }
    } catch (IOException e) {
      log.warn("Could not save the new type", e);
      model.addAttribute("formError", "Could not save the type, please try again.");
      addFormContext(model, null, null, resolvedReturnUrl, forSha256);
      return "web/types/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/types/validate")
  public String validateCreate(
      @Valid @ModelAttribute("typeForm") TypeForm typeForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/types"), forSha256);
    return "web/types/form :: typeFormFragment";
  }

  @PostMapping("/types/{id}/update")
  public String update(
      @PathVariable String id,
      @Valid @ModelAttribute("typeForm") TypeForm typeForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/types");
    if (bindingResult.hasErrors()) {
      addFormContext(model, id, typeOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/types/form";
    }
    try {
      definitions.updateType(id, typeForm.name(), typeForm.keywords());
      if (forSha256 != null) {
        reviewService.chooseType(forSha256, typeForm.name());
      }
    } catch (IOException e) {
      log.warn("Could not update the type {}", id, e);
      model.addAttribute("formError", "Could not save the type, please try again.");
      addFormContext(model, id, typeOf(id).name(), resolvedReturnUrl, forSha256);
      return "web/types/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/types/{id}/validate")
  public String validateUpdate(
      @PathVariable String id,
      @Valid @ModelAttribute("typeForm") TypeForm typeForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      @RequestParam(required = false) String forSha256,
      Model model) {
    addFormContext(model, id, typeOf(id).name(), ReturnUrl.resolve(returnUrl, "/types"), forSha256);
    return "web/types/form :: typeFormFragment";
  }

  @PostMapping("/types/{id}/active")
  public String setActive(
      @PathVariable String id,
      @RequestParam boolean active,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.setTypeActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of type {}", id, e);
    }
    addRows(model, status, neverUsed, inInbox, view);
    return "web/types/list";
  }

  @PostMapping("/types/{id}/delete")
  public String delete(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    try {
      definitions.deleteType(id);
    } catch (IOException e) {
      log.warn("Could not delete the type {}", id, e);
    }
    addRows(model, status, neverUsed, inInbox, view);
    return "web/types/list";
  }

  @PostMapping("/types/{id}/reset-usage")
  public String resetUsage(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    definitions.resetTypeUsage(id);
    if (returnUrl != null) {
      return "redirect:" + returnUrl;
    }
    addRows(model, status, neverUsed, inInbox, view);
    return "web/types/list";
  }

  @PostMapping("/types/reset-usage")
  public String resetAllUsage(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      @RequestParam(defaultValue = "false") boolean inInbox,
      @RequestParam(defaultValue = "table") String view,
      Model model) {
    definitions.resetAllTypeUsage();
    addRows(model, status, neverUsed, inInbox, view);
    return "web/types/list";
  }

  private Type typeOf(String id) {
    return definitions.listTypes().stream()
        .map(DefinitionRow::definition)
        .filter(type -> type.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  /** Common model attributes for the dedicated create/edit screen and its live-validation fragment. */
  private void addFormContext(Model model, String typeId, String typeName, String returnUrl, String forSha256) {
    model.addAttribute("typeId", typeId);
    model.addAttribute("typeName", typeName);
    model.addAttribute("returnUrl", returnUrl);
    model.addAttribute("forSha256", forSha256);
    model.addAttribute("formAction", typeId == null ? "/types" : "/types/" + typeId + "/update");
    model.addAttribute("validateUrl", typeId == null ? "/types/validate" : "/types/" + typeId + "/validate");
    model.addAttribute("citingRules", typeId == null ? List.of() : definitions.rulesCitingTypeDetails(typeId));
  }

  private void addRows(Model model, String status, boolean neverUsed, boolean inInbox, String view) {
    Map<String, Long> typeCountsInInbox = reviewService.typeCountsInInbox();
    List<TypeAdminRow> rows =
        definitions.listTypes().stream()
            .map(row -> new TypeAdminRow(row, definitions.rulesCitingType(row.definition().id())))
            .filter(item -> matchesStatus(item, status))
            .filter(item -> !neverUsed || item.row().neverUsed())
            .filter(item -> !inInbox || typeCountsInInbox.getOrDefault(item.row().definition().name(), 0L) > 0)
            .toList();
    model.addAttribute("rows", rows);
    model.addAttribute("typeCountsInInbox", typeCountsInInbox);
    model.addAttribute("status", status);
    model.addAttribute("neverUsed", neverUsed);
    model.addAttribute("inInbox", inInbox);
    model.addAttribute("view", "cards".equals(view) ? "cards" : "table");
  }

  private static boolean matchesStatus(TypeAdminRow item, String status) {
    return switch (status) {
      case "active" -> item.row().definition().active();
      case "inactive" -> !item.row().definition().active();
      default -> true;
    };
  }
}
