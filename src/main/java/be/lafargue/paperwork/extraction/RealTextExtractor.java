package be.lafargue.paperwork.extraction;

import be.lafargue.paperwork.core.document.DocumentFormat;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.GarbledTextDetector;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Word;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

/**
 * Text layer first (PDFBox), OCR (Tesseract) as a fallback for pages without extractable text, for
 * pages whose text layer looks like a bad historic OCR pass ({@link GarbledTextDetector},
 * architecture.md D10), or for image documents.
 */
@Component
public class RealTextExtractor implements TextExtractor {

  private static final int OCR_RENDER_DPI = 300;

  private final TesseractOcr tesseractOcr;

  RealTextExtractor(TesseractOcr tesseractOcr) {
    this.tesseractOcr = tesseractOcr;
  }

  @Override
  public ExtractedText extract(Path file, DocumentFormat format) throws TextExtractionException {
    return switch (format) {
      case PDF -> extractPdf(file);
      case JPEG, PNG -> extractImage(file);
    };
  }

  private ExtractedText extractPdf(Path file) throws TextExtractionException {
    try (PDDocument document = Loader.loadPDF(file.toFile())) {
      PDFRenderer renderer = new PDFRenderer(document);
      List<Page> pages = new ArrayList<>();
      for (int pageIndex = 0; pageIndex < document.getNumberOfPages(); pageIndex++) {
        List<Word> words = PdfTextLayerExtractor.wordsOfPage(document, pageIndex);
        if (words.isEmpty() || GarbledTextDetector.isGarbled(words)) {
          words = ocrPage(renderer, pageIndex);
        }
        pages.add(new Page(pageIndex + 1, words));
      }
      return ExtractedText.from(pages);
    } catch (IOException e) {
      throw new TextExtractionException("Could not read the PDF " + file, e);
    }
  }

  private List<Word> ocrPage(PDFRenderer renderer, int pageIndex) throws TextExtractionException {
    Path tmp = null;
    try {
      BufferedImage image = renderer.renderImageWithDPI(pageIndex, OCR_RENDER_DPI, ImageType.RGB);
      tmp = Files.createTempFile("paperwork-ocr-", ".png");
      ImageIO.write(image, "png", tmp.toFile());
      return tesseractOcr.recognize(tmp, image.getWidth(), image.getHeight());
    } catch (IOException e) {
      throw new TextExtractionException("Could not render page " + (pageIndex + 1) + " for OCR", e);
    } finally {
      deleteQuietly(tmp);
    }
  }

  private ExtractedText extractImage(Path file) throws TextExtractionException {
    BufferedImage image;
    try {
      image = ImageIO.read(file.toFile());
    } catch (IOException e) {
      throw new TextExtractionException("Could not read the image " + file, e);
    }
    if (image == null) {
      throw new TextExtractionException("Not a readable image: " + file);
    }
    List<Word> words = tesseractOcr.recognize(file, image.getWidth(), image.getHeight());
    return ExtractedText.from(List.of(new Page(1, words)));
  }

  private static void deleteQuietly(Path file) {
    if (file == null) {
      return;
    }
    try {
      Files.deleteIfExists(file);
    } catch (IOException ignored) {
      // best effort cleanup of a temporary OCR image
    }
  }
}
