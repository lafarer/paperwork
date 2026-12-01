package be.lafargue.paperwork.inbox;

import java.time.Instant;

/** A file found on disk during a scan, before stability or identity is established. */
public record InboxFileRef(String relativePath, long size, Instant lastModifiedTime) {}
