package be.lafargue.paperwork.web;

import be.lafargue.paperwork.archiving.ArchivingService;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.CategorySelection;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.RuleCandidate;
import be.lafargue.paperwork.core.detection.TagCandidate;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.extraction.ExtractionQueue;
import be.lafargue.paperwork.inbox.InboxEntry;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import jakarta.validation.Valid;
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
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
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

  @GetMapping("/")
  public String root() {
    return "redirect:/inbox";
  }

  @GetMapping("/inbox")
  public String inbox(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam(required = false, defaultValue = "table") String view,
      @RequestParam(required = false) Integer bulkSucceeded,
      @RequestParam(required = false) Integer bulkFailed,
      @RequestParam(required = false) Boolean statsReset,
      Model model) {
    addRowsAndProgress(model, status, type, rule, tags, view);
    model.addAttribute("definitionsError", reviewService.lastDefinitionsError());
    model.addAttribute("tesseractStatus", reviewService.tesseractStatus());
    model.addAttribute("bulkSucceeded", bulkSucceeded);
    model.addAttribute("bulkFailed", bulkFailed);
    model.addAttribute("statsReset", statsReset);
    return "web/inbox/list";
  }

  @PostMapping("/inbox/usage/reset-all")
  public String resetAllUsage() {
    definitionManagementService.resetAllUsage();
    return "redirect:/inbox?statsReset=true";
  }

  @PostMapping("/inbox/tesseract/recheck")
  public String recheckTesseract(Model model) {
    reviewService.recheckTesseract();
    model.addAttribute("tesseractStatus", reviewService.tesseractStatus());
    return "web/inbox/list :: tesseractBanner";
  }

  @GetMapping("/inbox/list")
  public String list(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam(required = false, defaultValue = "table") String view,
      Model model) {
    addRowsAndProgress(model, status, type, rule, tags, view);
    return "web/inbox/list :: listRefresh";
  }

  @GetMapping("/inbox/preview/{*path}")
  public String preview(@PathVariable String path, Model model) {
    InboxEntry entry = entryOf(stripLeadingSlash(path));
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    addExtractedText(model, entry);
    model.addAttribute("tesseractUnavailable", tesseractUnavailable());
    return "web/inbox/preview";
  }

  @GetMapping("/inbox/preview-refresh/{*path}")
  public String previewRefresh(@PathVariable String path, Model model) {
    InboxEntry entry = entryOf(stripLeadingSlash(path));
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    addExtractedText(model, entry);
    model.addAttribute("tesseractUnavailable", tesseractUnavailable());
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
    addTypeSelectGroups(model, proposition);
    addTypeForms(model, reviewService.selectedTypeOf(proposition).orElse(null));
    model.addAttribute("selectedTypeDetectedText", selectedTypeDetectedText(proposition, entry.sha256()));
    addRuleForms(model, proposition);
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByCategoryId", tagDisplayByCategoryId(proposition));
    model.addAttribute("tagDetectedTextByCategoryId", tagDetectedTextByCategoryId(proposition, entry.sha256()));
    model.addAttribute("otherTagsByCategoryId", otherTagsByCategoryId(proposition));
    model.addAttribute("selectedTagByCategoryId", selectedTagByCategoryId(proposition));
    model.addAttribute("categoryColorById", categoryColorById());
    model.addAttribute("requiredCategoryIds", reviewService.requiredCategoryIds(proposition));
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
    addTypeSelectGroups(model, proposition);
    addTypeForms(model, reviewService.selectedTypeOf(proposition).orElse(null));
    model.addAttribute("selectedTypeDetectedText", selectedTypeDetectedText(proposition, entry.sha256()));
    addRuleForms(model, proposition);
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByCategoryId", tagDisplayByCategoryId(proposition));
    model.addAttribute("tagDetectedTextByCategoryId", tagDetectedTextByCategoryId(proposition, entry.sha256()));
    model.addAttribute("otherTagsByCategoryId", otherTagsByCategoryId(proposition));
    model.addAttribute("selectedTagByCategoryId", selectedTagByCategoryId(proposition));
    model.addAttribute("categoryColorById", categoryColorById());
    model.addAttribute("requiredCategoryIds", reviewService.requiredCategoryIds(proposition));
    return "web/inbox/preview :: ruleChoiceResponse";
  }

  @PostMapping("/inbox/choose-rule-manual")
  public String chooseRuleManual(
      @RequestParam String relativePath, @RequestParam(required = false) String manualRuleId, Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    Proposition proposition = reviewService.chooseManualRule(entry.sha256(), manualRuleId);
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    model.addAttribute("proposition", proposition);
    addTypeSelectGroups(model, proposition);
    addTypeForms(model, reviewService.selectedTypeOf(proposition).orElse(null));
    model.addAttribute("selectedTypeDetectedText", selectedTypeDetectedText(proposition, entry.sha256()));
    addRuleForms(model, proposition);
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByCategoryId", tagDisplayByCategoryId(proposition));
    model.addAttribute("tagDetectedTextByCategoryId", tagDetectedTextByCategoryId(proposition, entry.sha256()));
    model.addAttribute("otherTagsByCategoryId", otherTagsByCategoryId(proposition));
    model.addAttribute("selectedTagByCategoryId", selectedTagByCategoryId(proposition));
    model.addAttribute("categoryColorById", categoryColorById());
    model.addAttribute("requiredCategoryIds", reviewService.requiredCategoryIds(proposition));
    return "web/inbox/preview :: ruleChoiceResponse";
  }

  /** Type-ahead for the review's rule search (the combobox's {@code search-url}) - raw {@code sl:combobox-item}s, no wrapper. */
  @GetMapping("/inbox/rules/search")
  public String searchRules(@RequestParam String relativePath, @RequestParam(required = false, defaultValue = "") String q, Model model) {
    InboxEntry entry = entryOf(relativePath);
    Proposition proposition = reviewService.propositionFor(entry.sha256());
    model.addAttribute("ruleResults", reviewService.searchRules(proposition, q));
    return "web/inbox/preview :: ruleSearchItems";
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
    addRuleForms(model, proposition);
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    return "web/inbox/preview :: dateChoiceResponse";
  }

  @PostMapping("/inbox/choose-tag")
  public String chooseTag(
      @RequestParam String relativePath, @RequestParam String categoryId, @RequestParam(required = false) String value, Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    Proposition proposition = reviewService.chooseTag(entry.sha256(), categoryId, value);
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    model.addAttribute("proposition", proposition);
    addRuleForms(model, proposition);
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByCategoryId", tagDisplayByCategoryId(proposition));
    model.addAttribute("tagDetectedTextByCategoryId", tagDetectedTextByCategoryId(proposition, entry.sha256()));
    model.addAttribute("otherTagsByCategoryId", otherTagsByCategoryId(proposition));
    model.addAttribute("selectedTagByCategoryId", selectedTagByCategoryId(proposition));
    model.addAttribute("categoryColorById", categoryColorById());
    model.addAttribute("requiredCategoryIds", reviewService.requiredCategoryIds(proposition));
    return "web/inbox/preview :: tagChoiceResponse";
  }

  @PostMapping("/inbox/validate")
  public String validate(@RequestParam String relativePath, Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    Proposition proposition = reviewService.propositionFor(entry.sha256());
    if (!proposition.canValidate()) {
      model.addAttribute("dateMissing", proposition.selectedDate() == null);
      model.addAttribute("missingCategoryNames", proposition.missingRequestedCategoryNames());
      model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
      addProposition(model, entry);
    addHighlights(model, entry);
    addExtractedText(model, entry);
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
    addExtractedText(model, entry);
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
      @RequestParam(required = false, defaultValue = "table") String view,
      Model model) {
    selectionService.toggle(relativePath, checked);
    addRowsAndProgress(model, status, type, rule, tags, view);
    return "web/inbox/list :: listRefresh";
  }

  @PostMapping("/inbox/selection/select-all")
  public String selectAll(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam(required = false, defaultValue = "table") String view,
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
    addRowsAndProgress(model, status, type, rule, tags, view);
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

  @PostMapping("/inbox/selection/reanalyze")
  public String reanalyzeSelection(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam(required = false, defaultValue = "table") String view,
      Model model) {
    for (String path : selectionService.selected()) {
      findEntry(path)
          .filter(entry -> entry.format() != null)
          .ifPresent(
              entry ->
                  extractionQueue.reanalyze(
                      entry.sha256(), entry.relativePath(), inboxFiles.resolve(entry.relativePath()), entry.format()));
    }
    addRowsAndProgress(model, status, type, rule, tags, view);
    return "web/inbox/list :: listRefresh";
  }

  @PostMapping("/inbox/selection/delete")
  public String deleteSelection(
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam(required = false, defaultValue = "table") String view,
      Model model) {
    for (String path : selectionService.selected()) {
      try {
        inboxScanner.delete(path);
      } catch (IOException | IllegalArgumentException e) {
        log.warn("Could not delete {} during the group deletion", path, e);
      }
    }
    selectionService.clear();
    addRowsAndProgress(model, status, type, rule, tags, view);
    return "web/inbox/list :: listRefresh";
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
    return new SelectionPreviewRow(relativePath, null, proposition.selectedDate() == null, proposition.missingRequestedCategoryNames());
  }

  private void addProposition(Model model, InboxEntry entry) {
    Proposition proposition = reviewService.propositionFor(entry.sha256());
    model.addAttribute("proposition", proposition);
    model.addAttribute("activeTypeNames", reviewService.activeTypeNames());
    addTypeSelectGroups(model, proposition);
    addTypeForms(model, reviewService.selectedTypeOf(proposition).orElse(null));
    model.addAttribute("selectedTypeDetectedText", selectedTypeDetectedText(proposition, entry.sha256()));
    addRuleForms(model, proposition);
    model.addAttribute("fallbackPreview", reviewService.fallbackPreview(proposition));
    model.addAttribute("tagDisplayByCategoryId", tagDisplayByCategoryId(proposition));
    model.addAttribute("tagDetectedTextByCategoryId", tagDetectedTextByCategoryId(proposition, entry.sha256()));
    model.addAttribute("otherTagsByCategoryId", otherTagsByCategoryId(proposition));
    model.addAttribute("selectedTagByCategoryId", selectedTagByCategoryId(proposition));
    model.addAttribute("categoryColorById", categoryColorById());
    model.addAttribute("requiredCategoryIds", reviewService.requiredCategoryIds(proposition));
  }

  /**
   * The selected rule, if any - its edit link (pointing at /rules/{id}/edit) needs the id, and the
   * pencil button is disabled without it - and, when it was picked by hand rather than detected
   * (the review's rule search), its own path/name preview for the "choisie manuellement" summary.
   */
  private void addRuleForms(Model model, Proposition proposition) {
    Optional<RuleCandidate> manualRuleCandidate = reviewService.manualRuleCandidate(proposition);
    model.addAttribute("selectedRuleDefinition", reviewService.selectedRuleOf(proposition).orElse(null));
    model.addAttribute("manualRuleCandidate", manualRuleCandidate.orElse(null));
    // The combobox's own "show-clear" is the review's only way to land on "no rule" (there is no
    // separate "Aucune" item among the candidates) - it must echo whichever rule is currently
    // selected, candidate or manual, for that button to even appear (Shadleaf only shows it once
    // the control has a value).
    model.addAttribute("ruleComboboxEcho", proposition.selectedRuleCandidate().or(() -> manualRuleCandidate).orElse(null));
    // The combobox's search-url is only ever hit once the user types (Shadleaf combobox.md): an
    // empty input shows whatever options were rendered server-side, so the default (most used)
    // rules must already be here for someone who doesn't remember a rule's exact name to browse.
    model.addAttribute("ruleOptions", reviewService.searchRules(proposition, ""));
  }

  /** The selected type, if any - its edit link (pointing at /types/{id}/edit) needs the id, and the pencil button is disabled without it. */
  private void addTypeForms(Model model, Type selectedType) {
    model.addAttribute("selectedTypeDefinition", selectedType);
  }

  private Map<String, String> categoryColorById() {
    return reviewService.activeCategories().stream().collect(Collectors.toMap(Category::id, Category::color));
  }

  /** The name to show in each category's tag input: the resolved tag's name, not its raw id (backlog.md tranche 10 follow-up). */
  private Map<String, String> tagDisplayByCategoryId(Proposition proposition) {
    Map<String, String> display = new HashMap<>();
    for (CategorySelection selection : proposition.tagSelections()) {
      display.put(selection.categoryId(), reviewService.tagDisplayValue(selection));
    }
    return display;
  }

  /** The text actually detected for the selected type, for its highlight-toggle tooltip - absent (no eye shown) outside a detected candidate. */
  private String selectedTypeDetectedText(Proposition proposition, String sha256) {
    return proposition.typeCandidates().stream()
        .filter(candidate -> candidate.name().equals(proposition.selectedType()))
        .findFirst()
        .map(candidate -> reviewService.detectedTextOf(sha256, candidate.positions()))
        .orElse(null);
  }

  /** Same as {@link #selectedTypeDetectedText}, per category - absent where the selected tag isn't a detected candidate. */
  private Map<String, String> tagDetectedTextByCategoryId(Proposition proposition, String sha256) {
    Map<String, String> detected = new HashMap<>();
    for (CategorySelection selection : proposition.tagSelections()) {
      selection.candidates().stream()
          .filter(candidate -> candidate.id().equals(selection.selectedValue()))
          .findFirst()
          .ifPresent(candidate -> detected.put(selection.categoryId(), reviewService.detectedTextOf(sha256, candidate.positions())));
    }
    return detected;
  }

  /** The tag actually selected for each category, for the "edit" dialog's prefill and its enabled state. */
  private Map<String, Tag> selectedTagByCategoryId(Proposition proposition) {
    Map<String, Tag> selected = new HashMap<>();
    for (CategorySelection selection : proposition.tagSelections()) {
      reviewService.selectedTagOf(selection).ifPresent(tag -> selected.put(selection.categoryId(), tag));
    }
    return selected;
  }

  /**
   * The type select's groups: those tied to the selected rule (detected or not), then the rest -
   * each name also carries a "detected" indicator regardless of its group (analyse-fonctionnelle.md
   * 5.3, 6.2). Without a selected rule, "associated with the rule" is simply empty.
   */
  private void addTypeSelectGroups(Model model, Proposition proposition) {
    Set<String> detectedTypeNames = proposition.typeCandidates().stream().map(TypeCandidate::name).collect(Collectors.toSet());
    List<String> ruleTypeNames = ruleTypeNames(reviewService.selectedRuleOf(proposition).orElse(null));
    Set<String> ruleTypeNameSet = Set.copyOf(ruleTypeNames);
    model.addAttribute("detectedTypeNames", detectedTypeNames);
    model.addAttribute("ruleTypeNames", ruleTypeNames);
    model.addAttribute("otherTypeNames", reviewService.activeTypeNames().stream().filter(name -> !ruleTypeNameSet.contains(name)).toList());
  }

  /** Active types among a rule's typeIds, empty without a selected rule. */
  private List<String> ruleTypeNames(Rule rule) {
    if (rule == null) {
      return List.of();
    }
    Set<String> typeIds = Set.copyOf(rule.typeIds());
    return reviewService.allTypes().stream().filter(Type::active).filter(type -> typeIds.contains(type.id())).map(Type::name).toList();
  }

  /** Active tags of each category not already shown as a detected candidate, for the select's "autres" group. */
  private Map<String, List<Tag>> otherTagsByCategoryId(Proposition proposition) {
    Map<String, List<Tag>> others = new HashMap<>();
    for (CategorySelection selection : proposition.tagSelections()) {
      Set<String> candidateIds = selection.candidates().stream().map(TagCandidate::id).collect(Collectors.toSet());
      others.put(
          selection.categoryId(),
          reviewService.activeTagsOfCategory(selection.categoryId()).stream().filter(tag -> !candidateIds.contains(tag.id())).toList());
    }
    return others;
  }

  private void addHighlights(Model model, InboxEntry entry) {
    List<Highlight> highlights = reviewService.highlightsFor(entry.sha256());
    model.addAttribute("highlights", highlights);
    model.addAttribute("highlightPages", highlights.stream().map(Highlight::page).distinct().sorted().toList());
  }

  private void addExtractedText(Model model, InboxEntry entry) {
    model.addAttribute("highlightedTextPages", reviewService.textHighlightsFor(entry.sha256()));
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
      @RequestParam(required = false, defaultValue = "table") String view,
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
      addExtractedText(model, entry);
      model.addAttribute("tesseractUnavailable", tesseractUnavailable());
      return "web/inbox/preview :: mainRefresh";
    }
    addRowsAndProgress(model, status, type, rule, tags, view);
    return "web/inbox/list :: listRefresh";
  }

  @PostMapping("/inbox/validate-row")
  public String validateRow(
      @RequestParam String relativePath,
      @RequestParam(required = false, defaultValue = DEFAULT_STATUS) String status,
      @RequestParam(required = false, defaultValue = "") String type,
      @RequestParam(required = false, defaultValue = "") String rule,
      @RequestParam(required = false) List<String> tags,
      @RequestParam(required = false, defaultValue = "table") String view,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    if (reviewService.propositionFor(entry.sha256()).canValidate()) {
      try {
        archivingService.validate(entry.relativePath(), entry.sha256());
      } catch (IOException e) {
        log.warn("Could not archive {}", relativePath, e);
      }
    }
    addRowsAndProgress(model, status, type, rule, tags, view);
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

  private void addRowsAndProgress(Model model, String status, String type, String rule, List<String> tags, String view) {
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
    model.addAttribute("view", "cards".equals(view) ? "cards" : "table");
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
    model.addAttribute("tesseractUnavailable", tesseractUnavailable());
    addProgress(model, rows);
  }

  /** Whether the "Ré-analyser" action should be frozen (architecture.md 7): Tesseract missing or
   * missing a configured language. Never false-positive on a mocked ReviewService in tests. */
  private boolean tesseractUnavailable() {
    var status = reviewService.tesseractStatus();
    return status != null && !status.ok();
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
    return reviewService.allCategories().stream()
        .map(
            category -> {
              List<FilterOption> options =
                  reviewService.activeTagsOfCategory(category.id()).stream()
                      .filter(tag -> countByTagId.containsKey(tag.id()))
                      .map(tag -> new FilterOption(tag.id(), tag.name(), countByTagId.get(tag.id())))
                      .sorted(Comparator.comparing(FilterOption::label))
                      .toList();
              return new TagFilterGroup(category.name(), options);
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
