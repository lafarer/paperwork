package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import java.nio.file.Path;

/** Port: a file on disk to its text and word positions (architecture.md 5). */
public interface TextExtractor {

  ExtractedText extract(Path file, DocumentFormat format) throws TextExtractionException;
}
