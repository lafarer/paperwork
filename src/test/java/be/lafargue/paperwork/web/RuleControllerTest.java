package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Type;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RuleController.class)
@Import(DefinitionManagementTestConfig.class)
class RuleControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private InMemoryDefinitionsStore definitionsStore;
  @Autowired private InMemoryUsageStore usageStore;

  @BeforeEach
  void setUp() {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));
  }

  @Test
  void listsExistingRulesWithTheirTypeName() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));

    mockMvc
        .perform(get("/rules"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Eau SWDE")))
        .andExpect(content().string(containsString("Facture")));
  }

  @Test
  void listsPathAndFileNameForTheDefaultAndEachTypeOverride() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true)),
            List.of(
                new Rule(
                    "acme",
                    "Acme",
                    List.of("facture", "paie"),
                    new ContainsExpression(List.of(List.of("acme"))),
                    "divers/acme",
                    "{date}_{type}",
                    Map.of("paie", "{date}_Fiche-De-Paie"),
                    null,
                    List.of(),
                    true))));

    mockMvc
        .perform(get("/rules"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Nom de fichier par défaut")))
        .andExpect(content().string(containsString("divers/acme/{date}_{type}")))
        .andExpect(content().string(containsString("Nom de fichier pour Fiche de paie")))
        .andExpect(content().string(containsString("divers/acme/{date}_Fiche-De-Paie")))
        .andExpect(content().string(containsString("divers/acme/{date}_fiche-de-paie")));
  }

  @Test
  void createsANewRule() throws Exception {
    mockMvc
        .perform(
            post("/rules")
                .param("name", "Eau SWDE")
                .param("typeIds", "facture")
                .param("contains", "swde")
                .param("path", "divers/eau"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/rules"));

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.id()).isNotBlank();
    assertThat(created.typeIds()).containsExactly("facture");
    assertThat(usageStore.find(created.id())).isPresent();
  }

  @Test
  void createsANewRuleWithSeveralTypes() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true))));

    mockMvc
        .perform(
            post("/rules")
                .param("name", "Eau SWDE")
                .param("typeIds", "facture")
                .param("typeIds", "paie")
                .param("contains", "swde")
                .param("path", "divers/eau"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/rules"));

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.typeIds()).containsExactly("facture", "paie");
  }

  @Test
  void createRedirectsToTheGivenReturnUrl() throws Exception {
    mockMvc
        .perform(
            post("/rules")
                .param("name", "Eau SWDE")
                .param("typeIds", "facture")
                .param("contains", "swde")
                .param("path", "divers/eau")
                .param("returnUrl", "/somewhere"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/somewhere"));
  }

  @Test
  void createIgnoresAnUntrustedReturnUrlAndFallsBackToTheRulesList() throws Exception {
    mockMvc
        .perform(
            post("/rules")
                .param("name", "Eau SWDE")
                .param("typeIds", "facture")
                .param("contains", "swde")
                .param("path", "divers/eau")
                .param("returnUrl", "//evil.example"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/rules"));
  }

  @Test
  void createWithAnEmptyNameRedisplaysTheFormWithTheErrorInsteadOfRedirecting() throws Exception {
    mockMvc
        .perform(post("/rules").param("name", "").param("typeIds", "facture").param("path", "divers/eau"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("obligatoire")));
  }

  @Test
  void createRejectsAnUnknownTypeWithAnError() throws Exception {
    mockMvc
        .perform(post("/rules").param("name", "Eau SWDE").param("typeIds", "inconnu").param("contains", "swde").param("path", "divers/eau"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Unknown type")));

    assertThat(definitionsStore.current().rules()).isEmpty();
  }

  @Test
  void createRejectsAnUnknownVariableInPath() throws Exception {
    mockMvc
        .perform(post("/rules").param("name", "Eau SWDE").param("typeIds", "facture").param("path", "divers/{foo}"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("inconnues")))
        .andExpect(content().string(containsString("{foo}")));

    assertThat(definitionsStore.current().rules()).isEmpty();
  }

  @Test
  void createRejectsAnUnknownVariableInFileName() throws Exception {
    mockMvc
        .perform(
            post("/rules")
                .param("name", "Eau SWDE")
                .param("typeIds", "facture")
                .param("path", "divers/eau")
                .param("fileName", "{bar}_{type}"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("inconnues")))
        .andExpect(content().string(containsString("{bar}")));

    assertThat(definitionsStore.current().rules()).isEmpty();
  }

  @Test
  void createRejectsAnUnknownVariableInAFileNameByTypeOverride() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true))));

    mockMvc
        .perform(
            post("/rules")
                .param("name", "Acme")
                .param("typeIds", "facture")
                .param("typeIds", "paie")
                .param("path", "divers/acme")
                .param("fileNameByTypeIds", "facture")
                .param("fileNameByTypeValues", "{bar}"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("inconnues")))
        .andExpect(content().string(containsString("{bar}")));

    assertThat(definitionsStore.current().rules()).isEmpty();
  }

  @Test
  void createPersistsADifferentFileNameByTypeForEachSelectedType() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true))));

    mockMvc
        .perform(
            post("/rules")
                .param("name", "Acme")
                .param("typeIds", "facture")
                .param("typeIds", "paie")
                .param("path", "divers/acme")
                .param("fileName", "{date}_{type}")
                .param("fileNameByTypeIds", "facture")
                .param("fileNameByTypeIds", "paie")
                .param("fileNameByTypeValues", "{date}_facture-override")
                .param("fileNameByTypeValues", "{date}_paie-override"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/rules"));

    Rule created = definitionsStore.current().rules().get(0);
    assertThat(created.fileNameByType())
        .containsExactlyInAnyOrderEntriesOf(Map.of("facture", "{date}_facture-override", "paie", "{date}_paie-override"));
  }

  @Test
  void editFormShowsTheExistingFileNameByTypeOverrides() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true)),
            List.of(
                new Rule(
                    "acme",
                    "Acme",
                    List.of("facture", "paie"),
                    null,
                    "divers/acme",
                    "{date}_{type}",
                    Map.of("facture", "{emetteur}"),
                    null,
                    List.of(),
                    true))));

    mockMvc
        .perform(get("/rules/acme/edit"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("{emetteur}")));
  }

  @Test
  void createShowsTheFileNameByTypeSectionEvenWithASingleSelectedType() throws Exception {
    mockMvc
        .perform(post("/rules/validate").param("name", "Eau SWDE").param("typeIds", "facture").param("path", "divers/eau"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("fileNameByTypeValues")));
  }

  @Test
  void fileNameByTypeFragmentRegeneratesOneRowPerSelectedType() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true), new Type("paie", "Fiche de paie", List.of("paie"), true))));

    mockMvc
        .perform(get("/rules/file-name-by-type").param("typeIds", "facture").param("typeIds", "paie"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Facture")))
        .andExpect(content().string(containsString("Fiche de paie")));
  }

  @Test
  void namingPreviewFragmentBroadcastsEveryPreviewAsOob() throws Exception {
    mockMvc
        .perform(
            get("/rules/naming-preview")
                .param("path", "divers/acme")
                .param("fileName", "{date}_{type}")
                .param("fileNameByTypeIds", "facture")
                .param("fileNameByTypeValues", "Facture Acme"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("hx-swap-oob=\"true\"")))
        .andExpect(content().string(containsString("divers/acme")))
        .andExpect(content().string(containsString("facture-acme")));
  }

  @Test
  void namingPreviewFragmentFallsBackAnEmptyOverrideRowToTheLiveDefault() throws Exception {
    mockMvc
        .perform(
            get("/rules/naming-preview")
                .param("path", "divers/acme")
                .param("fileName", "facture-par-defaut")
                .param("fileNameByTypeIds", "facture")
                .param("fileNameByTypeValues", ""))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("divers/acme/facture-par-defaut")));
  }

  @Test
  void namingPreviewFragmentFallsBackToTheDatePlaceholderWhenBothTheRowAndTheDefaultAreEmpty() throws Exception {
    mockMvc
        .perform(
            get("/rules/naming-preview")
                .param("path", "divers/acme")
                .param("fileNameByTypeIds", "facture")
                .param("fileNameByTypeValues", ""))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("divers/acme/{date}_{type}")));
  }

  @Test
  void createRejectsACategoryTokenForANonRequestedCategory() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Category("vehicule", "Véhicule", "#f97316", true)),
            List.of()));

    mockMvc
        .perform(post("/rules").param("name", "Eau SWDE").param("typeIds", "facture").param("path", "divers/{vehicule}"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("inconnues")))
        .andExpect(content().string(containsString("{vehicule}")));

    assertThat(definitionsStore.current().rules()).isEmpty();
  }

  @Test
  void createAcceptsBaseAndSelectedCategoryTokens() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(),
            List.of(new Category("personne", "Personne", "#3b82f6", true)),
            List.of()));

    mockMvc
        .perform(
            post("/rules")
                .param("name", "Eau SWDE")
                .param("typeIds", "facture")
                .param("path", "{type}/{date}/{annee}/{mois}/{jour}/{personne}")
                .param("requestedCategoryIds", "personne"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/rules"));

    assertThat(definitionsStore.current().rules()).hasSize(1);
  }

  @Test
  void editFormShowsTheRulesCurrentValues() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));

    mockMvc.perform(get("/rules/eau-swde/edit")).andExpect(status().isOk()).andExpect(content().string(containsString("Eau SWDE")));
  }

  @Test
  void updateRejectsAnUnknownVariableInPath() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));

    mockMvc
        .perform(post("/rules/eau-swde/update").param("name", "Eau SWDE").param("typeIds", "facture").param("path", "divers/{foo}"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("inconnues")))
        .andExpect(content().string(containsString("{foo}")));

    assertThat(definitionsStore.current().ruleById("eau-swde").orElseThrow().path()).isEqualTo("divers/eau");
  }

  @Test
  void deactivatesARule() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));

    mockMvc.perform(post("/rules/eau-swde/active").param("active", "false")).andExpect(status().isOk());

    assertThat(definitionsStore.current().ruleById("eau-swde").orElseThrow().active()).isFalse();
  }

  @Test
  void duplicatesARuleAndRedirectsToItsEditScreen() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));

    var result = mockMvc.perform(post("/rules/eau-swde/duplicate")).andExpect(status().is3xxRedirection()).andReturn();

    assertThat(definitionsStore.current().rules()).hasSize(2);
    Rule copy = definitionsStore.current().rules().stream().filter(rule -> !rule.id().equals("eau-swde")).findFirst().orElseThrow();
    assertThat(copy.name()).isEqualTo("Eau SWDE (copie)");
    assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("/rules/" + copy.id() + "/edit?returnUrl=/rules");
  }

  @Test
  void deletesARuleDirectlyWithNoCitationCheck() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("eau-swde", "Eau SWDE", List.of("facture"), new ContainsExpression(List.of(List.of("swde"))), "divers/eau", null, true))));

    mockMvc.perform(post("/rules/eau-swde/delete")).andExpect(status().isOk());

    assertThat(definitionsStore.current().rules()).isEmpty();
    assertThat(usageStore.find("eau-swde")).isEmpty();
  }
}
