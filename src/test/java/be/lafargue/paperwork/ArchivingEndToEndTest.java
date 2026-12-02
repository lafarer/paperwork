package be.lafargue.paperwork;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Exercises backlog.md tranches 3 and 4's acceptance criteria end to end: a manually entered date
 * moves a document into the configured fallback path, slugified, with a free-name suffix on
 * collision (tranche 3), and a type created from the review, then given a keyword by hand-editing
 * {@code types.yaml}, is auto-detected and included in the archived name (tranche 4). Fixtures are
 * generated in memory, never committed to the repository.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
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
  void validatingMovesTheDocumentAndASecondCollidingOneGetsASuffix() throws Exception {
    writeFictitiousPdf(inbox.resolve("facture.pdf"));
    writeFictitiousPdf(inbox.resolve("autre-facture.pdf"));

    awaitUntil(
        () -> bodyOf("/inbox").contains("facture.pdf") && bodyOf("/inbox").contains("autre-facture.pdf"));

    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "facture.pdf").param("date", "2026-10-15"))
        .andExpect(status().is3xxRedirection());
    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "autre-facture.pdf").param("date", "2026-10-15"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("divers/a-classer/2026-10-15.pdf"))).isTrue();
    assertThat(Files.exists(archive.resolve("divers/a-classer/2026-10-15_2.pdf"))).isTrue();
    assertThat(Files.exists(inbox.resolve("facture.pdf"))).isFalse();
    assertThat(Files.exists(inbox.resolve("autre-facture.pdf"))).isFalse();

    awaitUntil(() -> !bodyOf("/inbox").contains("facture.pdf"));
  }

  @Test
  void aTypeCreatedInTheReviewCanBeGivenAKeywordByHandAndIsThenAutoDetected() throws Exception {
    writeFictitiousPdf(inbox.resolve("premiere.pdf"));
    awaitUntil(() -> bodyOf("/inbox").contains("premiere.pdf"));

    mockMvc
        .perform(post("/inbox/choose-type").param("relativePath", "premiere.pdf").param("type", "Facture"))
        .andExpect(status().isOk());

    Path typesFile = tempDir.resolve("data/definitions/types.yaml");
    assertThat(Files.readString(typesFile)).contains("\"facture\"", "\"Facture\"", "actif: true");

    Files.writeString(
        typesFile, "- id: \"facture\"\n  nom: \"Facture\"\n  mots-cles: [\"facture\"]\n  actif: true\n");

    writeFictitiousPdf(inbox.resolve("deuxieme.pdf"));
    awaitUntil(() -> bodyOf("/inbox").contains("deuxieme.pdf"));
    awaitUntil(() -> bodyOf("/inbox/preview/deuxieme.pdf").contains("value=\"Facture\""));

    mockMvc
        .perform(post("/inbox/validate").param("relativePath", "deuxieme.pdf").param("date", "2026-10-15"))
        .andExpect(status().is3xxRedirection());

    assertThat(Files.exists(archive.resolve("divers/a-classer/2026-10-15_facture.pdf"))).isTrue();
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
    Files.createDirectories(target.getParent());
    try (PDDocument document = new PDDocument()) {
      PDPage page = new PDPage();
      document.addPage(page);
      try (PDPageContentStream contentStream = new PDPageContentStream(document, page)) {
        contentStream.beginText();
        contentStream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
        contentStream.newLineAtOffset(50, 700);
        contentStream.showText("Facture fictive");
        contentStream.endText();
      }
      document.save(target.toFile());
    }
  }
}
