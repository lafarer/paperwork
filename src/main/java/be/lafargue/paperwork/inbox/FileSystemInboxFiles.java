package be.lafargue.paperwork.inbox;

import be.lafargue.paperwork.config.PaperworkProperties;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Filesystem adapter for {@link InboxFiles}. */
@Component
public class FileSystemInboxFiles implements InboxFiles {

  private final Path root;
  private final List<Pattern> ignorePatterns;

  public FileSystemInboxFiles(PaperworkProperties properties) {
    this.root = Path.of(properties.inbox()).toAbsolutePath().normalize();
    this.ignorePatterns = properties.inboxIgnore().stream().map(FileSystemInboxFiles::toPattern).toList();
  }

  @Override
  public List<InboxFileRef> list() {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    try (Stream<Path> walk = Files.walk(root)) {
      return walk.filter(Files::isRegularFile).filter(this::isNotIgnored).map(this::toRef).toList();
    } catch (IOException e) {
      throw new UncheckedIOException("Could not list the inbox folder " + root, e);
    }
  }

  @Override
  public InputStream read(String relativePath) throws IOException {
    return Files.newInputStream(resolve(relativePath));
  }

  @Override
  public void delete(String relativePath) throws IOException {
    Files.delete(resolve(relativePath));
  }

  @Override
  public void ensureRootExists() throws IOException {
    Files.createDirectories(root);
  }

  @Override
  public Path resolve(String relativePath) {
    Path resolved = root.resolve(relativePath).normalize();
    if (!resolved.startsWith(root) || resolved.equals(root)) {
      throw new IllegalArgumentException("Path escapes the inbox root: " + relativePath);
    }
    return resolved;
  }

  @Override
  public void deleteEmptyParents(String relativePath) throws IOException {
    Path parent = resolve(relativePath).getParent();
    while (parent != null && !parent.equals(root) && isEmptyDirectory(parent)) {
      Files.delete(parent);
      parent = parent.getParent();
    }
  }

  private static boolean isEmptyDirectory(Path path) throws IOException {
    if (!Files.isDirectory(path)) {
      return false;
    }
    try (Stream<Path> entries = Files.list(path)) {
      return entries.findAny().isEmpty();
    }
  }

  private boolean isNotIgnored(Path path) {
    for (Path segment : root.relativize(path)) {
      String name = segment.toString();
      if (ignorePatterns.stream().anyMatch(pattern -> pattern.matcher(name).matches())) {
        return false;
      }
    }
    return true;
  }

  private InboxFileRef toRef(Path path) {
    try {
      BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
      return new InboxFileRef(toRelativePath(path), attributes.size(), attributes.lastModifiedTime().toInstant());
    } catch (IOException e) {
      throw new UncheckedIOException("Could not read the attributes of " + path, e);
    }
  }

  private String toRelativePath(Path path) {
    return root.relativize(path).toString().replace(File.separatorChar, '/');
  }

  private static Pattern toPattern(String glob) {
    String regex =
        Stream.of(glob.split("\\*", -1)).map(Pattern::quote).collect(Collectors.joining(".*"));
    return Pattern.compile("^" + regex + "$");
  }
}
