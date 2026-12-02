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
  public String create(@RequestParam String name, @RequestParam String color, Model model) {
    try {
      definitions.createGenre(name, color);
    } catch (IOException e) {
      log.warn("Could not save the new genre", e);
      model.addAttribute("createError", "Could not save the genre, please try again.");
    }
    addRows(model);
    return "web/genres/list";
  }

  @PostMapping("/genres/{id}/update")
  public String update(@PathVariable String id, @RequestParam String name, @RequestParam String color, Model model) {
    try {
      definitions.updateGenre(id, name, color);
    } catch (IOException e) {
      log.warn("Could not update the genre {}", id, e);
      model.addAttribute("updateError", "Could not save the genre, please try again.");
    }
    addRows(model);
    return "web/genres/list";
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
  }
}
