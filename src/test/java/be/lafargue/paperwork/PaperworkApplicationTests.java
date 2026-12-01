package be.lafargue.paperwork;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class PaperworkApplicationTests {

  @TempDir static Path tempDir;

  // Keep tests off the developer's real inbox folder.
  @DynamicPropertySource
  static void paperworkFolders(DynamicPropertyRegistry registry) {
    registry.add("paperwork.inbox", () -> tempDir.resolve("inbox").toString());
    registry.add("paperwork.archive", () -> tempDir.resolve("archive").toString());
    registry.add("paperwork.data", () -> tempDir.resolve("data").toString());
  }

  @Test
  void contextLoads() {}
}
