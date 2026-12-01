package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import java.nio.file.Path;

/** Test double for {@link TextExtractor}: always returns the same result, or always fails. */
public class FixedTextExtractor implements TextExtractor {

  private final ExtractedText result;
  private final TextExtractionException failure;

  public FixedTextExtractor(ExtractedText result) {
    this.result = result;
    this.failure = null;
  }

  private FixedTextExtractor(TextExtractionException failure) {
    this.result = null;
    this.failure = failure;
  }

  public static FixedTextExtractor failingWith(TextExtractionException failure) {
    return new FixedTextExtractor(failure);
  }

  @Override
  public ExtractedText extract(Path file, DocumentFormat format) throws TextExtractionException {
    if (failure != null) {
      throw failure;
    }
    return result;
  }
}
