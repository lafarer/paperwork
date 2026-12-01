package be.lafargue.paperwork.web;

import be.lafargue.paperwork.inbox.DocumentFormat;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.NoSuchFileException;
import java.util.List;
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

@Controller
public class InboxController {

  private final InboxScanner inboxScanner;
  private final InboxFiles inboxFiles;

  public InboxController(InboxScanner inboxScanner, InboxFiles inboxFiles) {
    this.inboxScanner = inboxScanner;
    this.inboxFiles = inboxFiles;
  }

  @GetMapping("/inbox")
  public String inbox(Model model) {
    model.addAttribute("rows", rows());
    return "web/inbox/list";
  }

  @GetMapping("/inbox/list")
  public String list(Model model) {
    model.addAttribute("rows", rows());
    return "web/inbox/list :: list";
  }

  @GetMapping("/inbox/preview/{*path}")
  public String preview(@PathVariable String path, Model model) {
    InboxRow row = rowOf(stripLeadingSlash(path));
    model.addAttribute("row", row);
    return "web/inbox/preview";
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
  public ResponseEntity<Void> deleteFile(@PathVariable String path) {
    return delete(stripLeadingSlash(path));
  }

  @PostMapping("/inbox/delete")
  public String deleteAndRedirect(@RequestParam String relativePath) {
    delete(relativePath);
    return "redirect:/inbox";
  }

  private ResponseEntity<Void> delete(String relativePath) {
    try {
      inboxScanner.delete(relativePath);
      return ResponseEntity.ok().build();
    } catch (NoSuchFileException e) {
      return ResponseEntity.notFound().build();
    } catch (IOException | IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, e);
    }
  }

  private List<InboxRow> rows() {
    return inboxScanner.entries().stream().map(InboxRow::of).toList();
  }

  private InboxRow rowOf(String relativePath) {
    return inboxScanner.entries().stream()
        .filter(entry -> entry.relativePath().equals(relativePath))
        .findFirst()
        .map(InboxRow::of)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
  }

  private static String stripLeadingSlash(String path) {
    return path.startsWith("/") ? path.substring(1) : path;
  }
}
