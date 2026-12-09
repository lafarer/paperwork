package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DefinitionManagementServiceTest {

  private InMemoryDefinitionsStore definitionsStore;
  private InMemoryUsageStore usageStore;
  private DefinitionManagementService service;

  @BeforeEach
  void setUp() {
    definitionsStore = new InMemoryDefinitionsStore();
    usageStore = new InMemoryUsageStore();
    Clock clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
    service = new DefinitionManagementService(definitionsStore, usageStore, clock);
  }

  // ---- Types ----

  @Test
  void listTypesSortsNeverUsedAndOldestFirst() {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(
                new Type("facture", "Facture", List.of("facture"), true),
                new Type("paie", "Fiche de paie", List.of("paie"), true),
                new Type("releve", "Relevé", List.of("releve"), true))));
    usageStore.recordCreation("facture", Instant.parse("2026-01-01T00:00:00Z"));
    usageStore.recordUsage(Set.of("facture"), Instant.parse("2026-11-01T00:00:00Z"));
    usageStore.recordCreation("paie", Instant.parse("2026-02-01T00:00:00Z"));
    usageStore.recordUsage(Set.of("paie"), Instant.parse("2026-06-01T00:00:00Z"));
    // "releve" is never used: no usage entry at all.

    List<DefinitionRow<Type>> rows = service.listTypes();

    assertThat(rows).extracting(row -> row.definition().id()).containsExactly("releve", "paie", "facture");
    assertThat(rows.get(0).neverUsed()).isTrue();
    assertThat(rows.get(2).useCount()).isEqualTo(1);
    assertThat(rows.get(2).lastUsedAt()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
  }

  @Test
  void createTypeAssignsASlugifiedIdAndRecordsCreation() throws IOException {
    service.createType("Fiche de paie", "paie, fiche");

    Type created = definitionsStore.current().types().get(0);
    assertThat(created.id()).isEqualTo("fiche-de-paie");
    assertThat(created.keywords()).containsExactly("paie", "fiche");
    assertThat(created.active()).isTrue();
    assertThat(usageStore.find("fiche-de-paie").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTypeAddsANumericSuffixOnAnIdCollision() throws IOException {
    service.createType("Facture", "facture");

    service.createType("Facture", "invoice");

    assertThat(definitionsStore.current().types()).extracting(Type::id).containsExactly("facture", "facture-2");
  }

  @Test
  void updateTypeChangesNameAndKeywordsButKeepsIdAndActive() throws IOException {
    service.createType("Facture", "facture");
    service.setTypeActive("facture", false);

    service.updateType("facture", "Facture d'énergie", "facture, invoice");

    Type updated = definitionsStore.current().typeById("facture").orElseThrow();
    assertThat(updated.name()).isEqualTo("Facture d'énergie");
    assertThat(updated.keywords()).containsExactly("facture", "invoice");
    assertThat(updated.active()).isFalse();
  }

  @Test
  void rulesCitingTypeListsTheRuleNamesUsingIt() throws IOException {
    service.createType("Facture", "facture");
    service.createRule("Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);

    assertThat(service.rulesCitingType("facture")).containsExactly("Eau SWDE");
  }

  @Test
  void rulesCitingTypeListsARuleThatAlsoCitesOtherTypes() throws IOException {
    service.createType("Facture", "facture");
    service.createType("Avis", "avis");
    service.createRule("Eau SWDE", List.of("facture", "avis"), "swde", false, "divers/eau", null, null, null);

    assertThat(service.rulesCitingType("facture")).containsExactly("Eau SWDE");
    assertThat(service.rulesCitingType("avis")).containsExactly("Eau SWDE");
  }

  @Test
  void deleteTypeRemovesItAndItsUsageStatistics() throws IOException {
    service.createType("Facture", "facture");

    service.deleteType("facture");

    assertThat(definitionsStore.current().types()).isEmpty();
    assertThat(usageStore.find("facture")).isEmpty();
  }

  // ---- Categories ----

  @Test
  void createCategoryRecordsItsCreationDate() throws IOException {
    service.createCategory("habitation", "#22c55e");

    Category created = definitionsStore.current().categories().get(0);
    assertThat(created.id()).isEqualTo("habitation");
    assertThat(created.color()).isEqualTo("#22c55e");
    assertThat(usageStore.find("habitation").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void tagNamesOfCategoryListsOnlyTagsOfThatCategory() throws IOException {
    service.createCategory("habitation", "#22c55e");
    service.createCategory("vehicule", "#f97316");
    service.createTag("Rue de la Paix", "habitation", "rue de la paix", false);
    service.createTag("Kia EV6", "vehicule", "kia ev6", false);

    assertThat(service.tagNamesOfCategory("habitation")).containsExactly("Rue de la Paix");
  }

  @Test
  void rulesCitingCategoryListsRulesRequestingIt() throws IOException {
    service.createType("Facture", "facture");
    service.createCategory("habitation", "#22c55e");
    service.createRule("Facture generique", List.of("facture"), "facture", false, "personnes/{habitation}", null, null, List.of("habitation"));

    assertThat(service.rulesCitingCategory("habitation")).containsExactly("Facture generique");
  }

  @Test
  void deleteCategoryRemovesItAndItsUsageStatistics() throws IOException {
    service.createCategory("habitation", "#22c55e");

    service.deleteCategory("habitation");

    assertThat(definitionsStore.current().categories()).isEmpty();
    assertThat(usageStore.find("habitation")).isEmpty();
  }

  // ---- Tags ----

  @Test
  void createTagRequiresAKnownCategory() {
    assertThatThrownBy(() -> service.createTag("Rue de la Paix", "inconnu", "rue de la paix", false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void createTagParsesACommaSeparatedListAsOneAndGroup() throws IOException {
    service.createCategory("habitation", "#22c55e");

    service.createTag("Rue de la Paix", "habitation", "rue de la paix, bruxelles", false);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.searchValues()).isEqualTo(new ContainsExpression(List.of(List.of("rue de la paix", "bruxelles"))));
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTagParsesACommaSeparatedListAsSeparateAlternativesInAnyMode() throws IOException {
    service.createCategory("personne", "#22c55e");

    service.createTag("Eric", "personne", "eric, e. lafargue", true);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.searchValues()).isEqualTo(new ContainsExpression(List.of(List.of("eric"), List.of("e. lafargue"))));
  }

  @Test
  void updateTagRejectsAnUnknownCategory() throws IOException {
    service.createCategory("habitation", "#22c55e");
    service.createTag("Rue de la Paix", "habitation", "rue de la paix", false);

    assertThatThrownBy(() -> service.updateTag("rue-de-la-paix", "Rue de la Paix", "inconnu", "rue de la paix", false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void deleteTagRemovesItAndItsUsageStatistics() throws IOException {
    service.createCategory("habitation", "#22c55e");
    service.createTag("Rue de la Paix", "habitation", "rue de la paix", false);

    service.deleteTag("rue-de-la-paix");

    assertThat(definitionsStore.current().tags()).isEmpty();
    assertThat(usageStore.find("rue-de-la-paix")).isEmpty();
  }

  // ---- Rules ----

  @Test
  void createRulePersistsEveryFieldAndRecordsCreation() throws IOException {
    service.createType("Facture", "facture");

    service.createRule("Eau SWDE", List.of("facture"), "swde", false, "divers/eau", "{date}_eau", "Periode du", null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.id()).isEqualTo("eau-swde");
    assertThat(created.typeIds()).containsExactly("facture");
    assertThat(created.path()).isEqualTo("divers/eau");
    assertThat(created.fileName()).isEqualTo("{date}_eau");
    assertThat(created.preferredDateLabel()).isEqualTo("Periode du");
    assertThat(created.active()).isTrue();
    assertThat(usageStore.find("eau-swde").orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void updateRuleChangesFieldsButKeepsIdAndActive() throws IOException {
    service.createType("Facture", "facture");
    service.createRule("Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);
    service.setRuleActive("eau-swde", false);

    service.updateRule("eau-swde", "Eau SWDE Wallonie", List.of("facture"), "swde, wallonie", false, "divers/eau", null, null, null);

    Rule updated = definitionsStore.current().ruleById("eau-swde").orElseThrow();
    assertThat(updated.name()).isEqualTo("Eau SWDE Wallonie");
    assertThat(updated.active()).isFalse();
  }

  @Test
  void setRuleActiveTogglesWithoutTouchingOtherFields() throws IOException {
    service.createType("Facture", "facture");
    service.createRule("Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);

    service.setRuleActive("eau-swde", false);

    assertThat(definitionsStore.current().ruleById("eau-swde").orElseThrow().active()).isFalse();
  }

  @Test
  void deleteRuleRemovesItAndItsUsageStatisticsWithNoCitationCheck() throws IOException {
    service.createType("Facture", "facture");
    service.createRule("Eau SWDE", List.of("facture"), "swde", false, "divers/eau", null, null, null);

    service.deleteRule("eau-swde");

    assertThat(definitionsStore.current().rules()).isEmpty();
    assertThat(usageStore.find("eau-swde")).isEmpty();
  }
}
