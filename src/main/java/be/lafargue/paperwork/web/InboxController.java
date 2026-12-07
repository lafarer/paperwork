package be.lafargue.paperwork.web;

import be.lafargue.paperwork.archiving.ArchivingService;
import be.lafargue.paperwork.core.definitions.Genre;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.detection.GenreSelection;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.TagCandidate;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.extraction.ExtractionQueue;
import be.lafargue.paperwork.inbox.InboxEntry;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.NoSuchFileException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Controller
public class InboxController {

  private final InboxScanner inboxScanner;
  private final InboxFiles inboxFiles;
  private final AnalysisStore analysisStore;
  private final ExtractionQueue extractionQueue;
  private final ArchivingService archivingService;
  private final ReviewService reviewService;
  private final SelectionService selectionService;
  private final DefinitionManagementService definitionManagementService;

  public InboxController(
      InboxScanner inboxScanner,
      InboxFiles inboxFiles,
      AnalysisStore analysisStore,
      ExtractionQueue extractionQueue,
      ArchivingService archivingService,
      ReviewService reviewService,
      SelectionService selectionService,
      DefinitionManagementService definitionManagementService) {
    this.inboxScanner = inboxScanner;
    this.inboxFiles = inboxFiles;
    this.analysisStore = analysisStore;
    this.extractionQueue = extractionQueue;
    this.archivingService = archivingService;
    this.reviewService = reviewService;
    this.selectionService = selectionService;
    this.definitionManagementService = definitionManagementService;
  }

  private static final String DEFAULT_STATUS = "all";

  @GetMapping("/inbox")
  public String inbox(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam(required = false) Integer bulkSucceeded,
      @RequestParam(required = false) Integer bulkFailed,
      Model model) {
    addRowsAndProgress(model, status, type, rule, tags);
    model.addAttribute("definitionsError", reviewService.lastDefinitionsError());
    model.addAttribute("bulkSucceeded", bulkSucceeded);
    model.addAttribute("bulkFailed", bulkFailed);
    return "web/inbox/list";
  }

  @GetMapping("/inbox/list")
  public String list(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      Model model) {
    addRowsAndProgress(model, status, type, rule, tags);
    return "web/inbox/list :: listRefresh";
  }

  @GetMapping("/inbox/preview/{*path}")
  public String preview(@PathVariable String path, Model model) {
    InboxEntry entry = entryOf(stripLeadingSlash(path));
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
  }

  @GetMapping("/inbox/preview-refresh/{*path}")
  public String previewRefresh(@PathVariable String path, Model model) {
    InboxEntry entry = entryOf(stripLeadingSlash(path));
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview :: mainRefresh";
  }

  @PostMapping("/inbox/choose-type")
  public String chooseType(@RequestParam String relativePath, @RequestParam(required = false) String type, Model model)
      throws IOException {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    Proposition proposition = reviewService.chooseType(entry.sha256(), type);
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    model.addAttribute("proposition", proposition);
    model.addAttribute("activeTypeNames", reviewService.activeTypeNames());
    model.addAttribute("otherActiveTypeNames", otherActiveTypeNames(proposition));
    model.addAttribute("allTypes", reviewService.allTypes());
    model.addAttribute("allGenres", reviewService.allGenres());
    model.addAttribute("selectedTypeDefinition", reviewService.selectedTypeOf(proposition).orElse(null));
    model.addAttribute("selectedRuleDefinition", reviewService.selectedRuleOf(proposition).orElse(null));
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByGenreId", tagDisplayByGenreId(proposition));
    model.addAttribute("otherTagsByGenreId", otherTagsByGenreId(proposition));
    model.addAttribute("selectedTagByGenreId", selectedTagByGenreId(proposition));
    model.addAttribute("genreColorById", genreColorById());
    model.addAttribute("requiredGenreIds", reviewService.requiredGenreIds(proposition));
    return "web/inbox/preview :: typeChoiceResponse";
  }

