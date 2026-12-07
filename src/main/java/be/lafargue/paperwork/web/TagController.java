package be.lafargue.paperwork.web;

import be.lafargue.paperwork.core.definitions.Genre;
import java.io.IOException;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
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
      @RequestParam String name,
      @RequestParam String genreId,
      @RequestParam String searchValues,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      Model model) {
    try {
      definitions.createTag(name, genreId, searchValues, "any".equals(searchValuesMode));
    } catch (IllegalArgumentException e) {
      model.addAttribute("createError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not save the new tag", e);
      model.addAttribute("createError", "Could not save the tag, please try again.");
    }
    addRows(model);
    return "web/tags/list";
  }

  @PostMapping("/tags/{id}/update")
  public String update(
      @PathVariable String id,
      @RequestParam String name,
      @RequestParam String genreId,
      @RequestParam String searchValues,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      Model model) {
    try {
      definitions.updateTag(id, name, genreId, searchValues, "any".equals(searchValuesMode));
    } catch (IllegalArgumentException e) {
      model.addAttribute("updateError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not update the tag {}", id, e);
      model.addAttribute("updateError", "Could not save the tag, please try again.");
    }
    addRows(model);
    return "web/tags/list";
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

  private void addRows(Model model) {
    model.addAttribute("rows", definitions.listTags());
    model.addAttribute("genres", definitions.allGenres());
    model.addAttribute("genreNameById", definitions.allGenres().stream().collect(Collectors.toMap(Genre::id, Genre::name)));
    model.addAttribute("tagCountsInInbox", reviewService.tagCountsInInbox());
  }
}
