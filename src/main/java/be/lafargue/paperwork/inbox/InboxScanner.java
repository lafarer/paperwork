package be.lafargue.paperwork.inbox;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.extraction.ExtractionQueue;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Periodic, recursive scan of the inbox (architecture.md 6.1): tracks stability of each file
 * across scan cycles, computes the identity (SHA-256) of stable files, flags duplicates, and
 * publishes an immutable snapshot the web layer reads without ever blocking on a scan.
 */
@Component
@Slf4j
public class InboxScanner {

  private final InboxFiles inboxFiles;
  private final PaperworkProperties properties;
  private final Clock clock;
  private final ExtractionQueue extractionQueue;

  private final Map<String, Candidate> candidates = new HashMap<>();
  private final Map<String, HashCacheEntry> hashCache = new HashMap<>();
  private final AtomicReference<List<InboxEntry>> published = new AtomicReference<>(List.of());

  private final ScheduledExecutorService executor =
      Executors.newSingleThreadScheduledExecutor(
          runnable -> {
            Thread thread = new Thread(runnable, "inbox-scanner");
            thread.setDaemon(true);
            return thread;
          });

  public InboxScanner(
      InboxFiles inboxFiles, PaperworkProperties properties, Clock clock, ExtractionQueue extractionQueue) {
    this.inboxFiles = inboxFiles;
    this.properties = properties;
    this.clock = clock;
    this.extractionQueue = extractionQueue;
  }

  @PostConstruct
  void start() {
    try {
      inboxFiles.ensureRootExists();
    } catch (IOException e) {
      throw new IllegalStateException(
          "The inbox folder (" + properties.inbox() + ") could not be created, check permissions", e);
    }
    long delayMillis = properties.inboxScanDelay().toMillis();
    executor.scheduleWithFixedDelay(this::scanSafely, 0, delayMillis, TimeUnit.MILLISECONDS);
  }

  @PreDestroy
  void stop() {
    executor.shutdownNow();
  }

  public List<InboxEntry> entries() {
    return published.get();
  }

  public void delete(String relativePath) throws IOException {
    inboxFiles.delete(relativePath);
    forget(relativePath);
  }

  /** Drops a path already moved elsewhere (e.g. by validation, architecture.md 6.4) from the published snapshot. */
  public void forget(String relativePath) {
    candidates.remove(relativePath);
    hashCache.remove(relativePath);
    published.updateAndGet(
        current -> current.stream().filter(entry -> !entry.relativePath().equals(relativePath)).toList());
  }

  private void scanSafely() {
    try {
      scan();
    } catch (Exception e) {
      log.warn("The inbox scan failed, it will be retried on the next cycle", e);
    }
  }

  synchronized void scan() {
    List<InboxFileRef> refs = inboxFiles.list();
    List<String> currentPaths = refs.stream().map(InboxFileRef::relativePath).toList();
    candidates.keySet().retainAll(currentPaths);
    hashCache.keySet().retainAll(currentPaths);

    Instant now = clock.instant();
    Map<String, Integer> hashCounts = new HashMap<>();
    List<StableFile> stableFiles = new ArrayList<>();

    for (InboxFileRef ref : refs) {
      Candidate candidate = candidates.get(ref.relativePath());
      if (candidate == null
          || candidate.size() != ref.size()
          || !candidate.lastModifiedTime().equals(ref.lastModifiedTime())) {
        candidates.put(ref.relativePath(), new Candidate(ref.size(), ref.lastModifiedTime(), now));
        continue;
      }
      if (now.isBefore(candidate.firstObservedAt().plus(properties.inboxStableDelay()))) {
        continue;
      }
      String sha256 = hashOf(ref);
      hashCounts.merge(sha256, 1, Integer::sum);
      stableFiles.add(new StableFile(ref, sha256));
    }

    List<InboxEntry> entries = new ArrayList<>();
    for (StableFile stableFile : stableFiles) {
      InboxFileRef ref = stableFile.ref();
      Optional<DocumentFormat> format = DocumentFormat.fromFileName(ref.relativePath());
      entries.add(
          new InboxEntry(
              ref.relativePath(),
              ref.size(),
              ref.lastModifiedTime(),
              stableFile.sha256(),
              format.orElse(null),
              format.isPresent() ? null : DocumentFormat.extensionOf(ref.relativePath()),
              hashCounts.get(stableFile.sha256()) > 1));
      format.ifPresent(
          value ->
              extractionQueue.enqueueIfNew(
                  stableFile.sha256(), ref.relativePath(), inboxFiles.resolve(ref.relativePath()), value));
    }
    entries.sort(Comparator.comparing(InboxEntry::relativePath));
    published.set(List.copyOf(entries));

    Set<String> sha256sStable = new HashSet<>();
    stableFiles.forEach(stableFile -> sha256sStable.add(stableFile.sha256()));
    extractionQueue.pruneAnalysesExcept(sha256sStable);
  }

  private String hashOf(InboxFileRef ref) {
    HashCacheEntry cached = hashCache.get(ref.relativePath());
    if (cached != null && cached.size() == ref.size() && cached.lastModifiedTime().equals(ref.lastModifiedTime())) {
      return cached.sha256();
    }
    try (InputStream input = inboxFiles.read(ref.relativePath())) {
      String sha256 = Sha256.hex(input);
      hashCache.put(ref.relativePath(), new HashCacheEntry(ref.size(), ref.lastModifiedTime(), sha256));
      return sha256;
    } catch (IOException e) {
      throw new UncheckedIOException("Could not compute the fingerprint of " + ref.relativePath(), e);
    }
  }

  private record Candidate(long size, Instant lastModifiedTime, Instant firstObservedAt) {}

  private record HashCacheEntry(long size, Instant lastModifiedTime, String sha256) {}

  private record StableFile(InboxFileRef ref, String sha256) {}
}
