package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.core.document.DocumentFormat;
import java.nio.file.Path;

/** One document queued for extraction. */
public record ExtractionJob(String sha256, String relativePath, Path file, DocumentFormat format) {}
