package be.lafargue.paperwork.storage;

import be.lafargue.paperwork.config.PaperworkProperties;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * JSON adapter for {@link AnalysisStore}, one file per document under {@code
 * PAPERWORK_DATA/analyses/<sha256>.json} (architecture.md 6.2, 8). Each save writes a temporary
 * file in the same folder, then atomically renames it over the target: no two writers ever touch
 * the same file concurrently, since a given fingerprint is only ever processed by one worker at a
 * time (architecture.md D8). {@code FAIL_ON_NULL_FOR_PRIMITIVES} is disabled so a record gaining a
 * new primitive field (e.g. {@code UserChoices.ruleExplicitlyCleared}) still reads an analysis
 * written before that field existed - it defaults to {@code false}/{@code 0} instead of failing
 * the whole scan (as every analysis for one install shares the same version, a missing field is
 * never ambiguous between "absent" and "explicitly zero").
 */
@Component
public class JsonAnalysisStore implements AnalysisStore {

  private final Path root;
  private final JsonMapper mapper =
      JsonMapper.builder()
          .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
          .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .build();

  public JsonAnalysisStore(PaperworkProperties properties) {
    this.root = Path.of(properties.data()).resolve("analyses");
  }

  @PostConstruct
  void ensureRootExists() throws IOException {
    Files.createDirectories(root);
  }

  @Override
  public Optional<Analysis> find(String sha256) {
    Path file = fileOf(sha256);
    return Files.isRegularFile(file) ? Optional.of(read(file)) : Optional.empty();
  }

  @Override
  public List<Analysis> findAll() {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    try (Stream<Path> files = Files.list(root)) {
      return files.filter(path -> path.toString().endsWith(".json")).map(this::read).toList();
    } catch (IOException e) {
      throw new UncheckedIOException("Could not list the analyses folder " + root, e);
    }
  }

  @Override
  public void save(Analysis analysis) {
    try {
      Path tmp = Files.createTempFile(root, analysis.sha256(), ".json.tmp");
      try {
        mapper.writeValue(tmp.toFile(), analysis);
        Files.move(
            tmp, fileOf(analysis.sha256()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(tmp);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Could not save the analysis of " + analysis.sha256(), e);
    }
  }

  @Override
  public void delete(String sha256) {
    try {
      Files.deleteIfExists(fileOf(sha256));
    } catch (IOException e) {
      throw new UncheckedIOException("Could not delete the analysis of " + sha256, e);
    }
  }

  private Analysis read(Path file) {
    return mapper.readValue(file.toFile(), Analysis.class);
  }

  private Path fileOf(String sha256) {
    return root.resolve(sha256 + ".json");
  }
}
