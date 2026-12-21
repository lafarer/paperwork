package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import be.lafargue.paperwork.archiving.ArchivingService;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.CategorySelection;
import be.lafargue.paperwork.core.detection.KeywordMatch;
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
  @MockitoBean private SelectionService selectionService;
  @MockitoBean private DefinitionManagementService definitionManagementService;

  @BeforeEach
  void defaultProposition() {
    given(reviewService.propositionFor(anyString())).willReturn(Proposition.NONE);
    given(reviewService.activeTypeNames()).willReturn(List.of());
    given(reviewService.highlightsFor(anyString())).willReturn(List.of());
    given(reviewService.activeCategories()).willReturn(List.of());
    given(reviewService.retainedTagIds(any())).willReturn(java.util.Set.of());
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
  void filterReadyKeepsOnlyReadyDocuments() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("ready.pdf", 1024, Instant.now(), "sha-ready", DocumentFormat.PDF, null, false),
                new InboxEntry("notready.pdf", 1024, Instant.now(), "sha-notready", DocumentFormat.PDF, null, false)));
    given(reviewService.propositionFor("sha-ready"))
        .willReturn(
            new Proposition(
                List.of(),
                "Facture",
                List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", null)),
                "eau-swde",
                List.of(),
                LocalDate.of(2026, 10, 15)));

    mockMvc
        .perform(get("/inbox").param("status", "ready"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("ready.pdf")))
        .andExpect(content().string(not(containsString("notready.pdf"))));
  }

  @Test
  void filterByRuleKeepsOnlyThatRulesDocuments() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("swde.pdf", 1024, Instant.now(), "sha-swde", DocumentFormat.PDF, null, false),
                new InboxEntry("engie.pdf", 1024, Instant.now(), "sha-engie", DocumentFormat.PDF, null, false)));
    given(reviewService.propositionFor("sha-swde"))
        .willReturn(
            new Proposition(
                List.of(),
                "Facture",
                List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", null)),
                "eau-swde",
                List.of(),
                LocalDate.of(2026, 10, 15)));
    given(reviewService.propositionFor("sha-engie"))
        .willReturn(
            new Proposition(
                List.of(),
                "Facture",
                List.of(new RuleCandidate("engie", "Electricite Engie", "habitations/energie/engie", null)),
                "engie",
                List.of(),
                LocalDate.of(2026, 10, 15)));
    given(reviewService.ruleName("eau-swde")).willReturn("Eau SWDE");
    given(reviewService.ruleName("engie")).willReturn("Electricite Engie");

    mockMvc
        .perform(get("/inbox").param("rule", "eau-swde"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("swde.pdf")))
        .andExpect(content().string(not(containsString("engie.pdf"))));
  }

  @Test
  void filterByTypeKeepsOnlyThatTypesDocuments() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("facture.pdf", 1024, Instant.now(), "sha-facture", DocumentFormat.PDF, null, false),
                new InboxEntry("fiche.pdf", 1024, Instant.now(), "sha-fiche", DocumentFormat.PDF, null, false)));
    given(reviewService.propositionFor("sha-facture")).willReturn(new Proposition(List.of(), "Facture"));
    given(reviewService.propositionFor("sha-fiche")).willReturn(new Proposition(List.of(), "Fiche de paie"));

    mockMvc
        .perform(get("/inbox").param("type", "Facture"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("facture.pdf")))
        .andExpect(content().string(not(containsString("fiche.pdf"))));
  }

  @Test
  void filterUnsupportedKeepsOnlyUnsupportedDocuments() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("facture.pdf", 1024, Instant.now(), "sha-facture", DocumentFormat.PDF, null, false),
                new InboxEntry("photo.heic", 2048, Instant.now(), "sha-heic", null, "heic", false)));

    mockMvc
        .perform(get("/inbox").param("status", "unsupported"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("photo.heic")))
        .andExpect(content().string(not(containsString("facture.pdf"))));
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
  void previewRendersTheHighlightedExtractedTextSegments() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.textHighlightsFor("abc123"))
        .willReturn(
            List.of(new HighlightedPageText(1, List.of(new TextSegment("Facture", "type"), new TextSegment(" du mois", null)))));

    mockMvc
        .perform(get("/inbox/preview/facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("highlight-text highlight-type")))
        .andExpect(content().string(containsString("du mois")));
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
        .andExpect(content().string(containsString("1 sur 1 analysés")));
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
        .andExpect(content().string(containsString("En cours d")))
        .andExpect(content().string(containsString("Ré-analyser")))
        .andExpect(content().string(containsString("disabled=\"disabled\"")));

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
        .willReturn(new Proposition(List.of(new TypeCandidate("Facture", List.of(new KeywordMatch("facture", List.of())))), "Facture"));
    given(reviewService.activeTypeNames()).willReturn(List.of("Facture"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Facture"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Facture")));

    verify(reviewService).chooseType("abc123", "Facture");
  }

  @Test
  void chooseTypeRendersTheHighlightToggleEyeForTheDetectedCandidate() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseType("abc123", "Facture"))
        .willReturn(new Proposition(List.of(new TypeCandidate("Facture", List.of(new KeywordMatch("facture", List.of())))), "Facture"));
    given(reviewService.activeTypeNames()).willReturn(List.of("Facture"));
    given(reviewService.detectedTextOf(eq("abc123"), any())).willReturn("Facture");

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Facture"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-kind=\"type\"")))
        .andExpect(content().string(containsString("data-candidate=\"Facture\"")));
  }

  @Test
  void chooseTypeRendersNoEyeWhenTheSelectedTypeIsNotADetectedCandidate() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseType("abc123", "Autre")).willReturn(new Proposition(List.of(), "Autre"));
    given(reviewService.activeTypeNames()).willReturn(List.of("Autre"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Autre"))
        .andExpect(status().isOk())
        .andExpect(content().string(not(containsString("data-kind=\"type\""))));
  }

  @Test
  void chooseTypeGroupsOptionsByWhetherTheSelectedRuleCitesThemAndMarksDetectedOnes() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseType("abc123", "Avis"))
        .willReturn(
            new Proposition(
                List.of(new TypeCandidate("Avis", List.of(new KeywordMatch("avis", List.of())))),
                "Avis",
                List.of(),
                "eau-swde",
                List.of(),
                null));
    given(reviewService.activeTypeNames()).willReturn(List.of("Facture", "Avis"));
    given(reviewService.allTypes())
        .willReturn(
            List.of(
                new Type("facture-id", "Facture", List.of("facture"), true),
                new Type("avis-id", "Avis", List.of("avis"), true)));
    given(reviewService.selectedRuleOf(any()))
        .willReturn(Optional.of(new Rule("eau-swde", "Eau SWDE", List.of("facture-id"), null, "divers/eau", null, true)));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Avis"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Associés à la règle")))
        .andExpect(content().string(containsString("Facture")))
        .andExpect(content().string(containsString("Avis")));
  }

  @Test
  void chooseTypeWithNoSelectedRuleShowsEveryActiveTypeUnderOthers() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseType("abc123", "Facture")).willReturn(new Proposition(List.of(), "Facture"));
    given(reviewService.activeTypeNames()).willReturn(List.of("Facture", "Avis"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Facture"))
        .andExpect(status().isOk())
        .andExpect(content().string(not(containsString("Associés à la règle"))))
        .andExpect(content().string(containsString("Autres")));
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
  void choosingARuleAlsoRefreshesTheTypeSectionOutOfBandWithTheRulesOwnTypesGrouped() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseRule("abc123", "eau-swde"))
        .willReturn(
            new Proposition(
                List.of(), "Facture", List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", null)), "eau-swde"));
    given(reviewService.activeTypeNames()).willReturn(List.of("Facture", "Avis"));
    given(reviewService.allTypes())
        .willReturn(
            List.of(
                new Type("facture-id", "Facture", List.of("facture"), true),
                new Type("avis-id", "Avis", List.of("avis"), true)));
    given(reviewService.selectedRuleOf(any()))
        .willReturn(Optional.of(new Rule("eau-swde", "Eau SWDE", List.of("facture-id"), null, "divers/eau", null, true)));

    mockMvc
        .perform(post("/inbox/choose-rule").param("relativePath", "facture.pdf").param("ruleId", "eau-swde"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("id=\"type-section\"")))
        .andExpect(content().string(containsString("hx-swap-oob")))
        .andExpect(content().string(containsString("Associés à la règle")));
  }

  @Test
  void chooseRuleOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/choose-rule").param("relativePath", "facture.pdf").param("ruleId", "eau-swde"))
        .andExpect(status().isNotFound());
  }

  @Test
  void chooseRuleManualSavesTheChoiceAndRendersTheUpdatedFragment() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseManualRule("abc123", "autre"))
        .willReturn(new Proposition(List.of(), "Facture", List.of(), "autre"));
    given(reviewService.manualRuleCandidate(any()))
        .willReturn(Optional.of(new RuleCandidate("autre", "Autre règle", "divers/autre", "2026-10-15_facture")));

    mockMvc
        .perform(post("/inbox/choose-rule-manual").param("relativePath", "facture.pdf").param("manualRuleId", "autre"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Autre règle")));

    verify(reviewService).chooseManualRule("abc123", "autre");
  }

  @Test
  void chooseRuleManualOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/choose-rule-manual").param("relativePath", "facture.pdf").param("manualRuleId", "autre"))
        .andExpect(status().isNotFound());
  }

  @Test
  void searchRulesRendersTheComboboxItemsFragment() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.searchRules(any(), eq("eau")))
        .willReturn(List.of(new RuleCandidate("eau-vmw", "Eau VMW", "divers/eau-vmw", null)));

    mockMvc
        .perform(get("/inbox/rules/search").param("relativePath", "facture.pdf").param("q", "eau"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Eau VMW")));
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
  void choosingADateAlsoRefreshesTheRuleSectionOutOfBandWithTheDateResolvedInItsPreview() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseDate("abc123", "2026-10-15"))
        .willReturn(
            new Proposition(
                List.of(),
                "Facture",
                List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau/2026", "2026-10-15_eau")),
                "eau-swde",
                List.of(),
                LocalDate.of(2026, 10, 15)));

    mockMvc
        .perform(post("/inbox/choose-date").param("relativePath", "facture.pdf").param("date", "2026-10-15"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("hx-swap-oob")))
        .andExpect(content().string(containsString("divers/eau/2026")))
        .andExpect(content().string(containsString("2026-10-15_eau")));
  }

  @Test
  void choosingATagAlsoRefreshesTheRuleSectionOutOfBand() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseTag("abc123", "habitation", "Rue de la Paix"))
        .willReturn(
            new Proposition(
                List.of(),
                "Facture",
                List.of(new RuleCandidate("rue-de-la-paix", "Rue de la Paix", "habitations/rue-de-la-paix", null)),
                "rue-de-la-paix",
                List.of(),
                null));

    mockMvc
        .perform(
            post("/inbox/choose-tag")
                .param("relativePath", "facture.pdf")
                .param("categoryId", "habitation")
                .param("value", "Rue de la Paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("hx-swap-oob")))
        .andExpect(content().string(containsString("habitations/rue-de-la-paix")));
  }

  @Test
  void choosingATypeAlsoRefreshesTheRuleSectionOutOfBand() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseType("abc123", "Facture"))
        .willReturn(
            new Proposition(
                List.of(new TypeCandidate("Facture", List.of(new KeywordMatch("facture", List.of())))),
                "Facture",
                List.of(new RuleCandidate("eau-swde", "Eau SWDE", "divers/eau", null)),
                "eau-swde"));
    given(reviewService.activeTypeNames()).willReturn(List.of("Facture"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture.pdf").param("type", "Facture"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("hx-swap-oob")))
        .andExpect(content().string(containsString("Eau SWDE")));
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
                    new CategorySelection(
                        "habitation",
                        "habitation",
                        List.of(new TagCandidate("rue-de-la-paix", "Rue de la Paix")),
                        "rue-de-la-paix")),
                List.of(),
                List.of()));

    mockMvc
        .perform(
            post("/inbox/choose-tag")
                .param("relativePath", "facture.pdf")
                .param("categoryId", "habitation")
                .param("value", "Rue de la Paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")));

    verify(reviewService).chooseTag("abc123", "habitation", "Rue de la Paix");
  }

  @Test
  void chooseTagRendersTheHighlightToggleEyeForTheDetectedCandidate() throws Exception {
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
                    new CategorySelection(
                        "habitation",
                        "habitation",
                        List.of(new TagCandidate("rue-de-la-paix", "Rue de la Paix")),
                        "rue-de-la-paix")),
                List.of(),
                List.of()));
    given(reviewService.detectedTextOf(eq("abc123"), any())).willReturn("Rue de la Paix");
    given(reviewService.activeCategories()).willReturn(List.of());

    mockMvc
        .perform(
            post("/inbox/choose-tag")
                .param("relativePath", "facture.pdf")
                .param("categoryId", "habitation")
                .param("value", "Rue de la Paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("data-kind=\"tag\"")))
        .andExpect(content().string(containsString("data-candidate=\"rue-de-la-paix\"")));
  }

  @Test
  void chooseTagRendersNoEyeForFreeTextNotMatchingAnyDetectedCandidate() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "abc123", DocumentFormat.PDF, null, false)));
    given(reviewService.chooseTag("abc123", "habitation", "Une maison"))
        .willReturn(
            new Proposition(
                List.of(),
                null,
                List.of(),
                null,
                List.of(),
                null,
                List.of(new CategorySelection("habitation", "habitation", List.of(), "Une maison")),
                List.of(),
                List.of()));
    given(reviewService.activeCategories()).willReturn(List.of());

    mockMvc
        .perform(
            post("/inbox/choose-tag")
                .param("relativePath", "facture.pdf")
                .param("categoryId", "habitation")
                .param("value", "Une maison"))
        .andExpect(status().isOk())
        .andExpect(content().string(not(containsString("data-kind=\"tag\""))));
  }

  @Test
  void chooseTagOfAnUnknownPathReturnsNotFound() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/choose-tag").param("relativePath", "facture.pdf").param("categoryId", "habitation"))
        .andExpect(status().isNotFound());
  }

  @Test
  void toggleSelectionSavesTheCheckedStateAndRendersTheSelectionBar() throws Exception {
    given(selectionService.size()).willReturn(1);

    mockMvc
        .perform(post("/inbox/selection/toggle").param("relativePath", "facture.pdf").param("checked", "true"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("1")));

    verify(selectionService).toggle("facture.pdf", true);
  }

  @Test
  void selectAllSelectsEveryVisibleSupportedDocument() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("facture.pdf", 1024, Instant.now(), "sha-facture", DocumentFormat.PDF, null, false),
                new InboxEntry("photo.heic", 2048, Instant.now(), "sha-heic", null, "heic", false)));

    mockMvc
        .perform(post("/inbox/selection/select-all").param("status", "all").param("checked", "true"))
        .andExpect(status().isOk());

    verify(selectionService).selectAll(List.of("facture.pdf"));
  }

  @Test
  void selectAllOffDeselectsEveryVisibleSupportedDocument() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "sha-facture", DocumentFormat.PDF, null, false)));

    mockMvc
        .perform(post("/inbox/selection/select-all").param("status", "all").param("checked", "false"))
        .andExpect(status().isOk());

    verify(selectionService).deselectAll(List.of("facture.pdf"));
  }

  @Test
  void selectionPreviewShowsTheArchivePathForACompleteDocument() throws Exception {
    given(selectionService.selected()).willReturn(List.of("facture.pdf"));
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "sha-facture", DocumentFormat.PDF, null, false)));
    given(archivingService.preview("facture.pdf", "sha-facture")).willReturn(Optional.of("divers/a-classer/2026-10-15.pdf"));

    mockMvc
        .perform(get("/inbox/selection"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("divers/a-classer/2026-10-15.pdf")));
  }

  @Test
  void selectionPreviewExcludesADocumentMissingItsDate() throws Exception {
    given(selectionService.selected()).willReturn(List.of("facture.pdf"));
    given(inboxScanner.entries())
        .willReturn(
            List.of(new InboxEntry("facture.pdf", 1024, Instant.now(), "sha-facture", DocumentFormat.PDF, null, false)));
    given(archivingService.preview("facture.pdf", "sha-facture")).willReturn(Optional.empty());
    given(reviewService.propositionFor("sha-facture")).willReturn(Proposition.NONE);

    mockMvc
        .perform(get("/inbox/selection"))
        .andExpect(status().isOk())
        .andExpect(model().attribute("completeCount", 0L));
  }

  @Test
  void confirmSelectionValidatesEachDocumentAndClearsTheSelection() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("a.pdf", 1024, Instant.now(), "sha-a", DocumentFormat.PDF, null, false),
                new InboxEntry("b.pdf", 1024, Instant.now(), "sha-b", DocumentFormat.PDF, null, false)));

    mockMvc
        .perform(post("/inbox/selection/confirm").param("relativePath", "a.pdf", "b.pdf"))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location", "/inbox?bulkSucceeded=2&bulkFailed=0"));

    verify(archivingService).validate("a.pdf", "sha-a");
    verify(archivingService).validate("b.pdf", "sha-b");
    verify(selectionService).clear();
  }

  @Test
  void confirmSelectionCountsAFailureWithoutStoppingTheOthers() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("a.pdf", 1024, Instant.now(), "sha-a", DocumentFormat.PDF, null, false),
                new InboxEntry("b.pdf", 1024, Instant.now(), "sha-b", DocumentFormat.PDF, null, false)));
    willThrow(new IOException("disk full")).given(archivingService).validate("a.pdf", "sha-a");

    mockMvc
        .perform(post("/inbox/selection/confirm").param("relativePath", "a.pdf", "b.pdf"))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location", "/inbox?bulkSucceeded=1&bulkFailed=1"));

    verify(archivingService).validate("b.pdf", "sha-b");
  }

  @Test
  void matchesFiltersDefaultsToAllWhenBlankOrUnknown() {
    assertThat(InboxController.matchesFilters(row(false, null, null), null, "", "", null)).isTrue();
    assertThat(InboxController.matchesFilters(row(false, null, null), "all", "", "", null)).isTrue();
  }

  @Test
  void matchesFiltersStatusReadyOnlyKeepsReadyRows() {
    assertThat(InboxController.matchesFilters(row(true, null, null), "ready", "", "", null)).isTrue();
    assertThat(InboxController.matchesFilters(row(false, null, null), "ready", "", "", null)).isFalse();
  }

  @Test
  void matchesFiltersRuleComparesTheSelectedRuleId() {
    assertThat(InboxController.matchesFilters(row(false, null, "eau-swde"), "all", "", "eau-swde", null))
        .isTrue();
    assertThat(InboxController.matchesFilters(row(false, null, "engie"), "all", "", "eau-swde", null))
        .isFalse();
  }

  @Test
  void matchesFiltersTypeComparesTheSelectedType() {
    assertThat(InboxController.matchesFilters(row(false, "Facture", null), "all", "Facture", "", null))
        .isTrue();
    assertThat(InboxController.matchesFilters(row(false, "Fiche de paie", null), "all", "Facture", "", null))
        .isFalse();
  }

  @Test
  void matchesFiltersTagChecksTheRetainedTagIds() {
    assertThat(InboxController.matchesFilters(rowWithTags(List.of("rue-de-la-paix")), "all", "", "", List.of("rue-de-la-paix")))
        .isTrue();
    assertThat(InboxController.matchesFilters(rowWithTags(List.of("avenue-louise")), "all", "", "", List.of("rue-de-la-paix")))
        .isFalse();
  }

  @Test
  void matchesFiltersCombinesEveryActiveCriterionWithAnd() {
    assertThat(InboxController.matchesFilters(row(true, "Facture", null), "ready", "Facture", "", null)).isTrue();
    assertThat(InboxController.matchesFilters(row(true, "Fiche de paie", null), "ready", "Facture", "", null)).isFalse();
    assertThat(InboxController.matchesFilters(row(false, "Facture", null), "ready", "Facture", "", null)).isFalse();
  }

  @Test
  void filterByTagKeepsOnlyDocumentsWhereThatTagIsRetained() throws Exception {
    given(inboxScanner.entries())
        .willReturn(
            List.of(
                new InboxEntry("rue.pdf", 1024, Instant.now(), "sha-rue", DocumentFormat.PDF, null, false),
                new InboxEntry("avenue.pdf", 1024, Instant.now(), "sha-avenue", DocumentFormat.PDF, null, false)));
    Proposition ruePropositon =
        new Proposition(
            List.of(),
            null,
            List.of(),
            null,
            List.of(),
            null,
            List.of(
                new CategorySelection(
                    "habitation", "habitation", List.of(new TagCandidate("rue-de-la-paix", "Rue de la Paix")), "rue-de-la-paix")),
            List.of(),
            List.of());
    given(reviewService.propositionFor("sha-rue")).willReturn(ruePropositon);
    given(reviewService.propositionFor("sha-avenue")).willReturn(Proposition.NONE);
    given(reviewService.retainedTagIds(ruePropositon)).willReturn(java.util.Set.of("rue-de-la-paix"));

    mockMvc
        .perform(get("/inbox").param("tags", "rue-de-la-paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("rue.pdf")))
        .andExpect(content().string(not(containsString("avenue.pdf"))));
  }

  @Test
  void resetAllUsageResetsEveryDefinitionAndRedirectsToTheInbox() throws Exception {
    given(inboxScanner.entries()).willReturn(List.of());

    mockMvc
        .perform(post("/inbox/usage/reset-all"))
        .andExpect(status().is3xxRedirection())
        .andExpect(header().string("Location", "/inbox?statsReset=true"));

    verify(definitionManagementService).resetAllUsage();
  }

  private static InboxRow row(boolean ready, String selectedType, String selectedRuleId) {
    return rowWithTags(List.of(), ready, selectedType, selectedRuleId);
  }

  private static InboxRow rowWithTags(List<String> selectedTagIds) {
    return rowWithTags(selectedTagIds, false, null, null);
  }

  private static InboxRow rowWithTags(List<String> selectedTagIds, boolean ready, String selectedType, String selectedRuleId) {
    return new InboxRow(
        "facture.pdf",
        "abc123",
        "facture.pdf",
        1024,
        DocumentFormat.PDF,
        null,
        false,
        null,
        null,
        selectedType,
        selectedRuleId,
        selectedTagIds,
        ready,
        ready,
        List.of(),
        List.of(),
        null,
        List.of(),
        false);
  }
}
