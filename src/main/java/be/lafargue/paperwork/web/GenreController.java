package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Genre;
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

/** Management page for genres, independently of the review (analyse-fonctionnelle.md 6.3; backlog.md tranche 10). */
@Slf4j
@Controller
public class GenreController {

  private final DefinitionManagementService definitions;

  public GenreController(DefinitionManagementService definitions) {
    this.definitions = definitions;
  }

  @GetMapping("/genres")
  public String list(Model model) {
    addRows(model);
    return "web/genres/list";
  }

  @PostMapping("/genres")
  public String create(@Valid @ModelAttribute("createGenreForm") GenreForm createGenreForm, BindingResult bindingResult, Model model) {
    if (bindingResult.hasErrors()) {
      model.addAttribute("createGenreDialogOpen", true);
    } else {
      try {
        definitions.createGenre(createGenreForm.name(), createGenreForm.color());
      } catch (IOException e) {
        log.warn("Could not save the new genre", e);
        model.addAttribute("createError", "Could not save the genre, please try again.");
        model.addAttribute("createGenreDialogOpen", true);
      }
    }
    addRows(model);
    return "web/genres/list";
  }

  @PostMapping("/genres/validate")
  public String validateCreate(@Valid @ModelAttribute("createGenreForm") GenreForm createGenreForm, BindingResult bindingResult) {
    return "web/genres/list :: createGenreFormFields";
  }

  /** Cancel's reset for the create dialog, fetched when it closes: see TypeController's freshCreate for why. */
  @GetMapping("/genres/new")
  public String freshCreate(Model model) {
    model.addAttribute("createGenreForm", new GenreForm("", "#3b82f6"));
    return "web/genres/list :: createGenreFormFields";
  }

  @PostMapping("/genres/{id}/update")
  public String update(
      @PathVariable String id, @Valid @ModelAttribute("editGenreForm") GenreForm editGenreForm, BindingResult bindingResult, Model model) {
    if (bindingResult.hasErrors()) {
      putForm(model, editFormAttrName(id), editGenreForm, bindingResult);
      model.addAttribute(editDialogOpenAttrName(id), true);
    } else {
      try {
        definitions.updateGenre(id, editGenreForm.name(), editGenreForm.color());
      } catch (IOException e) {
        log.warn("Could not update the genre {}", id, e);
        model.addAttribute("updateError", "Could not save the genre, please try again.");
        putForm(model, editFormAttrName(id), editGenreForm, null);
        model.addAttribute(editDialogOpenAttrName(id), true);
      }
    }
    addRows(model);
    return "web/genres/list";
  }

  @PostMapping("/genres/{id}/validate")
  public String validateUpdate(
      @PathVariable String id, @Valid @ModelAttribute("editGenreForm") GenreForm editGenreForm, BindingResult bindingResult, Model model) {
    putForm(model, editFormAttrName(id), editGenreForm, bindingResult);
    addEditFormUrls(model, id);
    return "web/genres/list :: editGenreFormFields";
  }

  /** Cancel's reset for a row's edit dialog, fetched when it closes: back to the genre's current (persisted) values. */
  @GetMapping("/genres/{id}/new")
  public String freshUpdate(@PathVariable String id, Model model) {
    Genre current = genreOf(id);
    model.addAttribute(editFormAttrName(id), new GenreForm(current.name(), current.color()));
    addEditFormUrls(model, id);
    return "web/genres/list :: editGenreFormFields";
  }

  @PostMapping("/genres/{id}/active")
  public String setActive(@PathVariable String id, @RequestParam boolean active, Model model) {
    try {
      definitions.setGenreActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of genre {}", id, e);
    }
    addRows(model);
    return "web/genres/list";
  }

  @PostMapping("/genres/{id}/delete")
  public String delete(@PathVariable String id, Model model) {
    try {
      definitions.deleteGenre(id);
    } catch (IOException e) {
      log.warn("Could not delete the genre {}", id, e);
    }
    addRows(model);
    return "web/genres/list";
  }

  private Genre genreOf(String id) {
    return definitions.listGenres().stream()
        .map(DefinitionRow::definition)
        .filter(genre -> genre.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  private void addEditFormUrls(Model model, String id) {
    model.addAttribute("editFormAttrName", editFormAttrName(id));
    model.addAttribute("editFormElementId", "edit-genre-form-" + id);
    model.addAttribute("editFormIdPrefix", "edit-genre-" + id);
    model.addAttribute("editFormActionUrl", "/genres/" + id + "/update");
    model.addAttribute("editFormValidateUrl", "/genres/" + id + "/validate");
  }

  /** A per-row model attribute name - see TypeController's editFormAttrName/DefinitionIds for why it must be sanitized. */
  private static String editFormAttrName(String id) {
    return "editGenreForm_" + DefinitionIds.asAttributeSuffix(id);
  }

  private static String editDialogOpenAttrName(String id) {
    return "editGenreDialogOpen_" + DefinitionIds.asAttributeSuffix(id);
  }

  /** See TypeController's putForm: registers form and its BindingResult under the same dynamic attribute name. */
  private void putForm(Model model, String attrName, GenreForm form, BindingResult bindingResult) {
    model.addAttribute(attrName, form);
    if (bindingResult != null) {
      model.addAttribute(BindingResult.MODEL_KEY_PREFIX + attrName, bindingResult);
    }
  }

  private void addRows(Model model) {
    List<GenreAdminRow> rows =
        definitions.listGenres().stream()
            .map(
                row ->
                    new GenreAdminRow(
                        row,
                        definitions.tagNamesOfGenre(row.definition().id()),
                        definitions.rulesCitingGenre(row.definition().id())))
            .toList();
    model.addAttribute("rows", rows);
    if (!model.containsAttribute("createGenreForm")) {
      model.addAttribute("createGenreForm", new GenreForm("", "#3b82f6"));
    }
    if (!model.containsAttribute("createGenreDialogOpen")) {
      model.addAttribute("createGenreDialogOpen", false);
    }
    for (GenreAdminRow row : rows) {
      String id = row.row().definition().id();
      if (!model.containsAttribute(editFormAttrName(id))) {
        model.addAttribute(editFormAttrName(id), new GenreForm(row.row().definition().name(), row.row().definition().color()));
      }
      if (!model.containsAttribute(editDialogOpenAttrName(id))) {
        model.addAttribute(editDialogOpenAttrName(id), false);
      }
    }
  }
}
