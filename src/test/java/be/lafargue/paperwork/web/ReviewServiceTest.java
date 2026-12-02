package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;

import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.core.detection.Proposition;
import be.lafargue.paperwork.core.detection.TypeCandidate;
import be.lafargue.paperwork.core.detection.UserChoices;
import be.lafargue.paperwork.core.text.ExtractedText;
import be.lafargue.paperwork.core.text.Page;
import be.lafargue.paperwork.core.text.Rectangle;
import be.lafargue.paperwork.core.text.Word;
import be.lafargue.paperwork.storage.Analysis;
import be.lafargue.paperwork.storage.InMemoryAnalysisStore;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReviewServiceTest {

  private InMemoryAnalysisStore analysisStore;
  private InMemoryDefinitionsStore definitionsStore;
  private ReviewService reviewService;

  @BeforeEach
  void setUp() {
    analysisStore = new InMemoryAnalysisStore();
    definitionsStore = new InMemoryDefinitionsStore();
    reviewService = new ReviewService(analysisStore, definitionsStore);
  }

  @Test
  void propositionForAnUnknownDocumentIsEmpty() {
    assertThat(reviewService.propositionFor("missing")).isEqualTo(Proposition.NONE);
  }

  @Test
  void propositionForADocumentNotYetExtractedHasNoCandidatesButKeepsASavedChoice() {
    Analysis waiting =
        Analysis.waiting("sha-1", "facture.pdf", Instant.now()).withUserChoices(new UserChoices("Facture"));
    analysisStore.save(waiting);

    Proposition proposition = reviewService.propositionFor("sha-1");

    assertThat(proposition.typeCandidates()).isEmpty();
    assertThat(proposition.selectedType()).isEqualTo("Facture");
  }

  @Test
  void propositionForAnExtractedDocumentDetectsTypes() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Voici votre facture"), Instant.now()));

    Proposition proposition = reviewService.propositionFor("sha-1");

    assertThat(proposition.typeCandidates()).containsExactly(new TypeCandidate("Facture", 1));
    assertThat(proposition.selectedType()).isEqualTo("Facture");
  }

  @Test
  void choosingAnExistingTypeSavesItAndDoesNotDuplicateTheDefinition() throws IOException {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    Proposition proposition = reviewService.chooseType("sha-1", "Facture");

    assertThat(proposition.selectedType()).isEqualTo("Facture");
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices()).isEqualTo(new UserChoices("Facture"));
    assertThat(definitionsStore.current().types()).hasSize(1);
  }

  @Test
  void choosingAnUnknownNameCreatesANewTypeWithNoKeywords() throws IOException {
    analysisStore.save(Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now()));

    reviewService.chooseType("sha-1", "Nouveau Type");

    Type created = definitionsStore.current().types().get(0);
    assertThat(created.id()).isEqualTo("nouveau-type");
    assertThat(created.name()).isEqualTo("Nouveau Type");
    assertThat(created.keywords()).isEmpty();
    assertThat(created.active()).isTrue();
  }

  @Test
  void clearingTheTypeSavesANullChoice() throws IOException {
    analysisStore.save(
        Analysis.extracted("sha-1", "facture.pdf", textOf("Rien a voir"), Instant.now())
            .withUserChoices(new UserChoices("Facture")));

    Proposition proposition = reviewService.chooseType("sha-1", "  ");

    assertThat(proposition.selectedType()).isNull();
    assertThat(analysisStore.find("sha-1").orElseThrow().userChoices().type()).isNull();
  }

  private static ExtractedText textOf(String sentence) {
    List<Word> words =
        List.of(sentence.split(" ")).stream().map(word -> new Word(word, new Rectangle(0, 0, 1, 1))).toList();
    return ExtractedText.from(List.of(new Page(1, words)));
  }
}
