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
  public String list(
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      Model model) {
    addRows(model, status, neverUsed);
    return "web/genres/list";
  }

  @GetMapping("/genres/new")
  public String createForm(@RequestParam(required = false) String returnUrl, Model model) {
    model.addAttribute("genreForm", new GenreForm("", "#3b82f6"));
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/genres"));
    return "web/genres/form";
  }

  @GetMapping("/genres/{id}/edit")
  public String editForm(@PathVariable String id, @RequestParam(required = false) String returnUrl, Model model) {
    Genre current = genreOf(id);
    model.addAttribute("genreForm", new GenreForm(current.name(), current.color()));
    addFormContext(model, id, current.name(), ReturnUrl.resolve(returnUrl, "/genres"));
    return "web/genres/form";
  }

  @PostMapping("/genres")
  public String create(
      @Valid @ModelAttribute("genreForm") GenreForm genreForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/genres");
    if (bindingResult.hasErrors()) {
      addFormContext(model, null, null, resolvedReturnUrl);
      return "web/genres/form";
    }
    try {
      definitions.createGenre(genreForm.name(), genreForm.color());
    } catch (IOException e) {
      log.warn("Could not save the new genre", e);
      model.addAttribute("formError", "Could not save the genre, please try again.");
      addFormContext(model, null, null, resolvedReturnUrl);
      return "web/genres/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/genres/validate")
  public String validateCreate(
      @Valid @ModelAttribute("genreForm") GenreForm genreForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    addFormContext(model, null, null, ReturnUrl.resolve(returnUrl, "/genres"));
    return "web/genres/form :: genreFormFragment";
  }

  @PostMapping("/genres/{id}/update")
  public String update(
      @PathVariable String id,
      @Valid @ModelAttribute("genreForm") GenreForm genreForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    String resolvedReturnUrl = ReturnUrl.resolve(returnUrl, "/genres");
    if (bindingResult.hasErrors()) {
      addFormContext(model, id, genreOf(id).name(), resolvedReturnUrl);
      return "web/genres/form";
    }
    try {
      definitions.updateGenre(id, genreForm.name(), genreForm.color());
    } catch (IOException e) {
      log.warn("Could not update the genre {}", id, e);
      model.addAttribute("formError", "Could not save the genre, please try again.");
      addFormContext(model, id, genreOf(id).name(), resolvedReturnUrl);
      return "web/genres/form";
    }
    return "redirect:" + resolvedReturnUrl;
  }

  @PostMapping("/genres/{id}/validate")
  public String validateUpdate(
      @PathVariable String id,
      @Valid @ModelAttribute("genreForm") GenreForm genreForm,
      BindingResult bindingResult,
      @RequestParam(required = false) String returnUrl,
      Model model) {
    addFormContext(model, id, genreOf(id).name(), ReturnUrl.resolve(returnUrl, "/genres"));
    return "web/genres/form :: genreFormFragment";
  }

  @PostMapping("/genres/{id}/active")
  public String setActive(
      @PathVariable String id,
      @RequestParam boolean active,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      Model model) {
    try {
      definitions.setGenreActive(id, active);
    } catch (IOException e) {
      log.warn("Could not change the active state of genre {}", id, e);
    }
    addRows(model, status, neverUsed);
    return "web/genres/list";
  }

  @PostMapping("/genres/{id}/delete")
  public String delete(
      @PathVariable String id,
      @RequestParam(defaultValue = "all") String status,
      @RequestParam(defaultValue = "false") boolean neverUsed,
      Model model) {
    try {
      definitions.deleteGenre(id);
    } catch (IOException e) {
      log.warn("Could not delete the genre {}", id, e);
    }
    addRows(model, status, neverUsed);
    return "web/genres/list";
  }

  private Genre genreOf(String id) {
    return definitions.listGenres().stream()
        .map(DefinitionRow::definition)
        .filter(genre -> genre.id().equals(id))
        .findFirst()
        .orElseThrow();
  }

  /** Common model attributes for the dedicated create/edit screen and its live-validation fragment. */
  private void addFormContext(Model model, String genreId, String genreName, String returnUrl) {
    model.addAttribute("genreId", genreId);
    model.addAttribute("genreName", genreName);
    model.addAttribute("returnUrl", returnUrl);
    model.addAttribute("formAction", genreId == null ? "/genres" : "/genres/" + genreId + "/update");
    model.addAttribute("validateUrl", genreId == null ? "/genres/validate" : "/genres/" + genreId + "/validate");
  }

  private void addRows(Model model, String status, boolean neverUsed) {
    List<GenreAdminRow> rows =
        definitions.listGenres().stream()
            .map(
                row ->
                    new GenreAdminRow(
                        row,
                        definitions.tagNamesOfGenre(row.definition().id()),
                        definitions.rulesCitingGenre(row.definition().id())))
            .filter(item -> matchesStatus(item, status))
            .filter(item -> !neverUsed || item.row().neverUsed())
            .toList();
    model.addAttribute("rows", rows);
    model.addAttribute("status", status);
    model.addAttribute("neverUsed", neverUsed);
  }

  private static boolean matchesStatus(GenreAdminRow item, String status) {
    return switch (status) {
      case "active" -> item.row().definition().active();
      case "inactive" -> !item.row().definition().active();
      default -> true;
    };
  }
}
