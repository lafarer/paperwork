package be.lafargue.paperwork;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Exercises backlog.md tranches 3 to 5's acceptance criteria end to end: a manually entered date
 * moves a document into the configured fallback path, slugified, with a free-name suffix on
 * collision (tranche 3); a type created from the review, then given a keyword by hand-editing
 * {@code types.yaml}, is auto-detected and included in the archived name (tranche 4); a rule
 * created from the review (the Eau SWDE example) files the current document under its own path,
 * and a later matching document is filed there automatically, without re-creating anything
 * (tranche 5); a date found in the document's own text is presented and preselected, with no
 * action needed in the review, and used as-is in the archived name (tranche 6); a tag created from
 * the review is auto-detected in a later document and resolves a rule's {@code {category}} token in
 * the archived path (tranche 7). Fixtures are generated in memory, never committed to the
 * repository.
 *
 * <p>The tests share one Spring context and {@code tempDir} (so definitions created by one are
 * still there for the next, same as a real user's inbox over time) and therefore run in the
 * tranche order below, not whatever order the JVM would otherwise pick.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ArchivingEndToEndTest {

  @TempDir static Path tempDir;

  @Autowired private MockMvc mockMvc;

  private Path inbox;
  private Path archive;

  @DynamicPropertySource
  static void fastInboxScanning(DynamicPropertyRegistry registry) {
    registry.add("paperwork.inbox", () -> tempDir.resolve("inbox").toString());
    registry.add("paperwork.archive", () -> tempDir.resolve("archive").toString());
    registry.add("paperwork.data", () -> tempDir.resolve("data").toString());
    registry.add("paperwork.inbox-scan-delay", () -> "200ms");
    registry.add("paperwork.inbox-stable-delay", () -> "300ms");
    registry.add("paperwork.definitions-scan-delay", () -> "200ms");
  }

  @BeforeEach
  void setUp() {
    inbox = tempDir.resolve("inbox");
    archive = tempDir.resolve("archive");
  }

  @Test
  @Order(1)
  void validatingMovesTheDocumentAndASecondCollidingOneGetsASuffix() throws Exception {
    writeFictitiousPdf(inbox.resolve("facture.pdf"));
    writeFictitiousPdf(inbox.resolve("autre-facture.pdf"));

    awaitUntil(
        () -> bodyOf("/inbox").contains("facture.pdf") && bodyOf("/inbox").contains("autre-facture.pdf"));

    chooseDate("facture.pdf", "2026-10-15");
    chooseDate("autre-facture.pdf", "2026-10-15");
    mockMvc.perform(post("/inbox/validate").param("relativePath", "facture.pdf")).andExpect(status().is3xxRedirection());
    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "autre-facture.pdf"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("divers/a-classer/2026-10-15.pdf"))).isTrue();
    assertThat(Files.exists(archive.resolve("divers/a-classer/2026-10-15_2.pdf"))).isTrue();
    assertThat(Files.exists(inbox.resolve("facture.pdf"))).isFalse();
    assertThat(Files.exists(inbox.resolve("autre-facture.pdf"))).isFalse();

    awaitUntil(() -> !bodyOf("/inbox").contains("facture.pdf"));
  }

  @Test
  @Order(2)
  void aTypeCreatedInTheReviewCanBeGivenAKeywordByHandAndIsThenAutoDetected() throws Exception {
    writeFictitiousPdf(inbox.resolve("premiere.pdf"));
    awaitUntil(() -> bodyOf("/inbox").contains("premiere.pdf"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "premiere.pdf").param("type", "Facture"))
        .andExpect(status().isOk());

    Path typesFile = tempDir.resolve("data/definitions/types.yaml");
    assertThat(Files.readString(typesFile)).contains("\"Facture\"", "active: true");

    Files.writeString(
        typesFile, "- id: \"facture\"\n  name: \"Facture\"\n  keywords: [\"facture\"]\n  active: true\n");

    writeFictitiousPdf(inbox.resolve("deuxieme.pdf"));
    awaitUntil(() -> bodyOf("/inbox").contains("deuxieme.pdf"));
    awaitUntil(() -> bodyOf("/inbox/preview/deuxieme.pdf").contains("value=\"Facture\""));

    chooseDate("deuxieme.pdf", "2026-10-15");
    mockMvc.perform(post("/inbox/validate").param("relativePath", "deuxieme.pdf")).andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("divers/a-classer/2026-10-15_facture.pdf"))).isTrue();
  }

  @Test
  @Order(3)
  void aRuleCreatedInTheReviewFilesMatchingDocumentsUnderItsOwnPathAutomatically() throws Exception {
    writeFictitiousPdf(inbox.resolve("facture-swde-1.pdf"), "Facture SWDE du mois de mars");
    awaitUntil(() -> bodyOf("/inbox").contains("facture-swde-1.pdf"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "facture-swde-1.pdf").param("type", "Facture"))
        .andExpect(status().isOk());

    Path typesFile = tempDir.resolve("data/definitions/types.yaml");
    Files.writeString(typesFile, "- id: \"facture\"\n  name: \"Facture\"\n  keywords: [\"facture\"]\n  active: true\n");
    // The saved type choice already shows "Facture" regardless of the keyword reload; wait for
    // the freshly detected candidate's own highlight-toggle eye instead, since createRule() below
    // re-persists whatever types the store currently holds and must not race ahead of the
    // hand-edited keyword.
    awaitUntil(() -> bodyOf("/inbox/preview/facture-swde-1.pdf").contains("data-candidate=\"Facture\""));

    mockMvc
        .perform(
            post("/rules")
                .param("name", "Eau SWDE")
                .param("typeIds", "facture")
                .param("contains", "swde")
                .param("path", "divers/eau")
                .param("forSha256", sha256Of("facture-swde-1.pdf")))
        .andExpect(status().is3xxRedirection());

    Path rulesFile = tempDir.resolve("data/definitions/rules.yaml");
    assertThat(Files.readString(rulesFile)).contains("\"Eau SWDE\"", "\"swde\"", "\"divers/eau\"");

    chooseDate("facture-swde-1.pdf", "2026-10-20");
    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "facture-swde-1.pdf"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("divers/eau/2026-10-20_facture.pdf"))).isTrue();

    writeFictitiousPdf(inbox.resolve("facture-swde-2.pdf"), "Facture SWDE compteur releve");
    awaitUntil(() -> bodyOf("/inbox").contains("facture-swde-2.pdf"));
    awaitUntil(() -> bodyOf("/inbox/preview/facture-swde-2.pdf").contains("Eau SWDE"));

    chooseDate("facture-swde-2.pdf", "2026-11-01");
    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "facture-swde-2.pdf"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("divers/eau/2026-11-01_facture.pdf"))).isTrue();
  }

  @Test
  @Order(4)
  void aDateFoundInTheDocumentIsPreselectedAndUsedInTheArchivedNameWithoutAnyChoice() throws Exception {
    writeFictitiousPdf(inbox.resolve("facture-avec-date.pdf"), "Facture Acme le 15 octobre 2026");
    awaitUntil(() -> bodyOf("/inbox").contains("facture-avec-date.pdf"));
    awaitUntil(() -> bodyOf("/inbox/preview/facture-avec-date.pdf").contains("2026-10-15"));

    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "facture-avec-date.pdf"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("divers/a-classer/2026-10-15_facture.pdf"))).isTrue();
  }

  @Test
  @Order(5)
  void aTagCreatedInTheReviewIsAutoDetectedLaterAndResolvesTheRulesCategoryToken() throws Exception {
    writeFictitiousPdf(inbox.resolve("premier-loyer.pdf"), "Facture Rue de la Paix loyer mensuel");
    awaitUntil(() -> bodyOf("/inbox").contains("premier-loyer.pdf"));
    awaitUntil(() -> bodyOf("/inbox/preview/premier-loyer.pdf").contains("value=\"Facture\""));

    String habitationId = categoryIdByName("Habitation");
    mockMvc
        .perform(
            post("/tags")
                .param("categoryId", habitationId)
                .param("name", "Rue de la Paix")
                .param("searchValues", "rue de la paix")
                .param("forSha256", sha256Of("premier-loyer.pdf")))
        .andExpect(status().is3xxRedirection());

    Path tagsFile = tempDir.resolve("data/definitions/tags.yaml");
    assertThat(Files.readString(tagsFile)).contains("\"Rue de la Paix\"", "\"" + habitationId + "\"");

    mockMvc
        .perform(
            post("/rules")
                .param("name", "Loyer Rue de la Paix")
                .param("typeIds", "facture")
                .param("contains", "paix")
                .param("path", "habitations/{habitation}")
                .param("requestedCategoryIds", habitationId)
                .param("forSha256", sha256Of("premier-loyer.pdf")))
        .andExpect(status().is3xxRedirection());

    chooseDate("premier-loyer.pdf", "2026-10-01");
    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "premier-loyer.pdf"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("habitations/rue-de-la-paix/2026-10-01_facture.pdf"))).isTrue();

    writeFictitiousPdf(inbox.resolve("deuxieme-loyer.pdf"), "Facture Rue de la Paix loyer mensuel");
    awaitUntil(() -> bodyOf("/inbox").contains("deuxieme-loyer.pdf"));
    awaitUntil(() -> bodyOf("/inbox/preview/deuxieme-loyer.pdf").contains("Loyer Rue de la Paix"));

    chooseDate("deuxieme-loyer.pdf", "2026-11-01");
    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "deuxieme-loyer.pdf"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("habitations/rue-de-la-paix/2026-11-01_facture.pdf"))).isTrue();
  }

  private void chooseDate(String relativePath, String date) throws Exception {
    mockMvc
        .perform(post("/inbox/choose-date").param("relativePath", relativePath).param("date", date))
        .andExpect(status().isOk());
  }

  /** The document's sha256, scraped from its preview page (the type/rule "+" links carry it as forSha256). */
  private String sha256Of(String relativePath) throws Exception {
    Matcher matcher = Pattern.compile("forSha256=([a-f0-9]+)").matcher(bodyOf("/inbox/preview/" + relativePath));
    if (!matcher.find()) {
      throw new AssertionError("No forSha256 found on the preview page for " + relativePath);
    }
    return matcher.group(1);
  }

  /** A seeded category's (UUID) id, scraped from the combobox options on the tag creation page. */
  private String categoryIdByName(String name) throws Exception {
    Matcher matcher = Pattern.compile("value=\"([a-zA-Z0-9-]+)\"[^>]*>" + Pattern.quote(name) + "<").matcher(bodyOf("/tags/new"));
    if (!matcher.find()) {
      throw new AssertionError("No category named " + name + " found on /tags/new");
    }
    return matcher.group(1);
  }

  private String bodyOf(String url) throws Exception {
    return mockMvc.perform(get(url)).andReturn().getResponse().getContentAsString();
  }

  private void awaitUntil(ThrowingCondition condition) throws Exception {
    for (int attempt = 0; attempt < 50; attempt++) {
      if (condition.isMet()) {
        return;
      }
      Thread.sleep(100);
    }
    throw new AssertionError("Condition not met within the bounded retry budget");
  }

  private interface ThrowingCondition {
    boolean isMet() throws Exception;
  }

  private static void writeFictitiousPdf(Path target) throws IOException {
    writeFictitiousPdf(target, "Facture fictive");
  }

  private static void writeFictitiousPdf(Path target, String text) throws IOException {
    Files.createDirectories(target.getParent());
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage();
      document.addPage(page);
      try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
        contentStream.beginText();
        contentStream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        contentStream.newLineAtOffset(50, 700);
        contentStream.showText(text);
        contentStream.endText();
      }
      document.save(target.toFile());
    }
  }
}