  @PostMapping("/inbox/choose-rule")
  public String chooseRule(@RequestParam String relativePath, @RequestParam(required = false) String ruleId, Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    Proposition proposition = reviewService.chooseRule(entry.sha256(), ruleId);
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    model.addAttribute("proposition", proposition);
    model.addAttribute("selectedRuleDefinition", reviewService.selectedRuleOf(proposition).orElse(null));
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByGenreId", tagDisplayByGenreId(proposition));
    model.addAttribute("otherTagsByGenreId", otherTagsByGenreId(proposition));
    model.addAttribute("selectedTagByGenreId", selectedTagByGenreId(proposition));
    model.addAttribute("genreColorById", genreColorById());
    model.addAttribute("requiredGenreIds", reviewService.requiredGenreIds(proposition));
    return "web/inbox/preview :: ruleChoiceResponse";
  }

  @PostMapping("/inbox/choose-date")
  public String chooseDate(
      @RequestParam String relativePath,
      @RequestParam(required = false) String date,
      @RequestParam(required = false) String manualDate,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    String resolved = date != null && !date.isBlank() ? date : manualDate;
    Proposition proposition = reviewService.chooseDate(entry.sha256(), resolved);
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    model.addAttribute("proposition", proposition);
    model.addAttribute("selectedRuleDefinition", reviewService.selectedRuleOf(proposition).orElse(null));
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    return "web/inbox/preview :: dateChoiceResponse";
  }

  @PostMapping("/inbox/choose-tag")
  public String chooseTag(
      @RequestParam String relativePath, @RequestParam String genreId, @RequestParam(required = false) String value, Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    Proposition proposition = reviewService.chooseTag(entry.sha256(), genreId, value);
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    model.addAttribute("proposition", proposition);
    model.addAttribute("selectedRuleDefinition", reviewService.selectedRuleOf(proposition).orElse(null));
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByGenreId", tagDisplayByGenreId(proposition));
    model.addAttribute("otherTagsByGenreId", otherTagsByGenreId(proposition));
    model.addAttribute("selectedTagByGenreId", selectedTagByGenreId(proposition));
    model.addAttribute("genreColorById", genreColorById());
    model.addAttribute("requiredGenreIds", reviewService.requiredGenreIds(proposition));
    return "web/inbox/preview :: tagChoiceResponse";
  }

