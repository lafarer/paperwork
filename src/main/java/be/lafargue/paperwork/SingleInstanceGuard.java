package be.lafargue.paperwork;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import lombok.extern.slf4j.Slf4j;

/**
 * Keeps a packaged native app (architecture.md 10, D9) from launching twice: the port is chosen
 * by the OS, so a second launch can't otherwise know which port the running instance is on.
 *
 * <p>Not a Spring bean: the check must happen in {@code main()}, before {@link
 * org.springframework.boot.SpringApplication#run}, so a second launch never starts a second web
 * server, inbox scanner, etc.
 */
@Slf4j
final class SingleInstanceGuard {

  private static final int POLL_INTERVAL_MILLIS = 200;
  private static final int POLL_TIMEOUT_MILLIS = 10_000;

  // Kept as a static field, never closed: the JDK closes a FileChannel's native descriptor (and
  // so releases the OS lock) once the FileChannel object itself becomes unreachable. A local
  // variable in main() would go out of scope as soon as main() hands off to Spring's own thread.
  private static volatile FileChannel heldChannel;

  private SingleInstanceGuard() {}

  /**
   * {@code port} is only meaningful when {@code weAreThePrimary} is false, and only non-null if
   * the running instance's port could be read in time (see the race note below) - a null port
   * there means another instance is running but its port is still unknown, so the caller should
   * just exit without opening a browser rather than guess.
   */
  record LockOutcome(boolean weAreThePrimary, Integer port) {}

  static LockOutcome acquireOrFindRunningPort(Path lockFile) {
    new File(lockFile.getParent().toString()).mkdirs();
    FileChannel channel;
    try {
      channel =
          FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
    } catch (IOException e) {
      log.warn("Could not open the single-instance lock file {}, skipping the check", lockFile, e);
      return new LockOutcome(true, null);
    }
    FileLock lock;
    try {
      lock = channel.tryLock();
    } catch (OverlappingFileLockException e) {
      // Same JVM already holds it - only happens under Spring DevTools, which callers must
      // already have excluded before calling this.
      log.warn("The single-instance lock was already held by this JVM, proceeding anyway", e);
      return new LockOutcome(true, null);
    } catch (IOException e) {
      log.warn("Could not acquire the single-instance lock {}, skipping the check", lockFile, e);
      closeQuietly(channel);
      return new LockOutcome(true, null);
    }
    if (lock != null) {
      heldChannel = channel;
      return new LockOutcome(true, null);
    }
    // Another process holds the lock - our own channel, opened READ/WRITE, can still read its
    // content (the lock only arbitrates between the two processes' own locking attempts).
    Integer runningPort = readPortWithRetry(channel);
    closeQuietly(channel);
    return new LockOutcome(false, runningPort);
  }

  /** Called once the real port is known ({@code WebServerInitializedEvent}); no-op if the lock was never acquired. */
  static void recordPort(int port) {
    FileChannel channel = heldChannel;
    if (channel == null) {
      return;
    }
    try {
      ByteBuffer buffer = ByteBuffer.wrap(Integer.toString(port).getBytes(StandardCharsets.UTF_8));
      channel.position(0);
      channel.write(buffer);
      channel.truncate(channel.position());
      channel.force(false);
    } catch (IOException e) {
      log.warn("Could not record the port in the single-instance lock file", e);
    }
  }

  private static Integer readPortWithRetry(FileChannel channel) {
    long deadline = System.currentTimeMillis() + POLL_TIMEOUT_MILLIS;
    do {
      Integer port = readPort(channel);
      if (port != null) {
        return port;
      }
      try {
        Thread.sleep(POLL_INTERVAL_MILLIS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return null;
      }
    } while (System.currentTimeMillis() < deadline);
    log.warn("Another instance is running but never recorded its port in time");
    return null;
  }

  private static Integer readPort(FileChannel channel) {
    try {
      ByteBuffer buffer = ByteBuffer.allocate(16);
      channel.position(0);
      int read = channel.read(buffer);
      if (read <= 0) {
        return null;
      }
      String text = new String(buffer.array(), 0, read, StandardCharsets.UTF_8).trim();
      return text.isEmpty() ? null : Integer.valueOf(text);
    } catch (IOException | NumberFormatException e) {
      return null;
    }
  }

  private static void closeQuietly(FileChannel channel) {
    try {
      channel.close();
    } catch (IOException e) {
      log.warn("Could not close the single-instance lock file channel", e);
    }
  }
}
