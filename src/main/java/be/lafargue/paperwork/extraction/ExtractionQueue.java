package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.config.PaperworkProperties;
import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.AnalysisStore;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Bounded background extraction (architecture.md 6.2): {@code PAPERWORK_OCR_WORKERS} virtual
 * threads consume a bounded queue. {@code queued} tracks fingerprints with a job in flight in
 * this run (queued or being processed); it starts empty on every restart, so a document left in
 * {@link Analysis.Status#WAITING} by a crash is naturally picked up again by the next inbox scan
 * instead of staying stuck forever.
 */
@Slf4j
@Component
public class ExtractionQueue {

  private static final int CAPACITY = 1000;

  private final TextExtractor textExtractor;
  private final AnalysisStore analysisStore;
  private final PaperworkProperties properties;
  private final Clock clock;

  private final BlockingQueue<ExtractionJob> queue = new ArrayBlockingQueue<>(CAPACITY);
  private final Set<String> queued = ConcurrentHashMap.newKeySet();
  private final List<Thread> workers = new ArrayList<>();

  public ExtractionQueue(
      TextExtractor textExtractor, AnalysisStore analysisStore, PaperworkProperties properties, Clock clock) {
    this.textExtractor = textExtractor;
    this.analysisStore = analysisStore;
    this.properties = properties;
    this.clock = clock;
  }

  @PostConstruct
  void start() {
    int workerCount = Math.max(1, properties.ocrWorkers());
    for (int i = 0; i < workerCount; i++) {
      Thread worker = Thread.ofVirtual().name("extraction-worker-", i).unstarted(this::workerLoop);
      worker.start();
      workers.add(worker);
    }
  }

  @PreDestroy
  void stop() {
    workers.forEach(Thread::interrupt);
  }

  /** Queues a document unless it already has a finished analysis or a job already in flight. */
  public void enqueueIfNew(String sha256, String relativePath, Path file, DocumentFormat format) {
    Optional<Analysis> existing = analysisStore.find(sha256);
    if (existing.isPresent() && existing.get().status() != Analysis.Status.WAITING) {
      return;
    }
    if (queued.add(sha256)) {
      enqueue(sha256, relativePath, file, format);
    }
  }

  /** Queues a document unconditionally, overwriting any existing analysis (action "ré-analyser"). */
  public void reanalyze(String sha256, String relativePath, Path file, DocumentFormat format) {
    queued.add(sha256);
    enqueue(sha256, relativePath, file, format);
  }

  /** Removes every analysis whose fingerprint is no longer in the inbox (architecture.md 6.1). */
  public void pruneAnalysesExcept(Set<String> sha256sInInbox) {
    analysisStore.retainOnly(sha256sInInbox);
  }

  private void enqueue(String sha256, String relativePath, Path file, DocumentFormat format) {
    analysisStore.save(Analysis.waiting(sha256, relativePath, clock.instant()));
    try {
      queue.put(new ExtractionJob(sha256, relativePath, file, format));
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while queueing the extraction of " + relativePath, e);
    }
  }

  private void workerLoop() {
    while (!Thread.currentThread().isInterrupted()) {
      try {
        process(queue.take());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
    }
  }

  private void process(ExtractionJob job) {
    try {
      ExtractedText text = textExtractor.extract(job.file(), job.format());
      saveQuietly(Analysis.extracted(job.sha256(), job.relativePath(), text, clock.instant()));
    } catch (TextExtractionException | RuntimeException e) {
      log.warn("Extraction failed for {}", job.relativePath(), e);
      saveQuietly(Analysis.failed(job.sha256(), job.relativePath(), messageOf(e), clock.instant()));
    } finally {
      queued.remove(job.sha256());
    }
  }

  /**
   * A worker must never die from a storage failure (e.g. a test's temporary folder already
   * removed): there is nothing more to do about it than log it, since the document stays in
   * {@code WAITING} on disk and the next scan will simply retry it.
   */
  private void saveQuietly(Analysis analysis) {
    try {
      analysisStore.save(analysis);
    } catch (RuntimeException e) {
      log.warn("Could not persist the analysis of {}", analysis.relativePath(), e);
    }
  }

  private static String messageOf(Exception e) {
    return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
  }
}