  @PostMapping("/inbox/types")
  public String createType(
      @RequestParam String relativePath,
      @RequestParam String name,
      @RequestParam(required = false) String keywords,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      reviewService.createType(entry.sha256(), name, keywords);
    } catch (IllegalArgumentException | IllegalStateException e) {
      model.addAttribute("typeError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not save the new type for {}", relativePath, e);
      model.addAttribute("typeError", "Could not save the type, please try again.");
    }
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
  }

  @PostMapping("/inbox/types/{id}/update")
  public String updateType(
      @PathVariable String id,
      @RequestParam String relativePath,
      @RequestParam String name,
      @RequestParam(required = false) String keywords,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      definitionManagementService.updateType(id, name, keywords);
      reviewService.chooseType(entry.sha256(), name);
    } catch (IllegalArgumentException | IllegalStateException e) {
      model.addAttribute("typeError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not update the type {}", id, e);
      model.addAttribute("typeError", "Could not save the type, please try again.");
    }
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
  }

  @PostMapping("/inbox/tags")
  public String createTag(
      @RequestParam String relativePath,
      @RequestParam String genreId,
      @RequestParam String name,
      @RequestParam String searchValues,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      reviewService.createTag(entry.sha256(), genreId, name, searchValues, "any".equals(searchValuesMode));
    } catch (IllegalArgumentException | IllegalStateException e) {
      model.addAttribute("tagError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not save the new tag for {}", relativePath, e);
      model.addAttribute("tagError", "Could not save the tag, please try again.");
    }
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
  }

  @PostMapping("/inbox/tags/{id}/update")
  public String updateTag(
      @PathVariable String id,
      @RequestParam String relativePath,
      @RequestParam String genreId,
      @RequestParam String name,
      @RequestParam String searchValues,
      @RequestParam(defaultValue = "all") String searchValuesMode,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      definitionManagementService.updateTag(id, name, genreId, searchValues, "any".equals(searchValuesMode));
      reviewService.chooseTag(entry.sha256(), genreId, name);
    } catch (IllegalArgumentException | IllegalStateException e) {
      model.addAttribute("tagError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not update the tag {}", id, e);
      model.addAttribute("tagError", "Could not save the tag, please try again.");
    }
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
  }

  @PostMapping("/inbox/rules/test")
  public String testRule(
      @RequestParam String relativePath,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      Model model) {
    if (contains != null && !contains.isBlank()) {
      InboxEntry entry = entryOf(relativePath);
      model.addAttribute("ruleTest", reviewService.testRule(entry.sha256(), contains, "any".equals(containsMode)));
    }
    return "web/inbox/preview :: ruleTestResult";
  }

  @PostMapping("/inbox/rules")
  public String createRule(
      @RequestParam String relativePath,
      @RequestParam String name,
      @RequestParam String typeId,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam String path,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedGenreIds,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      reviewService.createRule(
          entry.sha256(), name, typeId, contains, "any".equals(containsMode), path, fileName, preferredDateLabel, requestedGenreIds);
    } catch (IllegalArgumentException | IllegalStateException e) {
      model.addAttribute("ruleError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not save the new rule for {}", relativePath, e);
      model.addAttribute("ruleError", "Could not save the rule, please try again.");
    }
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
  }

  @PostMapping("/inbox/rules/{id}/update")
  public String updateRule(
      @PathVariable String id,
      @RequestParam String relativePath,
      @RequestParam String name,
      @RequestParam String typeId,
      @RequestParam(required = false) String contains,
      @RequestParam(defaultValue = "all") String containsMode,
      @RequestParam String path,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String preferredDateLabel,
      @RequestParam(required = false) List<String> requestedGenreIds,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      reviewService.updateRule(
          entry.sha256(), id, name, typeId, contains, "any".equals(containsMode), path, fileName, preferredDateLabel, requestedGenreIds);
    } catch (IllegalArgumentException | IllegalStateException e) {
      model.addAttribute("ruleError", e.getMessage());
    } catch (IOException e) {
      log.warn("Could not update the rule {}", id, e);
      model.addAttribute("ruleError", "Could not save the rule, please try again.");
    }
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
  }

  @PostMapping("/inbox/validate")
  public String validate(@RequestParam String relativePath, Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    Proposition proposition = reviewService.propositionFor(entry.sha256());
    if (proposition.selectedDate() == null || !proposition.missingRequestedGenreNames().isEmpty()) {
      model.addAttribute("dateMissing", proposition.selectedDate() == null);
      model.addAttribute("missingGenreNames", proposition.missingRequestedGenreNames());
      model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
      addProposition(model, entry);
    addHighlights(model, entry);
      return "web/inbox/preview";
    }
    try {
      archivingService.validate(entry.relativePath(), entry.sha256());
    } catch (IOException e) {
      log.warn("Could not archive {}", relativePath, e);
      model.addAttribute("validateError", true);
      model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
      addProposition(model, entry);
    addHighlights(model, entry);
      return "web/inbox/preview";
    }
    return "redirect:/inbox";
  }

  @PostMapping("/inbox/selection/toggle")
  public String toggleSelection(
      @RequestParam String relativePath,
      @RequestParam boolean checked,
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      Model model) {
    selectionService.toggle(relativePath, checked);
    addRowsAndProgress(model, status, type, rule, tags);
    return "web/inbox/list :: listRefresh";
  }

  @PostMapping("/inbox/selection/select-all")
  public String selectAll(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam boolean checked,
      Model model) {
    List<String> visible =
        rows().stream()
            .filter(row -> matchesFilters(row, status, type, rule, tags))
            .filter(InboxRow::supported)
            .map(InboxRow::relativePath)
            .toList();
    if (checked) {
      selectionService.selectAll(visible);
    } else {
      selectionService.deselectAll(visible);
    }
    addRowsAndProgress(model, status, type, rule, tags);
    return "web/inbox/list :: listRefresh";
  }

  @GetMapping("/inbox/selection")
  public String selectionPreview(Model model) {
    List<SelectionPreviewRow> previewRows = selectionService.selected().stream().map(this::previewRowFor).toList();
    model.addAttribute("previewRows", previewRows);
    model.addAttribute("completeCount", previewRows.stream().filter(SelectionPreviewRow::complete).count());
    return "web/inbox/selection";
  }

  @PostMapping("/inbox/selection/confirm")
  public String confirmSelection(@RequestParam(required = false) List<String> relativePath) {
    List<String> toValidate = relativePath == null ? List.of() : relativePath;
    int succeeded = 0;
    int failed = 0;
    for (String path : toValidate) {
      Optional<InboxEntry> entry = findEntry(path);
      if (entry.isEmpty()) {
        failed++;
        continue;
      }
      try {
        archivingService.validate(path, entry.get().sha256());
        succeeded++;
      } catch (IOException | IllegalStateException e) {
        log.warn("Could not archive {} during the group validation", path, e);
        failed++;
      }
    }
    selectionService.clear();
    return "redirect:/inbox?bulkSucceeded=" + succeeded + "&bulkFailed=" + failed;
  }

  private SelectionPreviewRow previewRowFor(String relativePath) {
    Optional<InboxEntry> entry = findEntry(relativePath);
    if (entry.isEmpty()) {
      return new SelectionPreviewRow(relativePath, null, false, List.of());
    }
    String sha256 = entry.get().sha256();
    Optional<String> archivePath = archivingService.preview(relativePath, sha256);
    if (archivePath.isPresent()) {
      return new SelectionPreviewRow(relativePath, archivePath.get(), false, List.of());
    }
    Proposition proposition = reviewService.propositionFor(sha256);
    return new SelectionPreviewRow(relativePath, null, proposition.selectedDate() == null, proposition.missingRequestedGenreNames());
  }

  private void addProposition(Model model, InboxEntry entry) {
    Proposition proposition = reviewService.propositionFor(entry.sha256());
    model.addAttribute("proposition", proposition);
    model.addAttribute("activeTypeNames", reviewService.activeTypeNames());
    model.addAttribute("otherActiveTypeNames", otherActiveTypeNames(proposition));
    model.addAttribute("allTypes", reviewService.allTypes());
    model.addAttribute("allGenres", reviewService.allGenres());
    model.addAttribute("selectedTypeDefinition", reviewService.selectedTypeOf(proposition).orElse(null));
    model.addAttribute("selectedRuleDefinition", reviewService.selectedRuleOf(proposition).orElse(null));
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByGenreId", tagDisplayByGenreId(proposition));
    model.addAttribute("otherTagsByGenreId", otherTagsByGenreId(proposition));
    model.addAttribute("selectedTagByGenreId", selectedTagByGenreId(proposition));
    model.addAttribute("genreColorById", genreColorById());
    model.addAttribute("requiredGenreIds", reviewService.requiredGenreIds(proposition));
  }

  private Map<String, String> genreColorById() {
    return reviewService.activeGenres().stream().collect(Collectors.toMap(Genre::id, Genre::color));
  }

  /** The name to show in each genre's tag input: the resolved tag's name, not its raw id (backlog.md tranche 10 follow-up). */
  private Map<String, String> tagDisplayByGenreId(Proposition proposition) {
    Map<String, String> display = new HashMap<>();
    for (GenreSelection selection : proposition.tagSelections()) {
      display.put(selection.genreId(), reviewService.tagDisplayValue(selection));
    }
    return display;
  }

  /** The tag actually selected for each genre, for the "edit" dialog's prefill and its enabled state. */
  private Map<String, Tag> selectedTagByGenreId(Proposition proposition) {
    Map<String, Tag> selected = new HashMap<>();
    for (GenreSelection selection : proposition.tagSelections()) {
      reviewService.selectedTagOf(selection).ifPresent(tag -> selected.put(selection.genreId(), tag));
    }
    return selected;
  }

  /** Active types not already shown as a detected candidate, for the select's "autres" group. */
  private List<String> otherActiveTypeNames(Proposition proposition) {
    Set<String> candidateNames = proposition.typeCandidates().stream().map(TypeCandidate::name).collect(Collectors.toSet());
    return reviewService.activeTypeNames().stream().filter(name -> !candidateNames.contains(name)).toList();
  }

  /** Active tags of each genre not already shown as a detected candidate, for the select's "autres" group. */
  private Map<String, List<Tag>> otherTagsByGenreId(Proposition proposition) {
    Map<String, List<Tag>> others = new HashMap<>();
    for (GenreSelection selection : proposition.tagSelections()) {
      Set<String> candidateIds = selection.candidates().stream().map(TagCandidate::id).collect(Collectors.toSet());
      others.put(
          selection.genreId(),
          reviewService.activeTagsOfGenre(selection.genreId()).stream().filter(tag -> !candidateIds.contains(tag.id())).toList());
    }
    return others;
  }

  private void addHighlights(Model model, InboxEntry entry) {
    List<Highlight> highlights = reviewService.highlightsFor(entry.sha256());
    model.addAttribute("highlights", highlights);
    model.addAttribute("highlightPages", highlights.stream().map(Highlight::page).distinct().sorted().toList());
  }

  @GetMapping("/inbox/file/{*path}")
  public ResponseEntity<InputStreamResource> file(@PathVariable String path) {
    String relativePath = stripLeadingSlash(path);
    DocumentFormat format =
        DocumentFormat.fromFileName(relativePath)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    try {
      InputStream input = inboxFiles.read(relativePath);
      return ResponseEntity.ok()
          .contentType(MediaType.parseMediaType(format.contentType()))
          .body(new InputStreamResource(input));
    } catch (NoSuchFileException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
    } catch (IOException | IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
    }
  }

  @DeleteMapping("/inbox/file/{*path}")
  public String deleteFile(@PathVariable String path, Model model) {
    deleteOrNotFound(stripLeadingSlash(path));
    addProgress(model);
    return "web/inbox/status :: progress";
  }

  @PostMapping("/inbox/delete")
  public String deleteAndRedirect(@RequestParam String relativePath) {
    deleteOrNotFound(relativePath);
    return "redirect:/inbox";
  }

  @PostMapping("/inbox/reanalyze")
  public String reanalyze(
      @RequestParam String relativePath,
      @RequestParam(required = false, defaultValue = "false") boolean refreshMain,
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    extractionQueue.reanalyze(entry.sha256(), entry.relativePath(), inboxFiles.resolve(entry.relativePath()), entry.format());
    if (refreshMain) {
      model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
      addProgress(model);
      addProposition(model, entry);
      addHighlights(model, entry);
      return "web/inbox/preview :: mainRefresh";
    }
    addRowsAndProgress(model, status, type, rule, tags);
    return "web/inbox/list :: listRefresh";
  }

  private void deleteOrNotFound(String relativePath) {
    try {
      inboxScanner.delete(relativePath);
    } catch (NoSuchFileException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
    } catch (IOException | IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
    }
  }

  private void addRowsAndProgress(Model model, String status, String type, String rule, List<String> tags) {
    List<InboxRow> rows = rows();
    List<InboxRow> visibleRows = rows.stream().filter(row -> matchesFilters(row, status, type, rule, tags)).toList();
    List<String> selectedPaths = selectionService.selected();
    long selectableVisibleCount = visibleRows.stream().filter(InboxRow::supported).count();
    long selectedVisibleCount =
        visibleRows.stream().filter(InboxRow::supported).filter(row -> selectedPaths.contains(row.relativePath())).count();
    model.addAttribute("status", status);
    model.addAttribute("type", type);
    model.addAttribute("rule", rule);
    model.addAttribute("tags", tags == null ? List.of() : tags);
    model.addAttribute("rows", visibleRows);
    model.addAttribute("readyCount", rows.stream().filter(InboxRow::ready).count());
    model.addAttribute("unsupportedCount", rows.stream().filter(row -> !row.supported()).count());
    model.addAttribute("typeFilterOptions", typeFilterOptions(rows));
    model.addAttribute("ruleFilterOptions", ruleFilterOptions(rows));
    model.addAttribute("tagFilterGroups", tagFilterOptions(rows));
    model.addAttribute("selectionCount", selectionService.size());
    model.addAttribute("selectedPaths", selectedPaths);
    model.addAttribute("allVisibleSelected", selectableVisibleCount > 0 && selectedVisibleCount == selectableVisibleCount);
    model.addAttribute("someVisibleSelected", selectedVisibleCount > 0 && selectedVisibleCount < selectableVisibleCount);
    addProgress(model, rows);
  }

  private void addProgress(Model model) {
    addProgress(model, rows());
  }

  private void addProgress(Model model, List<InboxRow> rows) {
    model.addAttribute("totalCount", rows.stream().filter(InboxRow::supported).count());
    model.addAttribute(
        "analyzedCount", rows.stream().filter(row -> row.extractionStatus() == Analysis.Status.EXTRACTED).count());
  }

  private List<InboxRow> rows() {
    List<InboxEntry> entries = inboxScanner.entries();
    selectionService.retainOnly(entries.stream().map(InboxEntry::relativePath).toList());
    return entries.stream()
        .map(
            entry -> {
              Proposition proposition = reviewService.propositionFor(entry.sha256());
              return InboxRow.of(
                  entry,
                  analysisStore.find(entry.sha256()),
                  proposition,
                  reviewService.retainedTagIds(proposition),
                  reviewService.fallbackPreview(proposition));
            })
        .toList();
  }

  /**
   * backlog.md tranche 9 : filtres "prêts", "non supportés", "par type", "par règle", "par tag",
   * combinés en "et" (un document doit correspondre à chaque critère actif ; pour les tags,
   * posséder au moins l'un de ceux cochés).
   */
  static boolean matchesFilters(InboxRow row, String status, String type, String rule, List<String> tags) {
    if ("ready".equals(status) && !row.ready()) {
      return false;
    }
    if ("unsupported".equals(status) && row.supported()) {
      return false;
    }
    if (type != null && !type.isBlank() && !type.equals(row.selectedType())) {
      return false;
    }
    if (rule != null && !rule.isBlank() && !rule.equals(row.selectedRuleId())) {
      return false;
    }
    if (tags != null && !tags.isEmpty() && tags.stream().noneMatch(row.selectedTagIds()::contains)) {
      return false;
    }
    return true;
  }

  private List<FilterOption> typeFilterOptions(List<InboxRow> rows) {
    return countBy(rows, InboxRow::selectedType).entrySet().stream()
        .map(entry -> new FilterOption(entry.getKey(), entry.getKey(), entry.getValue()))
        .sorted(Comparator.comparing(FilterOption::label))
        .toList();
  }

  private List<FilterOption> ruleFilterOptions(List<InboxRow> rows) {
    return countBy(rows, InboxRow::selectedRuleId).entrySet().stream()
        .map(entry -> new FilterOption(entry.getKey(), reviewService.ruleName(entry.getKey()), entry.getValue()))
        .sorted(Comparator.comparing(FilterOption::label))
        .toList();
  }

  private List<TagFilterGroup> tagFilterOptions(List<InboxRow> rows) {
    Map<String, Long> countByTagId =
        rows.stream()
            .flatMap(row -> row.selectedTagIds().stream())
            .collect(Collectors.groupingBy(id -> id, Collectors.counting()));
    return reviewService.allGenres().stream()
        .map(
            genre -> {
              List<FilterOption> options =
                  reviewService.activeTagsOfGenre(genre.id()).stream()
                      .filter(tag -> countByTagId.containsKey(tag.id()))
                      .map(tag -> new FilterOption(tag.id(), tag.name(), countByTagId.get(tag.id())))
                      .sorted(Comparator.comparing(FilterOption::label))
                      .toList();
              return new TagFilterGroup(genre.name(), options);
            })
        .filter(group -> !group.options().isEmpty())
        .toList();
  }

  private static Map<String, Long> countBy(List<InboxRow> rows, Function<InboxRow, String> key) {
    return rows.stream()
        .map(key)
        .filter(value -> value != null)
        .collect(Collectors.groupingBy(value -> value, Collectors.counting()));
  }

  private InboxEntry entryOf(String relativePath) {
    return findEntry(relativePath).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private Optional<InboxEntry> findEntry(String relativePath) {
    return inboxScanner.entries().stream().filter(entry -> entry.relativePath().equals(relativePath)).findFirst();
  }

  private static String stripLeadingSlash(String path) {
    return path.startsWith("/") ? path.substring(1) : path;
  }
}
