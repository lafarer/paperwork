package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Type;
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
  public String create(@Valid @ModelAttribute("createTypeForm") TypeForm createTypeForm, BindingResult bindingResult, Model model) {
    if (bindingResult.hasErrors()) {
      model.addAttribute("createTypeDialogOpen", true);
    } else {
      try {
        definitions.createType(createTypeForm.name(), createTypeForm.keywords());
      } catch (IOException e) {
        log.warn("Could not save the new type", e);
        model.addAttribute("createError", "Could not save the type, please try again.");
        model.addAttribute("createTypeDialogOpen", true);
      }
    }
    addRows(model);
    return "web/types/list";
  }

  @PostMapping("/types/validate")
  public String validateCreate(@Valid @ModelAttribute("createTypeForm") TypeForm createTypeForm, BindingResult bindingResult) {
    return "web/types/list :: createTypeFormFields";
  }

  /** Cancel's reset for the create dialog, fetched when it closes: see InboxController's freshCreateTypeForm for why. */
  @GetMapping("/types/new")
  public String freshCreate(Model model) {
    model.addAttribute("createTypeForm", new TypeForm("", ""));
    return "web/types/list :: createTypeFormFields";
  }

  @PostMapping("/types/{id}/update")
  public String update(
      @PathVariable String id, @Valid @ModelAttribute("editTypeForm") TypeForm editTypeForm, BindingResult bindingResult, Model model) {
    if (bindingResult.hasErrors()) {
      putForm(model, editFormAttrName(id), editTypeForm, bindingResult);
      model.addAttribute(editDialogOpenAttrName(id), true);
    } else {
      try {
        definitions.updateType(id, editTypeForm.name(), editTypeForm.keywords());
      } catch (IOException e) {
        log.warn("Could not update the type {}", id, e);
        model.addAttribute("updateError", "Could not save the type, please try again.");
        putForm(model, editFormAttrName(id), editTypeForm, null);
        model.addAttribute(editDialogOpenAttrName(id), true);
      }
    }
    addRows(model);
    return "web/types/list";
  }

  @PostMapping("/types/{id}/validate")
  public String validateUpdate(
      @PathVariable String id, @Valid @ModelAttribute("editTypeForm") TypeForm editTypeForm, BindingResult bindingResult, Model model) {
    putForm(model, editFormAttrName(id), editTypeForm, bindingResult);
    addEditFormUrls(model, id);
    return "web/types/list :: editTypeFormFields";
  }

  /** Cancel's reset for a row's edit dialog, fetched when it closes: back to the type's current (persisted) values. */
  @GetMapping("/types/{id}/new")
  public String freshUpdate(@PathVariable String id, Model model) {
    Type current = typeOf(id);
    model.addAttribute(editFormAttrName(id), new TypeForm(current.name(), String.join(", ", current.keywords())));
    addEditFormUrls(model, id);
    return "web/types/list :: editTypeFormFields";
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

  private Type typeOf(String id) {
    return definitions.listTypes().stream()
        .map(DefinitionRow::definition)
        .filter(type -> type.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private void addEditFormUrls(Model model, String id) {
    model.addAttribute("editFormAttrName", editFormAttrName(id));
    model.addAttribute("editFormElementId", "edit-type-form-" + id);
    model.addAttribute("editFormIdPrefix", "edit-type-" + id);
    model.addAttribute("editFormActionUrl", "/types/" + id + "/update");
    model.addAttribute("editFormValidateUrl", "/types/" + id + "/validate");
  }

  /**
   * A per-row model attribute name, so each row's edit dialog gets its own real attribute for
   * th:field's error lookup (see InboxController's putTagForm). DefinitionIds.asAttributeSuffix
   * replaces '-' with '_': the id is also used bare (via Thymeleaf's preprocessing, __${...}__)
   * in a SpEL variable reference in the template, where a hyphen parses as subtraction, not as
   * part of an identifier - true even for an id that is otherwise a perfectly normal slug, such
   * as "demande-de-paiement".
   */
  private static String editFormAttrName(String id) {
    return "editTypeForm_" + DefinitionIds.asAttributeSuffix(id);
  }

  private static String editDialogOpenAttrName(String id) {
    return "editTypeDialogOpen_" + DefinitionIds.asAttributeSuffix(id);
  }

  /**
   * Registers form under the given dynamic attribute name, with its BindingResult (if any) under
   * the matching "org.springframework.validation.BindingResult.&lt;name&gt;" key - see
   * InboxController's putTagForm, same reasoning: a row's edit dialog needs its own real model
   * attribute name for th:field's error lookup, but the name isn't known until the row's id is.
   */
  private void putForm(Model model, String attrName, TypeForm form, BindingResult bindingResult) {
    model.addAttribute(attrName, form);
    if (bindingResult != null) {
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + attrName, bindingResult);
    }
  }

  private void addRows(Model model) {
    List<TypeAdminRow> rows =
        definitions.listTypes().stream()
            .map(row -> new TypeAdminRow(row, definitions.rulesCitingType(row.definition().id())))
            .toList();
    model.addAttribute("rows", rows);
    model.addAttribute("typeCountsInInbox", reviewService.typeCountsInInbox());
    if (!model.containsAttribute("createTypeForm")) {
      model.addAttribute("createTypeForm", new TypeForm("", ""));
    }
    if (!model.containsAttribute("createTypeDialogOpen")) {
      model.addAttribute("createTypeDialogOpen", false);
    }
    for (TypeAdminRow row : rows) {
      String id = row.row().definition().id();
      if (!model.containsAttribute(editFormAttrName(id))) {
        model.addAttribute(
            editFormAttrName(id), new TypeForm(row.row().definition().name(), String.join(", ", row.row().definition().keywords())));
      }
      if (!model.containsAttribute(editDialogOpenAttrName(id))) {
        model.addAttribute(editDialogOpenAttrName(id), false);
      }
    }
  }
}
