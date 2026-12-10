package be.lafargue.paperwork;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * A real embedded server is required here, not MockMvc: the servlet container's forward to
 * /error only happens on an actual dispatch, which is exactly what rendered the default
 * "Whitelabel Error Page" before error.html / error/404.html existed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ErrorPageTest {

  @TempDir static Path tempDir;

  @LocalServerPort private int port;

  private final HttpClient httpClient = HttpClient.newHttpClient();

  @DynamicPropertySource
  static void paperworkFolders(DynamicPropertyRegistry registry) {
    registry.add("paperwork.inbox", () -> tempDir.resolve("inbox").toString());
    registry.add("paperwork.archive", () -> tempDir.resolve("archive").toString());
    registry.add("paperwork.data", () -> tempDir.resolve("data").toString());
  }

  @Test
  void aMissingDocumentShowsAFriendlyPageInsteadOfTheWhitelabelError() throws IOException, InterruptedException {
    HttpRequest request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/inbox/preview/does-not-exist.pdf"))
            .header("Accept", "text/html")
            .GET()
            .build();

    HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

    assertThat(response.statusCode()).isEqualTo(404);
    assertThat(response.body()).contains("Document introuvable");
    assertThat(response.body()).doesNotContain("Whitelabel", "ResponseStatusException");
  }
}
