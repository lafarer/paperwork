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
import be.lafargue.paperwork.core.definitions.Tag;
import be.lafargue.paperwork.storage.InMemoryDefinitionsStore;
import be.lafargue.paperwork.storage.InMemoryUsageStore;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TagController.class)
@Import(DefinitionManagementTestConfig.class)
class TagControllerTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private InMemoryDefinitionsStore definitionsStore;
  @Autowired private InMemoryUsageStore usageStore;

  @BeforeEach
  void setUp() {
    definitionsStore.save(
        new Definitions(Definitions.CURRENT_VERSION, List.of(), List.of(), List.of(new Category("habitation", "habitation", "#22c55e", true)), List.of()));
  }

  @Test
  void listsExistingTagsWithTheirCategoryName() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of(new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true))));

    mockMvc
        .perform(get("/tags"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Rue de la Paix")))
        .andExpect(content().string(containsString("habitation")));
  }

  @Test
  void createsANewTagUnderAnExistingCategory() throws Exception {
    mockMvc
        .perform(post("/tags").param("name", "Rue de la Paix").param("categoryId", "habitation").param("searchValues", "rue de la paix, bruxelles"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/tags"));

    Tag created = definitionsStore.current().tags().get(0);
    assertThat(created.id()).isEqualTo("rue-de-la-paix");
    assertThat(created.searchValues()).isEqualTo(new ContainsExpression(List.of(List.of("rue de la paix", "bruxelles"))));
    assertThat(usageStore.find("rue-de-la-paix")).isPresent();
  }

  @Test
  void createRedirectsToTheGivenReturnUrl() throws Exception {
    mockMvc
        .perform(
            post("/tags")
                .param("name", "Rue de la Paix")
                .param("categoryId", "habitation")
                .param("searchValues", "rue de la paix")
                .param("returnUrl", "/somewhere"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/somewhere"));
  }

  @Test
  void createIgnoresAnUntrustedReturnUrlAndFallsBackToTheTagsList() throws Exception {
    mockMvc
        .perform(
            post("/tags")
                .param("name", "Rue de la Paix")
                .param("categoryId", "habitation")
                .param("searchValues", "rue de la paix")
                .param("returnUrl", "//evil.example"))
        .andExpect(status().is3xxRedirection())
        .andExpect(redirectedUrl("/tags"));
  }

  @Test
  void createWithAnEmptyNameRedisplaysTheFormWithTheErrorInsteadOfRedirecting() throws Exception {
    mockMvc
        .perform(post("/tags").param("name", "").param("categoryId", "habitation").param("searchValues", ""))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("obligatoire")));
  }

  @Test
  void createRejectsAnUnknownCategoryWithAnError() throws Exception {
    mockMvc
        .perform(post("/tags").param("name", "Rue de la Paix").param("categoryId", "inconnu").param("searchValues", "rue de la paix"))
        .andExpect(status().isOk())
        .andExpect(content().string(containsString("Unknown category")));

    assertThat(definitionsStore.current().tags()).isEmpty();
  }

  @Test
  void editFormShowsTheTagsCurrentValues() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of(new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true))));

    mockMvc.perform(get("/tags/rue-de-la-paix/edit")).andExpect(status().isOk()).andExpect(content().string(containsString("Rue de la Paix")));
  }

  @Test
  void deletesAnUncitedTag() throws Exception {
    definitionsStore.save(
        new Definitions(
            Definitions.CURRENT_VERSION,
            List.of(),
            List.of(),
            List.of(new Category("habitation", "habitation", "#22c55e", true)),
            List.of(new Tag("rue-de-la-paix", "Rue de la Paix", "habitation", new ContainsExpression(List.of(List.of("rue de la paix"))), true))));

    mockMvc.perform(post("/tags/rue-de-la-paix/delete")).andExpect(status().isOk());

    assertThat(definitionsStore.current().tags()).isEmpty();
  }
}
