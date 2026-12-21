package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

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
import java.util.Map;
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
  void createTypeAssignsAFreshIdAndRecordsCreation() throws IOException {
    service.createType("Fiche de paie", "paie, fiche");

    Type created = definitionsStore.current().types().get(0);
    assertThat(created.id()).isNotBlank();
    assertThat(created.keywords()).containsExactly("paie", "fiche");
    assertThat(created.active()).isTrue();
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTypeNeverReusesAnIdEvenForTheSameName() throws IOException {
    service.createType("Facture", "facture");
    service.createType("Facture", "invoice");

    List<Type> types = definitionsStore.current().types();
    assertThat(types).hasSize(2);
    assertThat(types.get(0).id()).isNotEqualTo(types.get(1).id());
  }

  @Test
  void updateTypeChangesNameAndKeywordsButKeepsIdAndActive() throws IOException {
    service.createType("Facture", "facture");
    String id = definitionsStore.current().types().get(0).id();
    service.setTypeActive(id, false);

    service.updateType(id, "Facture d'énergie", "facture, invoice");

    Type updated = definitionsStore.current().typeById(id).orElseThrow();
    assertThat(updated.id()).isEqualTo(id);
    assertThat(updated.name()).isEqualTo("Facture d'énergie");
    assertThat(updated.keywords()).containsExactly("facture", "invoice");
    assertThat(updated.active()).isFalse();
  }

  @Test
  void rulesCitingTypeListsTheRuleNamesUsingIt() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);

    assertThat(service.rulesCitingType(typeId)).containsExactly("Eau SWDE");
  }

  @Test
  void rulesCitingTypeDetailsReturnsTheFullRuleSoATemplateCanLinkToIt() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();

    assertThat(service.rulesCitingTypeDetails(typeId)).extracting(Rule::id, Rule::name).containsExactly(tuple(ruleId, "Eau SWDE"));
  }

  @Test
  void rulesCitingTypeListsARuleThatAlsoCitesOtherTypes() throws IOException {
    service.createType("Facture", "facture");
    service.createType("Avis", "avis");
    List<Type> types = definitionsStore.current().types();
    String factureId = types.get(0).id();
    String avisId = types.get(1).id();
    service.createRule("Eau SWDE", List.of(factureId, avisId), "swde", false, "divers/eau", null, Map.of(), null, null);

    assertThat(service.rulesCitingType(factureId)).containsExactly("Eau SWDE");
    assertThat(service.rulesCitingType(avisId)).containsExactly("Eau SWDE");
  }

  @Test
  void deleteTypeRemovesItAndItsUsageStatistics() throws IOException {
    service.createType("Facture", "facture");
    String id = definitionsStore.current().types().get(0).id();

    service.deleteType(id);

    assertThat(definitionsStore.current().types()).isEmpty();
    assertThat(usageStore.find(id)).isEmpty();
  }

  @Test
  void resetTypeUsageClearsItsStatisticsWithoutDeletingIt() throws IOException {
    service.createType("Facture", "facture");
    String id = definitionsStore.current().types().get(0).id();
    usageStore.recordUsage(Set.of(id), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetTypeUsage(id);

    assertThat(definitionsStore.current().types()).hasSize(1);
    assertThat(usageStore.find(id).orElseThrow().neverUsed()).isTrue();
    assertThat(usageStore.find(id).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void resetAllTypeUsageClearsEveryType() throws IOException {
    service.createType("Facture", "facture");
    service.createType("Paie", "paie");
    List<Type> types = definitionsStore.current().types();
    usageStore.recordUsage(Set.of(types.get(0).id(), types.get(1).id()), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetAllTypeUsage();

    assertThat(usageStore.find(types.get(0).id()).orElseThrow().neverUsed()).isTrue();
    assertThat(usageStore.find(types.get(1).id()).orElseThrow().neverUsed()).isTrue();
  }

  // ---- Categories ----

  @Test
  void createCategoryRecordsItsCreationDate() throws IOException {
    service.createCategory("habitation", "#22c55e");

    Category created = definitionsStore.current().categories().get(0);
    assertThat(created.id()).isNotBlank();
    assertThat(created.color()).isEqualTo("#22c55e");
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void tagNamesOfCategoryListsOnlyTagsOfThatCategory() throws IOException {
    service.createCategory("habitation", "#22c55e");
    service.createCategory("vehicule", "#f97316");
    List<Category> categories = definitionsStore.current().categories();
    String habitationId = categories.get(0).id();
    String vehiculeId = categories.get(1).id();
    service.createTag("Rue de la Paix", habitationId, "rue de la paix", false);
    service.createTag("Kia EV6", vehiculeId, "kia ev6", false);

    assertThat(service.tagNamesOfCategory(habitationId)).containsExactly("Rue de la Paix");
  }

  @Test
  void rulesCitingCategoryListsRulesRequestingIt() throws IOException {
    service.createType("Facture", "facture");
    service.createCategory("habitation", "#22c55e");
    String typeId = definitionsStore.current().types().get(0).id();
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createRule(
        "Facture generique", List.of(typeId), "facture", false, "personnes/{habitation}", null, Map.of(), null, List.of(categoryId));

    assertThat(service.rulesCitingCategory(categoryId)).containsExactly("Facture generique");
  }

  @Test
  void rulesCitingCategoryDetailsReturnsTheFullRuleSoATemplateCanLinkToIt() throws IOException {
    service.createType("Facture", "facture");
    service.createCategory("habitation", "#22c55e");
    String typeId = definitionsStore.current().types().get(0).id();
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createRule(
        "Facture generique", List.of(typeId), "facture", false, "personnes/{habitation}", null, Map.of(), null, List.of(categoryId));
    String ruleId = definitionsStore.current().rules().get(0).id();

    assertThat(service.rulesCitingCategoryDetails(categoryId))
        .extracting(Rule::id, Rule::name)
        .containsExactly(tuple(ruleId, "Facture generique"));
  }

  @Test
  void deleteCategoryRemovesItAndItsUsageStatistics() throws IOException {
    service.createCategory("habitation", "#22c55e");
    String id = definitionsStore.current().categories().get(0).id();

    service.deleteCategory(id);

    assertThat(definitionsStore.current().categories()).isEmpty();
    assertThat(usageStore.find(id)).isEmpty();
  }

  @Test
  void resetCategoryUsageAlsoResetsItsTags() throws IOException {
    service.createCategory("habitation", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createTag("Rue de la Paix", categoryId, "rue de la paix", false);
    String tagId = definitionsStore.current().tags().get(0).id();
    usageStore.recordUsage(Set.of(categoryId, tagId), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetCategoryUsage(categoryId);

    assertThat(usageStore.find(categoryId).orElseThrow().neverUsed()).isTrue();
    assertThat(usageStore.find(tagId).orElseThrow().neverUsed()).isTrue();
  }

  @Test
  void resetAllCategoryUsageAlsoResetsEveryTag() throws IOException {
    service.createCategory("habitation", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createTag("Rue de la Paix", categoryId, "rue de la paix", false);
    String tagId = definitionsStore.current().tags().get(0).id();
    usageStore.recordUsage(Set.of(categoryId, tagId), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetAllCategoryUsage();

    assertThat(usageStore.find(categoryId).orElseThrow().neverUsed()).isTrue();
    assertThat(usageStore.find(tagId).orElseThrow().neverUsed()).isTrue();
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
    String categoryId = definitionsStore.current().categories().get(0).id();

    service.createTag("Rue de la Paix", categoryId, "rue de la paix, bruxelles", false);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.searchValues()).isEqualTo(new ContainsExpression(List.of(List.of("rue de la paix", "bruxelles"))));
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void createTagParsesACommaSeparatedListAsSeparateAlternativesInAnyMode() throws IOException {
    service.createCategory("personne", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();

    service.createTag("Eric", categoryId, "eric, e. lafargue", true);

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.searchValues()).isEqualTo(new ContainsExpression(List.of(List.of("eric"), List.of("e. lafargue"))));
  }

  @Test
  void updateTagRejectsAnUnknownCategory() throws IOException {
    service.createCategory("habitation", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createTag("Rue de la Paix", categoryId, "rue de la paix", false);
    String tagId = definitionsStore.current().tags().get(0).id();

    assertThatThrownBy(() -> service.updateTag(tagId, "Rue de la Paix", "inconnu", "rue de la paix", false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void deleteTagRemovesItAndItsUsageStatistics() throws IOException {
    service.createCategory("habitation", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createTag("Rue de la Paix", categoryId, "rue de la paix", false);
    String tagId = definitionsStore.current().tags().get(0).id();

    service.deleteTag(tagId);

    assertThat(definitionsStore.current().tags()).isEmpty();
    assertThat(usageStore.find(tagId)).isEmpty();
  }

  @Test
  void resetTagUsageClearsItsStatisticsWithoutDeletingIt() throws IOException {
    service.createCategory("habitation", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createTag("Rue de la Paix", categoryId, "rue de la paix", false);
    String tagId = definitionsStore.current().tags().get(0).id();
    usageStore.recordUsage(Set.of(tagId), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetTagUsage(tagId);

    assertThat(definitionsStore.current().tags()).hasSize(1);
    assertThat(usageStore.find(tagId).orElseThrow().neverUsed()).isTrue();
  }

  @Test
  void resetAllTagUsageClearsEveryTag() throws IOException {
    service.createCategory("habitation", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createTag("Rue de la Paix", categoryId, "rue de la paix", false);
    String tagId = definitionsStore.current().tags().get(0).id();
    usageStore.recordUsage(Set.of(tagId), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetAllTagUsage();

    assertThat(usageStore.find(tagId).orElseThrow().neverUsed()).isTrue();
  }

  // ---- Rules ----

  @Test
  void createRulePersistsEveryFieldAndRecordsCreation() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();

    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", "{date}_eau", Map.of(), "Periode du", null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.id()).isNotBlank();
    assertThat(created.typeIds()).containsExactly(typeId);
    assertThat(created.path()).isEqualTo("divers/eau");
    assertThat(created.fileName()).isEqualTo("{date}_eau");
    assertThat(created.preferredDateLabel()).isEqualTo("Periode du");
    assertThat(created.active()).isTrue();
    assertThat(usageStore.find(created.id()).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void updateRuleChangesFieldsButKeepsIdAndActive() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();
    service.setRuleActive(ruleId, false);

    service.updateRule(ruleId, "Eau SWDE Wallonie", List.of(typeId), "swde, wallonie", false, "divers/eau", null, Map.of(), null, null);

    Rule updated = definitionsStore.current().ruleById(ruleId).orElseThrow();
    assertThat(updated.name()).isEqualTo("Eau SWDE Wallonie");
    assertThat(updated.active()).isFalse();
  }

  @Test
  void setRuleActiveTogglesWithoutTouchingOtherFields() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();

    service.setRuleActive(ruleId, false);

    assertThat(definitionsStore.current().ruleById(ruleId).orElseThrow().active()).isFalse();
  }

  @Test
  void duplicateRuleCopiesEveryFieldUnderANewIdAndSuffixedName() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", "{date}_eau", Map.of(), "Periode du", null);
    String originalId = definitionsStore.current().rules().get(0).id();
    service.setRuleActive(originalId, false);

    String copyId = service.duplicateRule(originalId);

    assertThat(copyId).isNotBlank().isNotEqualTo(originalId);
    Rule copy = definitionsStore.current().ruleById(copyId).orElseThrow();
    assertThat(copy.name()).isEqualTo("Eau SWDE (copie)");
    assertThat(copy.typeIds()).containsExactly(typeId);
    assertThat(copy.path()).isEqualTo("divers/eau");
    assertThat(copy.fileName()).isEqualTo("{date}_eau");
    assertThat(copy.preferredDateLabel()).isEqualTo("Periode du");
    assertThat(copy.active()).isFalse();
    assertThat(definitionsStore.current().ruleById(originalId)).isPresent();
    assertThat(usageStore.find(copyId).orElseThrow().createdAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
  }

  @Test
  void duplicateRuleFindsAFreeNameWhenACopyAlreadyExists() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String originalId = definitionsStore.current().rules().get(0).id();
    service.duplicateRule(originalId);

    String secondCopyId = service.duplicateRule(originalId);

    assertThat(definitionsStore.current().ruleById(secondCopyId).orElseThrow().name()).isEqualTo("Eau SWDE (copie 2)");
  }

  @Test
  void createRulePersistsTheFileNameByTypeOverride() throws IOException {
    service.createType("Facture", "facture");
    service.createType("Contrat", "contrat");
    String factureId = definitionsStore.current().types().get(0).id();
    String contratId = definitionsStore.current().types().get(1).id();

    service.createRule(
        "Acme",
        List.of(factureId, contratId),
        "acme",
        false,
        "divers/acme",
        "{date}_{type}",
        Map.of(factureId, "{emetteur}"),
        null,
        null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.fileNameByType()).containsExactly(Map.entry(factureId, "{emetteur}"));
  }

  @Test
  void updateRuleReplacesTheFileNameByTypeOverride() throws IOException {
    service.createType("Facture", "facture");
    service.createType("Contrat", "contrat");
    String factureId = definitionsStore.current().types().get(0).id();
    String contratId = definitionsStore.current().types().get(1).id();
    service.createRule(
        "Acme", List.of(factureId, contratId), "acme", false, "divers/acme", "{date}_{type}", Map.of(factureId, "{emetteur}"), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();

    service.updateRule(
        ruleId,
        "Acme",
        List.of(factureId, contratId),
        "acme",
        false,
        "divers/acme",
        "{date}_{type}",
        Map.of(contratId, "{employeur}"),
        null,
        null);

    Rule updated = definitionsStore.current().ruleById(ruleId).orElseThrow();
    assertThat(updated.fileNameByType()).containsExactly(Map.entry(contratId, "{employeur}"));
  }

  @Test
  void createRuleDropsAFileNameByTypeEntryForATypeNotInTypeIds() throws IOException {
    service.createType("Facture", "facture");
    service.createType("Contrat", "contrat");
    String factureId = definitionsStore.current().types().get(0).id();
    String contratId = definitionsStore.current().types().get(1).id();

    service.createRule(
        "Acme", List.of(factureId), "acme", false, "divers/acme", "{date}_{type}", Map.of(contratId, "{employeur}"), null, null);

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.fileNameByType()).isEmpty();
  }

  @Test
  void deleteRuleRemovesItAndItsUsageStatisticsWithNoCitationCheck() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();

    service.deleteRule(ruleId);

    assertThat(definitionsStore.current().rules()).isEmpty();
    assertThat(usageStore.find(ruleId)).isEmpty();
  }

  @Test
  void resetRuleUsageClearsItsStatisticsWithoutDeletingIt() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();
    usageStore.recordUsage(Set.of(ruleId), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetRuleUsage(ruleId);

    assertThat(definitionsStore.current().rules()).hasSize(1);
    assertThat(usageStore.find(ruleId).orElseThrow().neverUsed()).isTrue();
  }

  @Test
  void resetAllRuleUsageClearsEveryRule() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();
    usageStore.recordUsage(Set.of(ruleId), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetAllRuleUsage();

    assertThat(usageStore.find(ruleId).orElseThrow().neverUsed()).isTrue();
  }

  // ---- Everything ----

  @Test
  void resetAllUsageClearsEverySortOfDefinition() throws IOException {
    service.createType("Facture", "facture");
    String typeId = definitionsStore.current().types().get(0).id();
    service.createCategory("habitation", "#22c55e");
    String categoryId = definitionsStore.current().categories().get(0).id();
    service.createTag("Rue de la Paix", categoryId, "rue de la paix", false);
    String tagId = definitionsStore.current().tags().get(0).id();
    service.createRule("Eau SWDE", List.of(typeId), "swde", false, "divers/eau", null, Map.of(), null, null);
    String ruleId = definitionsStore.current().rules().get(0).id();
    usageStore.recordUsage(Set.of(typeId, categoryId, tagId, ruleId), Instant.parse("2026-11-01T00:00:00Z"));

    service.resetAllUsage();

    assertThat(usageStore.find(typeId).orElseThrow().neverUsed()).isTrue();
    assertThat(usageStore.find(categoryId).orElseThrow().neverUsed()).isTrue();
    assertThat(usageStore.find(tagId).orElseThrow().neverUsed()).isTrue();
    assertThat(usageStore.find(ruleId).orElseThrow().neverUsed()).isTrue();
  }
}
