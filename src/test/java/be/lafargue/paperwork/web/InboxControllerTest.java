package be.lafargue.paperwork.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import be.lafargue.paperwork.inbox.DocumentFormat;
import be.lafargue.paperwork.inbox.InboxEntry;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import java.io.ByteArrayInputStream;
import java.nio.file.NoSuchFileException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(InboxController.class)
class InboxControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockitoBean private InboxScanner inboxScanner;
  @MockitoBean private InboxFiles inboxFiles;

  @Test
  void listsSupportedUnsupportedAndDuplicateEntries() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false),
                new InboxEntry("photo.heic", 2048, Instant.now(), "def456", null, "heic", false),
                new InboxEntry("copie.pdf", 512, Instant.now(), "same-hash", DocumentFormat.PDF, null, true)));

    mockMvc
        .perform(get("/inbox"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("facture.pdf")))
        .andExpect(content().string(containsString("photo.heic")))
        .andExpect(content().string(containsString("copie.pdf")));
  }

  @Test
  void theListFragmentCanBePolled() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc.perform(get("/inbox/list")).andExpect(status().isOk());
  }

  @Test
  void previewOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc.perform(get("/inbox/preview/facture.pdf")).andExpect(status().isNotFound());
  }

  @Test
  void previewOfAKnownPdfRendersTheViewer() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));

    mockMvc
        .perform(get("/inbox/preview/facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("pdf-viewer")));
  }

  @Test
  void previewOfAnUnsupportedDocumentShowsAMessageInsteadOfRenderingIt() throws Exception {
    given(inboxScanner.entries())
        .willReturn(List.of(new InboxEntry("photo.heic", 2048, Instant.now(), "def456", null, "heic", false)));

    mockMvc
        .perform(get("/inbox/preview/photo.heic"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("heic")));
  }

  @Test
  void fileServesTheRawBytesWithTheRightContentType() throws Exception {
    given(inboxFiles.read("facture.pdf")).willReturn(new ByteArrayInputStream("contenu fictif".getBytes()));

    mockMvc
        .perform(get("/inbox/file/facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(header().string("Content-Type", "application/pdf"));
  }

  @Test
  void fileRejectsAnUnsupportedExtension() throws Exception {
    mockMvc.perform(get("/inbox/file/notes.txt")).andExpect(status().isNotFound());
  }

  @Test
  void fileOfAMissingPathReturnsNotFound() throws Exception {
    given(inboxFiles.read("missing.pdf")).willThrow(new NoSuchFileException("missing.pdf"));

    mockMvc.perform(get("/inbox/file/missing.pdf")).andExpect(status().isNotFound());
  }

  @Test
  void deleteRemovesTheFileAndReturnsOk() throws Exception {
    mockMvc.perform(delete("/inbox/file/facture.pdf")).andExpect(status().isOk());

    verify(inboxScanner).delete("facture.pdf");
  }

  @Test
  void deleteOfAMissingFileReturnsNotFound() throws Exception {
    willThrow(new NoSuchFileException("facture.pdf")).given(inboxScanner).delete("facture.pdf");

    mockMvc.perform(delete("/inbox/file/facture.pdf")).andExpect(status().isNotFound());
  }
}
