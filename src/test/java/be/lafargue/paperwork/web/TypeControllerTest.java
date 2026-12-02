package be.lafargue.paperwork.web;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
  void createsANewType() throws Exception {
    mockMvc
        .perform(post("/types").param("name", "Facture").param("keywords", "facture, invoice"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Facture")));

    assertCreated();
  }

  private void assertCreated() {
    Type created = definitionsStore.current().types().get(0);
    org.assertj.core.api.Assertions.assertThat(created.id()).isEqualTo("facture");
    org.assertj.core.api.Assertions.assertThat(usageStore.find("facture")).isPresent();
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
                    "facture",
                    new be.lafargue.paperwork.core.definitions.ContainsExpression(List.of(List.of("swde"))),
                    "divers/eau",
                    null,
                    true))));

    mockMvc
        .perform(get("/types"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Eau SWDE")))
        .andExpect(content().string(containsString("Deactivate instead")));
  }
}
