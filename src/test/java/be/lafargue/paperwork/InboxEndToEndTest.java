package be.lafargue.paperwork;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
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
 * Exercises the whole slice (acceptance criteria of backlog.md tranche 1): a document dropped in
 * the inbox shows up once stable, can be previewed, and deleting it removes it from both disk and
 * the list. Fixtures are generated in memory (PDFBox, ImageIO), never committed to the repository.
 * The PDF carries a real text layer so background extraction (tranche 2) never falls back to
 * Tesseract here. {@code @DirtiesContext} closes the context (and its extraction workers) right
 * after this class, instead of leaving them running in Spring's test context cache for the rest
 * of the suite.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InboxEndToEndTest {

  @TempDir static Path tempDir;

  @Autowired private MockMvc mockMvc;

  private Path inbox;

  @DynamicPropertySource
  static void fastInboxScanning(DynamicPropertyRegistry registry) {
    registry.add("paperwork.inbox", () -> tempDir.resolve("inbox").toString());
    registry.add("paperwork.archive", () -> tempDir.resolve("archive").toString());
    registry.add("paperwork.data", () -> tempDir.resolve("data").toString());
    registry.add("paperwork.inbox-scan-delay", () -> "200ms");
    registry.add("paperwork.inbox-stable-delay", () -> "300ms");
  }

  @BeforeEach
  void setUp() {
    inbox = tempDir.resolve("inbox");
  }

  @Test
  void aDroppedDocumentCanBeListedPreviewedAndDeleted() throws Exception {
    writeFictitiousPdf(inbox.resolve("facture.pdf"));
    writeFictitiousPng(inbox.resolve("photo.png"));

    awaitUntil(() -> bodyOf("/inbox").contains("facture.pdf") && bodyOf("/inbox").contains("photo.png"));

    mockMvc.perform(get("/inbox/preview/facture.pdf")).andExpect(status().isOk());
    mockMvc.perform(get("/inbox/file/facture.pdf")).andExpect(status().isOk());

    mockMvc.perform(delete("/inbox/file/facture.pdf")).andExpect(status().isOk());

    assertThat(Files.exists(inbox.resolve("facture.pdf"))).isFalse();
    awaitUntil(() -> !bodyOf("/inbox").contains("facture.pdf"));
    assertThat(bodyOf("/inbox")).contains("photo.png");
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

  private static void writeFictitiousPng(Path target) throws IOException {
    Files.createDirectories(target.getParent());
    BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
    ImageIO.write(image, "png", target.toFile());
  }
}
