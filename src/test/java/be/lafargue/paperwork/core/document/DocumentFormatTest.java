package be.lafargue.paperwork.core.document;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DocumentFormatTest {

  @ParameterizedTest
  @CsvSource({
    "facture.pdf, PDF",
    "FACTURE.PDF, PDF",
    "photo.jpg, JPEG",
    "photo.jpeg, JPEG",
    "scan.png, PNG"
  })
  void recognisesSupportedExtensions(String fileName, DocumentFormat expected) {
    assertThat(DocumentFormat.fromFileName(fileName)).contains(expected);
  }

  @ParameterizedTest
  @CsvSource({"photo.heic", "document.docx", "noextension"})
  void rejectsUnsupportedExtensions(String fileName) {
    assertThat(DocumentFormat.fromFileName(fileName)).isEmpty();
  }

  @Test
  void extractsTheExtensionInLowerCase() {
    assertThat(DocumentFormat.extensionOf("Photo.HEIC")).isEqualTo("heic");
    assertThat(DocumentFormat.extensionOf("noextension")).isEmpty();
  }
}
