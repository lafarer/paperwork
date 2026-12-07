package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Genre;
import be.lafargue.paperwork.core.definitions.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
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
  public String list(Model model) {
    addRows(model);
    return "web/tags/list";
  }

  @PostMapping("/tags")
  public String create(
      @Valid @ModelAttribute("createTagForm") TagForm createTagForm,
      BindingResult bindingResult,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      Model model) {
    if (bindingResult.hasErrors()) {
      model.addAttribute("createTagDialogOpen", true);
    } else {
      try {
        definitions.createTag(createTagForm.name(), createTagForm.genreId(), createTagForm.searchValues(), "any".equals(searchValuesMode));
      } catch (IllegalArgumentException e) {
        model.addAttribute("createError", e.getMessage());
        model.addAttribute("createTagDialogOpen", true);
      } catch (IOException e) {
        log.warn("Could not save the new tag", e);
        model.addAttribute("createError", "Could not save the tag, please try again.");
        model.addAttribute("createTagDialogOpen", true);
      }
    }
    addRows(model);
    return "web/tags/list";
  }

  @PostMapping("/tags/validate")
  public String validateCreate(@Valid @ModelAttribute("createTagForm") TagForm createTagForm, BindingResult bindingResult, Model model) {
    model.addAttribute("genres", definitions.allGenres());
    return "web/tags/list :: createTagFormFields";
  }

  /** Cancel's reset for the create dialog, fetched when it closes: see TypeController's freshCreate for why. */
  @GetMapping("/tags/new")
  public String freshCreate(Model model) {
    model.addAttribute("createTagForm", new TagForm("", "", ""));
    model.addAttribute("genres", definitions.allGenres());
    return "web/tags/list :: createTagFormFields";
  }

  @PostMapping("/tags/{id}/update")
  public String update(
      @PathVariable String id,
      @Valid @ModelAttribute("editTagForm") TagForm editTagForm,
      BindingResult bindingResult,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      Model model) {
    if (bindingResult.hasErrors()) {
      putForm(model, editFormAttrName(id), editTagForm, bindingResult);
      model.addAttribute(editDialogOpenAttrName(id), true);
    } else {
      try {
        definitions.updateTag(id, editTagForm.name(), editTagForm.genreId(), editTagForm.searchValues(), "any".equals(searchValuesMode));
      } catch (IllegalArgumentException e) {
        model.addAttribute("updateError", e.getMessage());
        putForm(model, editFormAttrName(id), editTagForm, null);
        model.addAttribute(editDialogOpenAttrName(id), true);
      } catch (IOException e) {
        log.warn("Could not update the tag {}", id, e);
        model.addAttribute("updateError", "Could not save the tag, please try again.");
        putForm(model, editFormAttrName(id), editTagForm, null);
        model.addAttribute(editDialogOpenAttrName(id), true);
      }
    }
    addRows(model);
    return "web/tags/list";
  }

  @PostMapping("/tags/{id}/validate")
  public String validateUpdate(
      @PathVariable String id, @Valid @ModelAttribute("editTagForm") TagForm editTagForm, BindingResult bindingResult, Model model) {
    putForm(model, editFormAttrName(id), editTagForm, bindingResult);
    addEditFormUrls(model, id);
    model.addAttribute("genres", definitions.allGenres());
    model.addAttribute("editFormSearchValuesMatchAny", false);
    return "web/tags/list :: editTagFormFields";
  }

  /** Cancel's reset for a row's edit dialog, fetched when it closes: back to the tag's current (persisted) values. */
  @GetMapping("/tags/{id}/new")
  public String freshUpdate(@PathVariable String id, Model model) {
    Tag current = tagOf(id);
    model.addAttribute(
        editFormAttrName(id), new TagForm(current.name(), current.genreId(), String.join(", ", current.searchValues().flattenedTexts())));
    model.addAttribute("editFormSearchValuesMatchAny", current.searchValues().isAnyOfSingleTexts());
    addEditFormUrls(model, id);
    model.addAttribute("genres", definitions.allGenres());
    return "web/tags/list :: editTagFormFields";
  }

  @PostMapping("/tags/{id}/active")
  public String setActive(@PathVariable String id, @RequestParam boolean active, Model model) {
    try {
      definitions.setTagActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of tag {}", id, e);
    }
    addRows(model);
    return "web/tags/list";
  }

  @PostMapping("/tags/{id}/delete")
  public String delete(@PathVariable String id, Model model) {
    try {
      definitions.deleteTag(id);
    } catch (IOException e) {
      log.warn("Could not delete the tag {}", id, e);
    }
    addRows(model);
    return "web/tags/list";
  }

  private Tag tagOf(String id) {
    return definitions.listTags().stream().map(DefinitionRow::definition).filter(tag -> tag.id().equals(id)).findFirst().orElseThrow();
  }

  private void addEditFormUrls(Model model, String id) {
    model.addAttribute("editFormAttrName", editFormAttrName(id));
    model.addAttribute("editFormElementId", "edit-tag-form-" + id);
    model.addAttribute("editFormIdPrefix", "edit-tag-" + id);
    model.addAttribute("editFormActionUrl", "/tags/" + id + "/update");
    model.addAttribute("editFormValidateUrl", "/tags/" + id + "/validate");
  }

  /** A per-row model attribute name - see TypeController's editFormAttrName/DefinitionIds for why it must be sanitized. */
  private static String editFormAttrName(String id) {
    return "editTagForm_" + DefinitionIds.asAttributeSuffix(id);
  }

  private static String editDialogOpenAttrName(String id) {
    return "editTagDialogOpen_" + DefinitionIds.asAttributeSuffix(id);
  }

  /** See TypeController's putForm: registers form and its BindingResult under the same dynamic attribute name. */
  private void putForm(Model model, String attrName, TagForm form, BindingResult bindingResult) {
    model.addAttribute(attrName, form);
    if (bindingResult != null) {
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + attrName, bindingResult);
    }
  }

  private void addRows(Model model) {
    model.addAttribute("rows", definitions.listTags());
    model.addAttribute("genres", definitions.allGenres());
    model.addAttribute("genreNameById", definitions.allGenres().stream().collect(Collectors.toMap(Genre::id, Genre::name)));
    model.addAttribute("tagCountsInInbox", reviewService.tagCountsInInbox());
    if (!model.containsAttribute("createTagForm")) {
      model.addAttribute("createTagForm", new TagForm("", "", ""));
    }
    if (!model.containsAttribute("createTagDialogOpen")) {
      model.addAttribute("createTagDialogOpen", false);
    }
    for (DefinitionRow<Tag> row : definitions.listTags()) {
      String id = row.definition().id();
      if (!model.containsAttribute(editFormAttrName(id))) {
        model.addAttribute(
            editFormAttrName(id),
            new TagForm(row.definition().name(), row.definition().genreId(), String.join(", ", row.definition().searchValues().flattenedTexts())));
      }
      if (!model.containsAttribute(editDialogOpenAttrName(id))) {
        model.addAttribute(editDialogOpenAttrName(id), false);
      }
    }
  }
}
