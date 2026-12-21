package be.lafargue.paperwork.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import be.lafargue.paperwork.core.definitions.ContainsExpression;
import be.lafargue.paperwork.core.definitions.Definitions;
import be.lafargue.paperwork.core.definitions.Category;
import be.lafargue.paperwork.core.definitions.Rule;
import be.lafargue.paperwork.core.definitions.Tag;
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

@WebMvcTest(CategoryController.class)
@Import(DefinitionManagementTestConfig.class)
class CategoryControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private InMemoryDefinitionsStore definitionsStore;
  @Autowired private InMemoryUsageStore usageStore;

  @BeforeEach
  void setUp() {
    definitionsStore.save(Definitions.empty());
  }

  @Test
  void listsExistingCategories() throws Exception {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Category("habitation", "habitation", "#22c55e", true)), List.of()));

    mockMvc.perform(get("/categories")).andExpect(status().isOk()).andExpect(content().string(containsString("habitation")));
  }

  @Test
  void createsANewCategory() throws Exception {
    mockMvc
        .perform(post("/categories").param("name", "habitation").param("color", "#22c55e"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/categories"));

    Category created = definitionsStore.current().categories().get(0);
    assertThat(created.id()).isNotBlank();
    assertThat(usageStore.find(created.id())).isPresent();
  }

  @Test
  void createRedirectsToTheGivenReturnUrl() throws Exception {
    mockMvc
        .perform(post("/categories").param("name", "habitation").param("color", "#22c55e").param("returnUrl", "/somewhere"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/somewhere"));
  }

  @Test
  void createIgnoresAnUntrustedReturnUrlAndFallsBackToTheCategoriesList() throws Exception {
    mockMvc
        .perform(post("/categories").param("name", "habitation").param("color", "#22c55e").param("returnUrl", "//evil.example"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/categories"));
  }

  @Test
  void createWithAnEmptyNameAndColorRedisplaysTheFormWithTheErrorInsteadOfRedirecting() throws Exception {
    mockMvc
        .perform(post("/categories").param("name", "").param("color", ""))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("obligatoire")));
  }

  @Test
  void editFormShowsTheCategoriesCurrentValues() throws Exception {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Category("habitation", "habitation", "#22c55e", true)), List.of()));

    mockMvc.perform(get("/categories/habitation/edit")).andExpect(status().isOk()).andExpect(content().string(containsString("habitation")));
  }

  @Test
  void editFormLinksToEachRuleCitingThisCategory() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(new Type("facture", "Facture", List.of("facture"), true)),
            List.of(
                new Rule(
                    "rule-1",
                    "Facture generique",
                    List.of("facture"),
                    null,
                    "personnes/{habitation}",
                    null,
                    Map.of(),
                    null,
                    List.of("habitation"),
                    true)),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of()));

    mockMvc
        .perform(get("/categories/habitation/edit"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Facture generique")))
        .andExpect(content().string(containsString("/rules/rule-1/edit")));
  }

  @Test
  void createFormShowsNoRuleForTheCitingRulesSection() throws Exception {
    mockMvc.perform(get("/categories/new")).andExpect(status().isOk()).andExpect(content().string(containsString("Aucune règle")));
  }

  @Test
  void deletesAnUncitedCategory() throws Exception {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Category("habitation", "habitation", "#22c55e", true)), List.of()));

    mockMvc.perform(post("/categories/habitation/delete")).andExpect(status().isOk());

    assertThat(definitionsStore.current().categories()).isEmpty();
  }

  @Test
  void showsTheCitingTagAndRuleWhenACategoryIsCited() throws Exception {
    Category habitation = new Category("habitation", "habitation", "#22c55e", true);
    Tag tag = new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true);
    Rule rule =
        new Rule(
            "facture-generique",
            "Facture générique",
            List.of("facture"),
            new ContainsExpression(List.of(List.of("facture"))),
            "personnes/{habitation}",
            null,
            null,
            List.of("habitation"),
            true);
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION, List.of(new Type("facture", "Facture", List.of("facture"), true)), List.of(rule), List.of(habitation), List.of(tag)));

    mockMvc
        .perform(get("/categories"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")))
        .andExpect(content().string(containsString("Facture générique")))
        .andExpect(content().string(containsString("Désactiver à la place")));
  }
}
