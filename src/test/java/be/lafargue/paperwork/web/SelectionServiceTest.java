package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SelectionServiceTest {

  @Test
  void aDocumentIsNotSelectedByDefault() {
    SelectionService selection = new SelectionService();

    assertThat(selection.isSelected("facture.pdf")).isFalse();
  }

  @Test
  void toggleOnThenOffLeavesNothingSelected() {
    SelectionService selection = new SelectionService();

    selection.toggle("facture.pdf", true);
    assertThat(selection.isSelected("facture.pdf")).isTrue();

    selection.toggle("facture.pdf", false);
    assertThat(selection.isSelected("facture.pdf")).isFalse();
  }

  @Test
  void selectAllAddsEveryPathWithoutDuplicatingAnAlreadySelectedOne() {
    SelectionService selection = new SelectionService();
    selection.toggle("facture.pdf", true);

    selection.selectAll(List.of("facture.pdf", "edf.pdf", "loyer.pdf"));

    assertThat(selection.selected()).containsExactly("facture.pdf", "edf.pdf", "loyer.pdf");
  }

  @Test
  void clearEmptiesTheSelection() {
    SelectionService selection = new SelectionService();
    selection.selectAll(List.of("facture.pdf", "edf.pdf"));

    selection.clear();

    assertThat(selection.selected()).isEmpty();
  }

  @Test
  void deselectAllRemovesOnlyTheGivenPaths() {
    SelectionService selection = new SelectionService();
    selection.selectAll(List.of("facture.pdf", "edf.pdf", "loyer.pdf"));

    selection.deselectAll(List.of("edf.pdf"));

    assertThat(selection.selected()).containsExactly("facture.pdf", "loyer.pdf");
  }

  @Test
  void retainOnlyDropsPathsNoLongerInTheInbox() {
    SelectionService selection = new SelectionService();
    selection.selectAll(List.of("facture.pdf", "edf.pdf", "loyer.pdf"));

    selection.retainOnly(List.of("edf.pdf", "loyer.pdf"));

    assertThat(selection.selected()).containsExactly("edf.pdf", "loyer.pdf");
  }

  @Test
  void sizeReflectsTheCurrentSelection() {
    SelectionService selection = new SelectionService();

    selection.selectAll(List.of("facture.pdf", "edf.pdf"));

    assertThat(selection.size()).isEqualTo(2);
  }
}
