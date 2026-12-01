package be.lafargue.paperwork;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import be.lafargue.paperwork.extraction.TextExtractor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Exercises the whole slice (acceptance criteria of backlog.md tranche 2): a document dropped in
 * the inbox moves from "waiting" to "extracted", with the overall progress shown, and a
 * re-analysis can be triggered. {@link TextExtractor} is mocked with an artificial delay so the
 * WAITING state can be observed reliably before EXTRACTED replaces it, without depending on
 * PDFBox/Tesseract timing.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ExtractionEndToEndTest {

  private static final ExtractedText FIXED_TEXT =
      ExtractedText.from(List.of(new Page(1, List.of(new Word("facture", new Rectangle(0, 0, 0.1, 0.1))))));

  @TempDir static Path tempDir;

  @Autowired private MockMvc mockMvc;

  @MockitoBean private TextExtractor textExtractor;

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
  void setUp() throws Exception {
    inbox = tempDir.resolve("inbox");
    given(textExtractor.extract(any(), any()))
        .willAnswer(
            invocation -> {
              Thread.sleep(500);
              return FIXED_TEXT;
            });
  }

  @Test
  void aDroppedDocumentMovesFromWaitingToExtractedAndCanBeReanalyzed() throws Exception {
    writeFictitiousPdf(inbox.resolve("facture.pdf"));

    awaitUntil(() -> bodyOf("/inbox").contains("Analyzing..."));
    assertThat(bodyOf("/inbox")).contains("0 of 1 analyzed");

    awaitUntil(() -> bodyOf("/inbox").contains("Extracted"));
    assertThat(bodyOf("/inbox")).contains("1 of 1 analyzed");

    mockMvc
        .perform(post("/inbox/reanalyze").param("relativePath", "facture.pdf"))
        .andExpect(status().isOk())
        .andExpect(content().string(org.hamcrest.Matchers.containsString("Analyzing...")));

    assertThat(bodyOf("/inbox")).contains("0 of 1 analyzed");

    awaitUntil(() -> bodyOf("/inbox").contains("Extracted"));
    assertThat(bodyOf("/inbox")).contains("1 of 1 analyzed");
  }

  private String bodyOf(String url) throws Exception {
    return mockMvc.perform(get(url)).andReturn().getResponse().getContentAsString();
  }

  private void awaitUntil(ThrowingCondition condition) throws Exception {
    for (int attempt = 0; attempt < 100; attempt++) {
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
      document.addPage(new PDPage());
      document.save(target.toFile());
    }
  }
}
