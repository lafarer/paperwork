package be.lafargue.paperwork.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import be.lafargue.paperwork.archiving.ArchivingService;
import be.lafargue.paperwork.core.detection.GenreSelection;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.RuleCandidate;
import be.lafargue.paperwork.core.detection.TagCandidate;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.extraction.ExtractionQueue;
import be.lafargue.paperwork.inbox.InboxEntry;
import be.lafargue.paperwork.inbox.InboxFiles;
import be.lafargue.paperwork.inbox.InboxScanner;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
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
  @MockitoBean private AnalysisStore analysisStore;
  @MockitoBean private ExtractionQueue extractionQueue;
  @MockitoBean private ArchivingService archivingService;
  @MockitoBean private ReviewService reviewService;

  @BeforeEach
  void defaultProposition() {
    given(reviewService.propositionFor(anyString())).willReturn(Proposition.NONE);
    given(reviewService.activeTypeNames()).willReturn(List.of());
    given(reviewService.highlightsFor(anyString())).willReturn(List.of());
    given(reviewService.activeGenres()).willReturn(List.of());
  }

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
  void deleteImmediatelyRefreshesTheProgressCountOutOfBand() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("remaining.pdf", 1024, Instant.now(), "sha-remaining", DocumentFormat.PDF, null, false)));
    given(analysisStore.find("sha-remaining"))
        .willReturn(
            Optional.of(Analysis.extracted("sha-remaining", "remaining.pdf", ExtractedText.from(List.of()), Instant.now())));

    mockMvc
        .perform(delete("/inbox/file/facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("hx-swap-oob")))
        .andExpect(content().string(containsString("id=\"inbox-progress\"")))
        .andExpect(content().string(containsString("1 of 1 analyzed")));
  }

  @Test
  void deleteOfAMissingFileReturnsNotFound() throws Exception {
    willThrow(new NoSuchFileException("facture.pdf")).given(inboxScanner).delete("facture.pdf");

    mockMvc.perform(delete("/inbox/file/facture.pdf")).andExpect(status().isNotFound());
  }

  @Test
  void progressCountsOnlySupportedDocumentsAndOnlyExtractedAsAnalyzed() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("a.pdf", 1024, Instant.now(), "sha-a", DocumentFormat.PDF, null, false),
                new InboxEntry("b.pdf", 1024, Instant.now(), "sha-b", DocumentFormat.PDF, null, false),
                new InboxEntry("c.heic", 1024, Instant.now(), "sha-c", null, "heic", false)));
    given(analysisStore.find("sha-a"))
        .willReturn(Optional.of(Analysis.extracted("sha-a", "a.pdf", ExtractedText.from(List.of()), Instant.now())));
    given(analysisStore.find("sha-b")).willReturn(Optional.of(Analysis.waiting("sha-b", "b.pdf", Instant.now())));

    mockMvc
        .perform(get("/inbox"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("totalCount", 2L))
        .andExpect(model().attribute("analyzedCount", 1L));
  }

  @Test
  void reanalyzeTriggersTheQueueAndImmediatelyShowsTheWaitingStatus() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(inboxFiles.resolve("facture.pdf")).willReturn(Path.of("/inbox/facture.pdf"));
    given(analysisStore.find("abc123"))
        .willReturn(Optional.of(Analysis.waiting("abc123", "facture.pdf", Instant.now())));

    mockMvc
        .perform(post("/inbox/reanalyze").param("relativePath", "facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Analyzing...")))
        .andExpect(content().string(not(containsString("Re-analyze"))));

    verify(extractionQueue).reanalyze("abc123", "facture.pdf", Path.of("/inbox/facture.pdf"), DocumentFormat.PDF);
  }

  @Test
  void reanalyzeOfAnUnsupportedDocumentReturnsNotFound() throws Exception {
    given(inboxScanner.entries())
        .willReturn(List.of(new InboxEntry("photo.heic", 2048, Instant.now(), "def456", null, "heic", false)));

    mockMvc.perform(post("/inbox/reanalyze").param("relativePath", "photo.heic")).andExpect(status().isNotFound());
  }

  @Test
  void reanalyzeOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc.perform(post("/inbox/reanalyze").param("relativePath", "facture.pdf")).andExpect(status().isNotFound());
  }

  @Test
  void validateMovesTheDocumentAndRedirectsToTheInbox() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.propositionFor("abc123"))
        .willReturn(new Proposition(List.of(), null, List.of(), null, List.of(), LocalDate.of(2026, 10, 15)));

    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "facture.pdf"))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location", "/inbox"));

    verify(archivingService).validate("facture.pdf", "abc123");
  }

  @Test
  void validateWithoutADateReRendersTheReviewWithAnError() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));

    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("facture.pdf")));

    verify(archivingService, never()).validate(anyString(), anyString());
  }

  @Test
  void validateOfAnUnsupportedDocumentReturnsNotFound() throws Exception {
    given(inboxScanner.entries())
        .willReturn(List.of(new InboxEntry("photo.heic", 2048, Instant.now(), "def456", null, "heic", false)));

    mockMvc.perform(post("/inbox/validate").param("relativePath", "photo.heic")).andExpect(status().isNotFound());
  }

  @Test
  void validateOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc.perform(post("/inbox/validate").param("relativePath", "facture.pdf")).andExpect(status().isNotFound());
  }

  @Test
  void validateShowsAnErrorWhenArchivingFails() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.propositionFor("abc123"))
        .willReturn(new Proposition(List.of(), null, List.of(), null, List.of(), LocalDate.of(2026, 10, 15)));
    willThrow(new IOException("disk full")).given(archivingService).validate("facture.pdf", "abc123");

    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("facture.pdf")));
  }

  @Test
  void chooseTypeSavesTheChoiceAndRendersTheUpdatedFragment() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseType("abc123", "Facture"))
        .willReturn(new Proposition(List.of(new TypeCandidate("Facture", 1)), "Facture"));
    given(reviewService.activeTypeNames()).willReturn(List.of("Facture"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Facture"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Facture")));

    verify(reviewService).chooseType("abc123", "Facture");
  }

  @Test
  void chooseTypeOfAnUnsupportedDocumentReturnsNotFound() throws Exception {
    given(inboxScanner.entries())
        .willReturn(List.of(new InboxEntry("photo.heic", 2048, Instant.now(), "def456", null, "heic", false)));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "photo.heic").param("type", "Facture"))
        .andExpect(status().isNotFound());
  }

  @Test
  void chooseTypeOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Facture"))
        .andExpect(status().isNotFound());
  }

  @Test
  void chooseRuleSavesTheChoiceAndRendersTheUpdatedFragment() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseRule("abc123", "eau-swde"))
        .willReturn(
            new Proposition(
                List.of(), "Facture", List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", null)), "eau-swde"));

    mockMvc
        .perform(post("/inbox/choose-rule").param("relativePath", "facture.pdf").param("ruleId", "eau-swde"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Eau SWDE")));

    verify(reviewService).chooseRule("abc123", "eau-swde");
  }

  @Test
  void chooseRuleOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/choose-rule").param("relativePath", "facture.pdf").param("ruleId", "eau-swde"))
        .andExpect(status().isNotFound());
  }

  @Test
  void chooseDateSavesTheCandidateChoiceAndRendersTheUpdatedFragment() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseDate("abc123", "2026-10-15"))
        .willReturn(new Proposition(List.of(), null, List.of(), null, List.of(), LocalDate.of(2026, 10, 15)));

    mockMvc
        .perform(post("/inbox/choose-date").param("relativePath", "facture.pdf").param("date", "2026-10-15"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("2026-10-15")));

    verify(reviewService).chooseDate("abc123", "2026-10-15");
  }

  @Test
  void chooseDateFallsBackToTheManualDateWhenNoCandidateIsPicked() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseDate("abc123", "2026-11-01"))
        .willReturn(new Proposition(List.of(), null, List.of(), null, List.of(), LocalDate.of(2026, 11, 1)));

    mockMvc
        .perform(post("/inbox/choose-date").param("relativePath", "facture.pdf").param("manualDate", "2026-11-01"))
        .andExpect(status().isOk());

    verify(reviewService).chooseDate("abc123", "2026-11-01");
  }

  @Test
  void chooseDateOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/choose-date").param("relativePath", "facture.pdf").param("date", "2026-10-15"))
        .andExpect(status().isNotFound());
  }

  @Test
  void chooseTagSavesTheChoiceAndRendersTheUpdatedFragment() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseTag("abc123", "habitation", "Rue de la Paix"))
        .willReturn(
            new Proposition(
                List.of(),
                null,
                List.of(),
                null,
                List.of(),
                null,
                List.of(
                    new GenreSelection(
                        "habitation",
                        "habitation",
                        List.of(new TagCandidate("rue-de-la-paix", "Rue de la Paix")),
                        "rue-de-la-paix")),
                List.of()));

    mockMvc
        .perform(
            post("/inbox/choose-tag")
                .param("relativePath", "facture.pdf")
                .param("genreId", "habitation")
                .param("value", "Rue de la Paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")));

    verify(reviewService).chooseTag("abc123", "habitation", "Rue de la Paix");
  }

  @Test
  void chooseTagOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/choose-tag").param("relativePath", "facture.pdf").param("genreId", "habitation"))
        .andExpect(status().isNotFound());
  }

  @Test
  void createTagSavesItAndRendersTheReview() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));

    mockMvc
        .perform(
            post("/inbox/tags")
                .param("relativePath", "facture.pdf")
                .param("genreId", "habitation")
                .param("name", "Rue de la Paix")
                .param("searchValues", "rue de la paix, bruxelles"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("facture.pdf")));

    verify(reviewService).createTag("abc123", "habitation", "Rue de la Paix", "rue de la paix, bruxelles");
  }

  @Test
  void createTagShowsAnErrorWhenItFails() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    willThrow(new IllegalStateException("Unknown genre inconnu"))
        .given(reviewService)
        .createTag("abc123", "inconnu", "Rue de la Paix", "rue de la paix");

    mockMvc
        .perform(
            post("/inbox/tags")
                .param("relativePath", "facture.pdf")
                .param("genreId", "inconnu")
                .param("name", "Rue de la Paix")
                .param("searchValues", "rue de la paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Unknown genre inconnu")));
  }

  @Test
  void testRuleRendersTheTestResultFragment() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.testRule("abc123", "swde")).willReturn(new RuleTestResult(true, 2));

    mockMvc
        .perform(post("/inbox/rules/test").param("relativePath", "facture.pdf").param("contains", "swde"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("2")));
  }

  @Test
  void createRuleSavesItAndRendersTheReview() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.createRule("abc123", "Eau SWDE", "swde", "divers/eau", null, null, null, null))
        .willReturn(
            new Proposition(
                List.of(), "Facture", List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", null)), "eau-swde"));

    mockMvc
        .perform(
            post("/inbox/rules")
                .param("relativePath", "facture.pdf")
                .param("name", "Eau SWDE")
                .param("contains", "swde")
                .param("path", "divers/eau"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("facture.pdf")));
  }

  @Test
  void createRuleShowsAnErrorWhenItFails() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    willThrow(new IllegalStateException("No type selected yet"))
        .given(reviewService)
        .createRule("abc123", "Eau SWDE", "swde", "divers/eau", null, null, null, null);

    mockMvc
        .perform(
            post("/inbox/rules")
                .param("relativePath", "facture.pdf")
                .param("name", "Eau SWDE")
                .param("contains", "swde")
                .param("path", "divers/eau"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("No type selected yet")));
  }
}
