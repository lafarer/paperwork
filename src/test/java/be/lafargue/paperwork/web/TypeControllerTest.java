package be.lafargue.paperwork.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

@WebMvcTest(TypeController.class)
@Import(DefinitionManagementTestConfig.class)
class TypeControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private InMemoryDefinitionsStore definitionsStore;
  @Autowired private InMemoryUsageStore usageStore;

  @BeforeEach
  void setUp() {
    definitionsStore.save(Definitions.empty());
  }

  @Test
  void listsExistingTypes() throws Exception {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));

    mockMvc.perform(get("/types")).andExpect(status().isOk()).andExpect(content().string(containsString("Facture")));
  }

  @Test
  void listsExistingTypesInTableView() throws Exception {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));

    mockMvc
        .perform(get("/types").param("view", "table"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Facture")));
  }

  @Test
  void createsANewType() throws Exception {
    mockMvc
        .perform(post("/types").param("name", "Facture").param("keywords", "facture, invoice"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/types"));

    assertCreated();
  }

  @Test
  void createRedirectsToTheGivenReturnUrl() throws Exception {
    mockMvc
        .perform(post("/types").param("name", "Facture").param("keywords", "facture").param("returnUrl", "/somewhere"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/somewhere"));
  }

  @Test
  void createIgnoresAnUntrustedReturnUrlAndFallsBackToTheTypesList() throws Exception {
    mockMvc
        .perform(post("/types").param("name", "Facture").param("keywords", "facture").param("returnUrl", "//evil.example"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/types"));
  }

  @Test
  void createWithAnEmptyNameRedisplaysTheFormWithTheErrorInsteadOfRedirecting() throws Exception {
    mockMvc
        .perform(post("/types").param("name", "").param("keywords", ""))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("obligatoire")));
  }

  @Test
  void editFormShowsTheTypesCurrentValues() throws Exception {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));

    mockMvc.perform(get("/types/facture/edit")).andExpect(status().isOk()).andExpect(content().string(containsString("Facture")));
  }

  @Test
  void editFormLinksToEachRuleCitingThisType() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(new Rule("rule-1", "Eau SWDE", List.of("facture"), null, "divers/eau", null, Map.of(), null, List.of(), true)),
            List.of(),
            List.of()));

    mockMvc
        .perform(get("/types/facture/edit"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Eau SWDE")))
        .andExpect(content().string(containsString("/rules/rule-1/edit")));
  }

  @Test
  void createFormShowsNoRuleForTheCitingRulesSection() throws Exception {
    mockMvc.perform(get("/types/new")).andExpect(status().isOk()).andExpect(content().string(containsString("Aucune règle")));
  }

  private void assertCreated() {
    Type created = definitionsStore.current().types().get(0);
    org.assertj.core.api.Assertions.assertThat(created.id()).isNotBlank();
    org.assertj.core.api.Assertions.assertThat(usageStore.find(created.id())).isPresent();
  }

  @Test
  void deactivatesAType() throws Exception {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));

    mockMvc.perform(post("/types/facture/active").param("active", "false")).andExpect(status().isOk());

    org.assertj.core.api.Assertions.assertThat(definitionsStore.current().typeById("facture").orElseThrow().active()).isFalse();
  }

  @Test
  void deletesAnUncitedType() throws Exception {
    definitionsStore.save(new Definitions(Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true))));

    mockMvc.perform(post("/types/facture/delete")).andExpect(status().isOk());

    org.assertj.core.api.Assertions.assertThat(definitionsStore.current().types()).isEmpty();
  }

  @Test
  void showsTheCitingRuleWhenATypeIsCitedInsteadOfLettingItBeDeletedSilently() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "eau-swde",
                    "Eau SWDE",
                    List.of("facture"),
                    new be.lafargue.paperwork.core.definitions.ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau",
                    null,
                    true))));

    mockMvc
        .perform(get("/types"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Eau SWDE")))
        .andExpect(content().string(containsString("Désactiver à la place")));
  }
}
