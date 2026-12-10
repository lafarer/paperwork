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
    assertThat(created.id()).isEqualTo("eau-swde");
    assertThat(created.typeIds()).containsExactly("facture");
    assertThat(usageStore.find("eau-swde")).isPresent();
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
