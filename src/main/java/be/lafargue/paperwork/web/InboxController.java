package be.lafargue.paperwork.web;

import be.lafargue.paperwork.archiving.ArchivingService;
import be.lafargue.paperwork.core.detection.Proposition;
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
import java.util.List;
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

  public InboxController(
      InboxScanner inboxScanner,
      InboxFiles inboxFiles,
      AnalysisStore analysisStore,
      ExtractionQueue extractionQueue,
      ArchivingService archivingService,
      ReviewService reviewService) {
    this.inboxScanner = inboxScanner;
    this.inboxFiles = inboxFiles;
    this.analysisStore = analysisStore;
    this.extractionQueue = extractionQueue;
    this.archivingService = archivingService;
    this.reviewService = reviewService;
  }

  @GetMapping("/inbox")
  public String inbox(Model model) {
    addRowsAndProgress(model);
    model.addAttribute("definitionsError", reviewService.lastDefinitionsError());
    return "web/inbox/list";
  }

  @GetMapping("/inbox/list")
  public String list(Model model) {
    addRowsAndProgress(model);
    return "web/inbox/list :: list";
  }

  @GetMapping("/inbox/preview/{*path}")
  public String preview(@PathVariable String path, Model model) {
    InboxEntry entry = entryOf(stripLeadingSlash(path));
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProposition(model, entry);
    addHighlights(model, entry);
    return "web/inbox/preview";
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
    return "web/inbox/preview :: typeChoice";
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
    return "web/inbox/preview :: ruleChoice";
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
    return "web/inbox/preview :: dateChoice";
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
    return "web/inbox/preview :: tagChoice";
  }

  @PostMapping("/inbox/tags")
  public String createTag(
      @RequestParam String relativePath,
      @RequestParam String genreId,
      @RequestParam String name,
      @RequestParam String searchValues,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      reviewService.createTag(entry.sha256(), genreId, name, searchValues);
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

  @PostMapping("/inbox/rules/test")
  public String testRule(@RequestParam String relativePath, @RequestParam String contains, Model model) {
    InboxEntry entry = entryOf(relativePath);
    model.addAttribute("ruleTest", reviewService.testRule(entry.sha256(), contains));
    return "web/inbox/preview :: ruleTestResult";
  }

  @PostMapping("/inbox/rules")
  public String createRule(
      @RequestParam String relativePath,
      @RequestParam String name,
      @RequestParam String contains,
      @RequestParam String path,
      @RequestParam(required = false) String fileName,
      @RequestParam(required = false) String dateLabel,
      @RequestParam(required = false) List<String> preciseTagIds,
      @RequestParam(required = false) String requestedGenres,
      Model model) {
    InboxEntry entry = entryOf(relativePath);
    try {
      reviewService.createRule(entry.sha256(), name, contains, path, fileName, dateLabel, preciseTagIds, requestedGenres);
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

  private void addProposition(Model model, InboxEntry entry) {
    model.addAttribute("proposition", reviewService.propositionFor(entry.sha256()));
    model.addAttribute("activeTypeNames", reviewService.activeTypeNames());
  }

  private void addHighlights(Model model, InboxEntry entry) {
    List<Highlight> highlights = reviewService.highlightsFor(entry.sha256());
    model.addAttribute("highlights", highlights);
    model.addAttribute("highlightPages", highlights.stream().map(Highlight::page).distinct().sorted().toList());
    model.addAttribute("activeGenres", reviewService.activeGenres());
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
  public String reanalyze(@RequestParam String relativePath, Model model) {
    InboxEntry entry = entryOf(relativePath);
    if (entry.format() == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    extractionQueue.reanalyze(entry.sha256(), entry.relativePath(), inboxFiles.resolve(entry.relativePath()), entry.format());
    model.addAttribute("row", InboxRow.of(entry, analysisStore.find(entry.sha256())));
    addProgress(model);
    return "web/inbox/status :: reanalyzeResponse";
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

  private void addRowsAndProgress(Model model) {
    List<InboxRow> rows = rows();
    model.addAttribute("rows", rows);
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
    return inboxScanner.entries().stream()
        .map(entry -> InboxRow.of(entry, analysisStore.find(entry.sha256())))
        .toList();
  }

  private InboxEntry entryOf(String relativePath) {
    return inboxScanner.entries().stream()
        .filter(entry -> entry.relativePath().equals(relativePath))
        .findFirst()
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private static String stripLeadingSlash(String path) {
    return path.startsWith("/") ? path.substring(1) : path;
  }
}
